package org.tuxai.shield.vpn

import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** RFC 8484 DoH 客户端：POST application/dns-message。 */
object DohClient {
    fun query(endpoint: String, query: ByteArray, timeoutMs: Int = 10_000): ByteArray? {
        val url = try {
            URL(endpoint)
        } catch (_: Exception) {
            return null
        }
        if (!url.protocol.equals("https", ignoreCase = true)) return null
        val connection = try {
            url.openConnection() as? HttpsURLConnection
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            connection.requestMethod = "POST"
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/dns-message")
            connection.setRequestProperty("Accept", "application/dns-message")
            connection.outputStream.use { it.write(query) }
            if (connection.responseCode != HttpsURLConnection.HTTP_OK) return null
            val body = connection.inputStream.use { it.readBytes() }
            if (body.size < 12 || body.size > 65_535) return null
            body
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }
}
