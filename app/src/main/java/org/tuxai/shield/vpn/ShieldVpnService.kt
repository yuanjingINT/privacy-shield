package org.tuxai.shield.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.tuxai.shield.MainActivity
import org.tuxai.shield.R
import org.tuxai.shield.ShieldApp
import org.tuxai.shield.data.Defaults
import org.tuxai.shield.data.BlockEvent
import org.tuxai.shield.data.BlockLog
import org.tuxai.shield.data.ProtectionTier

/**
 * 只接管 DNS 的 VpnService：
 * tun 只有 10.111.222.2/32 一条路由，系统 resolver 指向它，其余流量不经过 tun。
 */
class ShieldVpnService : VpnService() {
    companion object {
        const val ACTION_START = "org.tuxai.shield.vpn.START"
        const val ACTION_STOP = "org.tuxai.shield.vpn.STOP"
        const val EXTRA_TIER = "tier"
        const val EXTRA_DOH = "doh"
        const val EXTRA_STRICT = "strict"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "shield_vpn"
        private const val TUN_ADDRESS = "10.111.222.1"
        private const val DNS_ADDRESS = "10.111.222.2"
    }

    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null
    private var engine: DnsEngine? = null
    private val pool = Executors.newFixedThreadPool(4)

    @Volatile
    private var running = false

    /** 自定义屏蔽的热更新：改名单不需要重建隧道。 */
    private val prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var prefsJob: Job? = null
    @Volatile
    private var customDomains: Set<String> = emptySet()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val tier = ProtectionTier.fromId(intent.getStringExtra(EXTRA_TIER))
                val doh = intent.getStringExtra(EXTRA_DOH) ?: Defaults.DOH_ENDPOINT
                val strict = intent.getBooleanExtra(EXTRA_STRICT, false)
                startForegroundCompat(tier)
                if (!establish(tier, doh, strict)) {
                    VpnState.fail("VPN 建立失败，请检查是否有其它 VPN 正在运行")
                    stopEverything()
                    return START_NOT_STICKY
                }
            }

            ACTION_STOP -> {
                stopEverything()
                return START_NOT_STICKY
            }

            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_REDELIVER_INTENT
    }

    private fun establish(tier: ProtectionTier, doh: String, strict: Boolean): Boolean {
        teardownTun()
        val app = application as ShieldApp
        val builder = Builder()
            .setSession(getString(R.string.app_name))
            .setMtu(1500)
            .addAddress(TUN_ADDRESS, 32)
            .addDnsServer(DNS_ADDRESS)
            .addRoute(DNS_ADDRESS, 32)
            .setBlocking(true)
        try {
            builder.addDisallowedApplication(packageName)
        } catch (_: Exception) {
            // 拿不到自己的包名时忽略；没有默认路由，本应用流量本来也不会进 tun
        }
        // 必要 App 白名单：被排除的 App 完全绕过 tun，走系统原始 resolver，不受本防护拦截。
        val excluded = runCatching { runBlocking { app.prefs.snapshot().excludedPackages } }
            .getOrDefault(emptySet())
        var excludedApplied = 0
        excluded.forEach { pkg ->
            try {
                builder.addDisallowedApplication(pkg)
                excludedApplied++
            } catch (_: Exception) {
                // 已卸载或改名：跳过，不让一个失效包名拖垮整条隧道
            }
        }
        val descriptor = try {
            builder.establish()
        } catch (error: Exception) {
            app.diagnosticsBuffer.append("vpn", "establish exception: ${error.javaClass.simpleName}")
            null
        } ?: return false

        val repository = app.repository
        prefsJob?.cancel()
        prefsJob = prefsScope.launch {
            try {
                app.prefs.settings.collect {
                    customDomains = it.customDomains
                    BlockLog.setEnabled(it.blockLogEnabled)
                }
            } catch (_: Exception) {
                // 偏好读取失败就继续用当前快照，不影响 DNS 循环
            }
        }
        engine = DnsEngine(
            tier = tier,
            dohEndpoint = doh,
            blocklistProvider = { repository.current },
            protect = { socket -> protect(socket) },
            // 计数与日志走同一条路径：一个 onBlocked 回调同时加计数、记日志，避免两个计数器对不上
            onBlocked = { blocked ->
                VpnState.onBlocked()
                BlockLog.record(
                    BlockEvent(
                        timeMillis = System.currentTimeMillis(),
                        domain = blocked.domain,
                        source = blocked.source,
                        category = blocked.category,
                    ),
                )
            },
            onUpstreamProblem = {
                val upstream = if (tier == ProtectionTier.LOW) "明文 DNS 上游" else "DoH 端点"
                app.diagnosticsBuffer.append("dns", "upstream failures >= 3 ($upstream)")
                VpnState.reportUpstreamProblem("$upstream 连续 3 次无响应，域名解析可能已失效")
            },
            onUpstreamRecovered = {
                app.diagnosticsBuffer.append("dns", "upstream recovered")
                VpnState.clearUpstreamProblem()
            },
            strictMode = { strict },
            customDomains = { customDomains },
        )
        tun = descriptor
        running = true
        VpnState.set(ProtectionState.Running(tier))
        app.diagnosticsBuffer.append(
            "vpn",
            "established tier=${tier.id} excluded_apps=$excludedApplied/${excluded.size} strict=$strict",
        )
        // 连接时测一次速：一次 example.com 的 DoH 查询，成功显示毫秒数，失败显示原因。
        if (tier != ProtectionTier.LOW) {
            thread(name = "doh-probe", isDaemon = true) {
                val probe = DnsWire.buildQuery(
                    name = "example.com",
                    type = DnsWire.TYPE_A,
                    id = (System.nanoTime() and 0xFFFF).toInt(),
                )
                when (val outcome = DohClient.queryForLatency(doh, probe)) {
                    is DohOutcome.Ok -> runBlocking { app.prefs.setLastDohResult(true, outcome.elapsedMs) }
                    is DohOutcome.Failed -> runBlocking { app.prefs.setLastDohResult(false, null, outcome.reason) }
                }
            }
        }
        worker = thread(name = "shield-dns-loop", isDaemon = true) {
            readLoop(descriptor)
        }
        return true
    }

    private fun readLoop(descriptor: ParcelFileDescriptor) {
        val input = FileInputStream(descriptor.fileDescriptor)
        val output = FileOutputStream(descriptor.fileDescriptor)
        val buffer = ByteArray(32_767)
        try {
            while (running) {
                val read = try {
                    input.read(buffer)
                } catch (_: IOException) {
                    break
                }
                if (read <= 0) continue
                val packet = buffer.copyOf(read)
                val udp = Ipv4.parseUdp(packet, read) ?: continue
                if (udp.dstPort != 53) continue
                val payload = packet.copyOfRange(udp.payloadOffset, udp.payloadOffset + udp.payloadLength)
                val currentEngine = engine ?: continue
                pool.execute {
                    try {
                        val response = currentEngine.resolve(payload) ?: return@execute
                        val answer = Ipv4.buildResponse(udp, response)
                        synchronized(output) {
                            output.write(answer)
                            output.flush()
                        }
                    } catch (_: Exception) {
                        // 单个查询失败不影响循环
                    }
                }
            }
        } finally {
            try {
                input.close()
            } catch (_: Exception) {
            }
            try {
                output.close()
            } catch (_: Exception) {
            }
        }
    }

    /** 把本次会话计数并入本机累计后清零；重复调用安全（清零后为 0）。 */
    private fun bankBlockedSession() {
        val count = VpnState.blocked.value
        if (count <= 0) return
        (application as ShieldApp).persistBlocked(count)
        VpnState.resetSession()
    }

    private fun stopEverything() {
        running = false
        teardownTun()
        engine = null
        bankBlockedSession()
        VpnState.clearUpstreamProblem()
        VpnState.set(ProtectionState.Off)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun teardownTun() {
        prefsJob?.cancel()
        prefsJob = null
        worker?.interrupt()
        worker = null
        try {
            tun?.close()
        } catch (_: Exception) {
        }
        tun = null
    }

    override fun onRevoke() {
        running = false
        teardownTun()
        engine = null
        bankBlockedSession()
        VpnState.clearUpstreamProblem()
        VpnState.set(ProtectionState.Off)
        super.onRevoke()
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        teardownTun()
        engine = null
        bankBlockedSession()
        prefsScope.cancel()
        pool.shutdownNow()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(tier: ProtectionTier): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, ShieldVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(getString(R.string.notif_running))
            .setContentText("${getString(tier.titleRes)} · ${getString(tier.summaryRes)}")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.notif_stop), stopIntent)
            .build()
    }

    private fun startForegroundCompat(tier: ProtectionTier) {
        val notification = buildNotification(tier)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }
}
