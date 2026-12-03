package org.tuxai.shield.vpn

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/** 低级档的明文上游：先阿里再腾讯，失败轮换。 */
object UdpUpstream {
    private val SERVERS = listOf("223.5.5.5", "119.29.29.29")

    fun query(
        query: ByteArray,
        protect: (DatagramSocket) -> Unit,
        timeoutMs: Int = 4_000,
    ): ByteArray? {
        for (server in SERVERS) {
            var socket: DatagramSocket? = null
            try {
                val address = InetAddress.getByName(server)
                socket = DatagramSocket()
                protect(socket)
                socket.soTimeout = timeoutMs
                socket.send(DatagramPacket(query, query.size, address, 53))
                val buffer = ByteArray(4_096)
                val response = DatagramPacket(buffer, buffer.size)
                socket.receive(response)
                return buffer.copyOf(response.length)
            } catch (_: Exception) {
                // 换下一个上游
            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {
                }
            }
        }
        return null
    }
}
