package org.tuxai.shield.vpn

import java.net.URL
import javax.net.ssl.HttpsURLConnection

sealed interface DohOutcome {
    data class Ok(val body: ByteArray, val elapsedMs: Long) : DohOutcome
    data class Failed(val reason: String) : DohOutcome
}

/** RFC 8484 DoH 客户端：POST application/dns-message。 */
object DohClient {
    /**
     * 带耗时与失败原因的查询：连接测速与设置页自检共用。
     * 只发一次，不并发、不重试——测的是链路，不是把端点打满。
     */
    fun queryForLatency(endpoint: String, query: ByteArray, timeoutMs: Int = 10_000): DohOutcome {
        val started = System.nanoTime()
        val url = try {
            URL(endpoint)
        } catch (_: Exception) {
            return DohOutcome.Failed("端点地址不合法")
        }
        if (!url.protocol.equals("https", ignoreCase = true)) return DohOutcome.Failed("端点必须是 https")
        val connection = try {
            url.openConnection() as? HttpsURLConnection
        } catch (_: Exception) {
            null
        } ?: return DohOutcome.Failed("无法建立连接")
        return try {
            connection.requestMethod = "POST"
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/dns-message")
            connection.setRequestProperty("Accept", "application/dns-message")
            connection.outputStream.use { it.write(query) }
            val code = connection.responseCode
            if (code != HttpsURLConnection.HTTP_OK) {
                return DohOutcome.Failed("服务器返回 $code")
            }
            val body = connection.inputStream.use { it.readBytes() }
            // 计时覆盖 DNS 解析后的 TCP+TLS+请求+响应，避免只量到「写请求」那一小段
            val elapsed = (System.nanoTime() - started) / 1_000_000
            when {
                body.size < 12 -> DohOutcome.Failed("响应不是合法 DNS 报文")
                body.size > 65_535 -> DohOutcome.Failed("响应过大")
                else -> DohOutcome.Ok(body, elapsed)
            }
        } catch (timeout: java.net.SocketTimeoutException) {
            DohOutcome.Failed("超时")
        } catch (tls: javax.net.ssl.SSLException) {
            DohOutcome.Failed("证书或 TLS 握手失败")
        } catch (unknownHost: java.net.UnknownHostException) {
            DohOutcome.Failed("域名解析失败")
        } catch (error: Exception) {
            DohOutcome.Failed(error.javaClass.simpleName)
        } finally {
            connection.disconnect()
        }
    }

    fun query(endpoint: String, query: ByteArray, timeoutMs: Int = 10_000): ByteArray? =
        (queryForLatency(endpoint, query, timeoutMs) as? DohOutcome.Ok)?.body

}
