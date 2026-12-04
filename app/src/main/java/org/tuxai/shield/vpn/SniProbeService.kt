package org.tuxai.shield.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import org.tuxai.shield.ShieldApp
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * 实验原型：按 SNI 断连（不接主线、没有 UI 开关）。
 *
 * 做法：全量路由进 tun → TCP 443 先在本地完成握手、收 ClientHello 读 SNI →
 * 命中名单直接 RST（**从不向上游发起连接**），未命中再建到目标的 socket 转发。
 * DNS 走一条最小 UDP 中继（保护套接字发到 1.1.1.1），否则全量路由会把域名解析也掐断。
 *
 * 这不是产品代码：没有重传、没有拥塞控制、没有 TFO，只用来量三个数。
 */
class SniProbeService : VpnService() {
    companion object {
        const val ACTION_START = "org.tuxai.shield.sni.START"
        const val ACTION_STOP = "org.tuxai.shield.sni.STOP"
        const val TAG = "SniProbe"
        private const val CHANNEL = "sni_probe"
        private const val UPSTREAM_DNS = "1.1.1.1"
        private const val NOTIFICATION_ID = 4101

        @Volatile
        var running = false

        val stats = SniProbeStats()
    }

    class SniProbeStats {
        val flows = AtomicLong()
        val blockedFlows = AtomicLong()
        val sniSeen = AtomicLong()
        val packetsIn = AtomicLong()
        val packetsOut = AtomicLong()
        val bytesUp = AtomicLong()
        val bytesDown = AtomicLong()
        val resets = AtomicLong()

        fun snapshot(): String =
            "flows=${flows.get()} blocked=$blockedFlows sni=$sniSeen in=${packetsIn.get()} out=${packetsOut.get()} " +
                "up=${bytesUp.get()} down=${bytesDown.get()} resets=${resets.get()}"
    }

    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null
    private val alive = AtomicBoolean(false)
    private val flows = ConcurrentHashMap<Long, Flow>()

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL, "SNI 实验", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(
            NOTIFICATION_ID,
            Notification.Builder(this, CHANNEL)
                .setContentTitle("SNI 实验运行中")
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentIntent(
                    PendingIntent.getActivity(
                        this, 0,
                        Intent(this, org.tuxai.shield.MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
                .build(),
        )
        if (!establish()) {
            Log.w(TAG, "establish failed")
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun establish(): Boolean {
        val builder = Builder()
            .setSession("SniProbe")
            .setMtu(1500)
            .addAddress("10.111.222.1", 32)
            .addDnsServer("10.111.222.2")
            .addRoute("0.0.0.0", 0)
            .setBlocking(true)
        val fd = try {
            builder.establish()
        } catch (error: Exception) {
            Log.w(TAG, "establish exception", error)
            null
        } ?: return false
        tun = fd
        alive.set(true)
        running = true
        worker = Thread({ loop(fd) }, "sni-probe").also { it.start() }
        return true
    }

    private fun loop(fd: ParcelFileDescriptor) {
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val buffer = ByteArray(32767)
        while (alive.get()) {
            val read = try {
                input.read(buffer)
            } catch (error: Exception) {
                break
            }
            if (read <= 0) continue
            try {
                handlePacket(buffer, read, output)
            } catch (error: Exception) {
                Log.w(TAG, "packet error", error)
            }
        }
    }

    private fun handlePacket(packet: ByteArray, length: Int, out: FileOutputStream) {
        if (length < 20) return
        if ((packet[0].toInt() and 0xF0) != 0x40) return
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (length < ihl) return
        val proto = packet[9].toInt() and 0xFF
        val totalLen = u16(packet, 2).coerceAtMost(length)
        stats.packetsIn.incrementAndGet()
        when (proto) {
            6 -> handleTcp(packet, ihl, totalLen, out)
            17 -> handleUdp(packet, ihl, totalLen, out)
            else -> Unit
        }
    }

    // ---------- DNS 中继 ----------

    private fun handleUdp(packet: ByteArray, ihl: Int, total: Int, out: FileOutputStream) {
        val udp = Ipv4.parseUdp(packet, total) ?: return
        if (udp.dstPort != 53) return
        val payload = packet.copyOfRange(udp.payloadOffset, udp.payloadOffset + udp.payloadLength)
        Thread {
            try {
                DatagramSocket().use { socket ->
                    protect(socket)
                    socket.soTimeout = 5000
                    // 客户端把查询发给 tun 里的假 DNS（10.111.222.2），真正要问的上游在这里定
                    val address = InetAddress.getByName(UPSTREAM_DNS)
                    socket.send(DatagramPacket(payload, payload.size, address, udp.dstPort))
                    val replyBuffer = ByteArray(4096)
                    val reply = DatagramPacket(replyBuffer, replyBuffer.size)
                    socket.receive(reply)
                    val body = reply.data.copyOf(reply.length)
                    val answered = Ipv4.buildResponse(udp, body)
                    synchronized(out) { out.write(answered) }
                    stats.packetsOut.incrementAndGet()
                }
            } catch (error: Exception) {
                Log.w(TAG, "dns relay failed", error)
            }
        }.start()
    }

    // ---------- TCP ----------

    private inner class Flow(
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
    ) {
        @Volatile var state = State.WAIT_SNI
        @Volatile var clientNext: Long = 0        // 期望的下一个客户端序号
        @Volatile var clientAck: Long = 0         // 客户端确认到的位置
        @Volatile var ourSeq: Long = Random.nextLong(1, 1L shl 30)
        @Volatile var window: Int = 65535
        @Volatile var socket: Socket? = null
        @Volatile var upstreamOut: OutputStream? = null
        @Volatile var closed = false
        val hello = java.io.ByteArrayOutputStream()
        var lastActive = System.currentTimeMillis()
    }

    private enum class State { WAIT_SNI, PASS, BLOCKED, DONE }

    private fun handleTcp(packet: ByteArray, ihl: Int, total: Int, out: FileOutputStream) {
        if (total < ihl + 20) return
        val tcpOff = ihl
        val srcPort = u16(packet, tcpOff)
        val dstPort = u16(packet, tcpOff + 2)
        val seq = u32(packet, tcpOff + 4)
        val ack = u32(packet, tcpOff + 8)
        val flags = packet[tcpOff + 13].toInt() and 0xFF
        val window = u16(packet, tcpOff + 14)
        val dataOffset = ((packet[tcpOff + 12].toInt() and 0xF0) shr 4) * 4
        val payloadOffset = tcpOff + dataOffset
        val payloadLen = max(0, total - payloadOffset)
        val srcIp = packet.copyOfRange(12, 16)
        val dstIp = packet.copyOfRange(16, 20)
        if (srcPort < 1024 && dstPort < 1024) return      // 忽略 tun 里的服务端包
        if (dstPort != 443 && dstPort != 80) {
            // 实验只处理 Web 端口；其他 TCP 直接 RST，避免静默黑洞
            if (flags and 0x02 != 0) {
                sendRst(srcIp, srcPort, dstIp, dstPort, seq + 1, out)
            }
            return
        }

        val key = key(srcIp, srcPort, dstIp, dstPort)
        val isSyn = flags and 0x02 != 0
        if (isSyn && flags and 0x10 == 0) {
            val flow = Flow(srcIp, dstIp, srcPort, dstPort)
            flow.clientNext = (seq + 1) and 0xFFFFFFFFL
            flows[key] = flow
            stats.flows.incrementAndGet()
            sendTcp(
                flow, out,
                flags = 0x12, // SYN|ACK
                seq = flow.ourSeq,
                ack = flow.clientNext,
                payload = null,
            )
            // SYN 自身占掉一个序号：后续数据从 ISS+1 开始，否则客户端会判成重复包丢掉
            flow.ourSeq = (flow.ourSeq + 1) and 0xFFFFFFFFL
            return
        }

        val flow = flows[key] ?: return
        flow.lastActive = System.currentTimeMillis()
        flow.window = window
        flow.clientAck = ack
        if (flags and 0x04 != 0) {  // RST
            closeFlow(flow, key)
            return
        }
        if (flags and 0x01 != 0) {  // FIN
            flow.closed = true
            sendTcp(flow, out, flags = 0x11, seq = flow.ourSeq, ack = flow.clientNext, payload = null)
            closeFlow(flow, key)
            return
        }
        if (payloadLen > 0) {
            val body = packet.copyOfRange(payloadOffset, payloadOffset + payloadLen)
            flow.clientNext = (flow.clientNext + payloadLen) and 0xFFFFFFFFL
            stats.bytesUp.addAndGet(payloadLen.toLong())
            when (flow.state) {
                State.WAIT_SNI -> {
                    flow.hello.write(body)
                    stats.bytesUp.addAndGet(0)
                    when (val result = Tls.parseSni(flow.hello.toByteArray(), flow.hello.size())) {
                        is Tls.Result.Sni -> {
                            stats.sniSeen.incrementAndGet()
                            val blocked = (application as? ShieldApp)?.repository?.current?.isBlocked(result.name)
                                ?: false
                            if (blocked) {
                                flow.state = State.BLOCKED
                                stats.blockedFlows.incrementAndGet()
                                Log.i(TAG, "BLOCK sni=${result.name}")
                                sendRst(flow.srcIp, flow.srcPort, flow.dstIp, flow.dstPort, flow.clientNext, out)
                                closeFlow(flow, key)
                            } else {
                                Log.i(TAG, "PASS sni=${result.name}")
                                flow.state = State.PASS
                                probe(
                                    flow, out,
                                    initial = flow.hello.toByteArray(),
                                )
                            }
                        }
                        Tls.Result.Incomplete -> {
                            // 让客户端继续发，不要在这里 ACK 掉数据
                        }
                        Tls.Result.NoSni -> {
                            flow.state = State.PASS
                            probe(flow, out, initial = flow.hello.toByteArray())
                        }
                    }
                }
                State.PASS -> {
                    try {
                        flow.upstreamOut?.write(body)
                    } catch (_: Exception) {
                        closeFlow(flow, key)
                    }
                }
                else -> Unit
            }
        }
    }

    /** 建到上游的连接并把已缓冲的 ClientHello 发出去，然后开读线程。 */
    private fun probe(flow: Flow, out: FileOutputStream, initial: ByteArray) {
        try {
            val socket = openUpstream() ?: run {
                Log.w(TAG, "no upstream network")
                sendRst(flow.srcIp, flow.srcPort, flow.dstIp, flow.dstPort, flow.clientNext, out)
                flow.state = State.DONE
                return
            }
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(InetAddress.getByAddress(flow.dstIp), flow.dstPort), 5000)
            flow.socket = socket
            flow.upstreamOut = socket.getOutputStream()
            if (initial.isNotEmpty()) flow.upstreamOut?.write(initial)
        } catch (error: Exception) {
            Log.w(TAG, "upstream connect failed: ${error.message}")
            sendRst(flow.srcIp, flow.srcPort, flow.dstIp, flow.dstPort, flow.clientNext, out)
            flow.state = State.DONE
            return
        }
        val socket = flow.socket ?: return
        Thread({
            val buffer = ByteArray(1400)
            try {
                val input = socket.getInputStream()
                while (!flow.closed && alive.get()) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    stats.bytesDown.addAndGet(read.toLong())
                    sendTcp(
                        flow, out,
                        flags = 0x18, // PSH|ACK
                        seq = flow.ourSeq,
                        ack = flow.clientNext,
                        payload = buffer.copyOf(read),
                    )
                    flow.ourSeq = (flow.ourSeq + read) and 0xFFFFFFFFL
                    waitForWindow(flow)
                }
            } catch (_: Exception) {
            } finally {
                sendTcp(flow, out, flags = 0x11, seq = flow.ourSeq, ack = flow.clientNext, payload = null)
                closeFlow(flow, key(flow.srcIp, flow.srcPort, flow.dstIp, flow.dstPort))
            }
        }, "sni-flow").start()
    }

    /**
     * 打开一个走「底层网络」的 socket。先用 VpnService.protect；某些机型/模拟器上 protect 返回 false，
     * 那就退回 Network.socketFactory（绑定到非 VPN 的那张网卡），效果一样但路径不同。
     */
    private fun openUpstream(): Socket? {
        val plain = Socket()
        if (protect(plain)) return plain
        runCatching { plain.close() }
        val manager = getSystemService(ConnectivityManager::class.java) ?: return null
        val network = manager.allNetworks.firstOrNull { candidate ->
            val caps = manager.getNetworkCapabilities(candidate) ?: return@firstOrNull false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } ?: return null
        Log.i(TAG, "upstream via Network.socketFactory: $network")
        return runCatching { network.socketFactory.createSocket() as Socket }.getOrNull()
    }

    private fun waitForWindow(flow: Flow) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!flow.closed && alive.get()) {
            val inFlight = ((flow.ourSeq - flow.clientAck) and 0xFFFFFFFFL)
            if (inFlight < min(flow.window, 262_144)) return
            if (System.currentTimeMillis() > deadline) {
                stats.resets.incrementAndGet()
                flow.closed = true
                return
            }
            Thread.sleep(5)
        }
    }

    private fun sendRst(srcIp: ByteArray, srcPort: Int, dstIp: ByteArray, dstPort: Int, ack: Long, out: FileOutputStream) {
        val flow = Flow(srcIp, dstIp, srcPort, dstPort)
        flow.ourSeq = Random.nextLong(1, 1L shl 30)
        sendTcp(flow, out, flags = 0x14, seq = flow.ourSeq, ack = ack, payload = null)
    }

    private fun sendTcp(
        flow: Flow,
        out: FileOutputStream,
        flags: Int,
        seq: Long,
        ack: Long,
        payload: ByteArray?,
    ) {
        val payloadLen = payload?.size ?: 0
        val tcpLen = 20 + payloadLen
        val total = 20 + tcpLen
        val packet = ByteArray(total)
        packet[0] = 0x45
        putU16(packet, 2, total)
        putU16(packet, 4, 0)
        putU16(packet, 6, 0x4000)
        packet[8] = 64
        packet[9] = 6
        System.arraycopy(flow.dstIp, 0, packet, 12, 4)
        System.arraycopy(flow.srcIp, 0, packet, 16, 4)
        putU16(packet, 10, 0)
        putU16(packet, 10, checksum(packet, 0, 20))
        putU16(packet, 20, flow.dstPort)
        putU16(packet, 22, flow.srcPort)
        putU32(packet, 24, seq)
        putU32(packet, 28, ack)
        packet[32] = ((20 / 4) shl 4).toByte()
        packet[33] = flags.toByte()
        putU16(packet, 34, 65535)
        putU16(packet, 36, 0)
        putU16(packet, 38, 0)
        if (payload != null) System.arraycopy(payload, 0, packet, 40, payloadLen)
        putU16(packet, 36, tcpChecksum(packet, payloadLen))
        synchronized(out) {
            try {
                out.write(packet)
                stats.packetsOut.incrementAndGet()
            } catch (_: Exception) {
            }
        }
    }

    private fun tcpChecksum(packet: ByteArray, payloadLen: Int): Int {
        val tcpLen = 20 + payloadLen
        val pseudo = ByteArray(12 + tcpLen)
        System.arraycopy(packet, 12, pseudo, 0, 8)
        pseudo[8] = 0
        pseudo[9] = 6
        putU16(pseudo, 10, tcpLen)
        System.arraycopy(packet, 20, pseudo, 12, tcpLen)
        return checksum(pseudo, 0, pseudo.size)
    }

    private fun closeFlow(flow: Flow, key: Long) {
        flow.closed = true
        runCatching { flow.socket?.close() }
        flows.remove(key)
    }

    private fun key(srcIp: ByteArray, srcPort: Int, dstIp: ByteArray, dstPort: Int): Long =
        ((srcPort.toLong() and 0xFFFF) shl 48) or
            ((dstPort.toLong() and 0xFFFF) shl 32) or
            ((srcIp[2].toLong() and 0xFF) shl 24) or
            ((srcIp[3].toLong() and 0xFF) shl 16) or
            ((dstIp[2].toLong() and 0xFF) shl 8) or
            (dstIp[3].toLong() and 0xFF)

    override fun onDestroy() {
        alive.set(false)
        running = false
        runCatching { worker?.interrupt() }
        flows.values.forEach { runCatching { it.socket?.close() } }
        flows.clear()
        runCatching { tun?.close() }
        tun = null
        super.onDestroy()
    }

    private fun u16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun u32(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)

    private fun putU16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value shr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }

    private fun putU32(data: ByteArray, offset: Int, value: Long) {
        data[offset] = ((value shr 24) and 0xFF).toByte()
        data[offset + 1] = ((value shr 16) and 0xFF).toByte()
        data[offset + 2] = ((value shr 8) and 0xFF).toByte()
        data[offset + 3] = (value and 0xFF).toByte()
    }

    private fun checksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) sum += (data[i].toInt() and 0xFF) shl 8
        while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }
}
