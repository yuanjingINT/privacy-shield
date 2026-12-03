package org.tuxai.shield.data

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * 「域名被墙、但美国那台机器 IP 还通」时的兜底：直连指定 IP，但把 SNI 与 Host 设成证书上的域名。
 *
 * 为什么不用 HttpsURLConnection：它按 URL 的 host 做 SNI 与证书校验，直连 IP 时两者都对不上，
 * 而 Java 又不允许随意改 `Host` 头。这里手写一个极小的 HTTP/1.1 GET，只为拿更新清单与 APK。
 *
 * 信任链仍然是系统默认的：证书必须由系统信任的 CA 签发给 [tlsHost]，握手后单独校验主机名。
 * 这只是传输层——清单内容最终仍要过 ed25519 验签，APK 仍要比对 sha256，IP 被中间人改写也过不了。
 */
object PinnedHttps {
    fun get(url: String, ip: String, tlsHost: String, timeoutMs: Int): ByteArray {
        val uri = URL(url)
        val port = if (uri.port > 0) uri.port else 443
        val path = buildString {
            append(uri.path.ifEmpty { "/" })
            uri.query?.let { append('?').append(it) }
        }
        val plain = Socket()
        try {
            plain.connect(InetSocketAddress(ip, port), timeoutMs)
            plain.soTimeout = timeoutMs
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val ssl = factory.createSocket(plain, tlsHost, port, true) as SSLSocket
            try {
                ssl.sslParameters = ssl.sslParameters.apply {
                    endpointIdentificationAlgorithm = null
                    serverNames = listOf(SNIHostName(tlsHost))
                }
                ssl.startHandshake()
                val verifier = HttpsURLConnection.getDefaultHostnameVerifier()
                if (!verifier.verify(tlsHost, ssl.session)) {
                    throw IOException("证书与 $tlsHost 不匹配")
                }
                val request = buildString {
                    append("GET ").append(path).append(" HTTP/1.1\r\n")
                    append("Host: ").append(tlsHost).append("\r\n")
                    append("User-Agent: privacy-shield\r\n")
                    append("Accept-Encoding: identity\r\n")
                    append("Connection: close\r\n\r\n")
                }
                ssl.outputStream.write(request.toByteArray(Charsets.ISO_8859_1))
                ssl.outputStream.flush()
                return parseResponse(ssl.inputStream.readBytes())
            } finally {
                runCatching { ssl.close() }
            }
        } finally {
            runCatching { plain.close() }
        }
    }

    /** 解析 HTTP/1.1 响应；非 2xx 抛 IOException（外层会换下一个源）。 */
    internal fun parseResponse(raw: ByteArray): ByteArray {
        val headerEnd = indexOfHeaderEnd(raw)
            ?: throw IOException("响应不完整")
        val head = String(raw, 0, headerEnd, Charsets.ISO_8859_1)
        val lines = head.split("\r\n")
        val status = lines.firstOrNull()?.split(' ')?.getOrNull(1)?.toIntOrNull()
            ?: throw IOException("状态行不合法")
        if (status !in 200..299) throw IOException("HTTP $status")
        val headers = HashMap<String, String>()
        lines.drop(1).forEach { line ->
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] =
                    line.substring(colon + 1).trim()
            }
        }
        var body = raw.copyOfRange(headerEnd + 4, raw.size)
        val chunked = headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
        if (chunked) {
            body = decodeChunked(body)
        } else {
            val length = headers["content-length"]?.toLongOrNull()
            if (length != null && length >= 0 && body.size.toLong() > length) {
                body = body.copyOfRange(0, length.toInt())
            }
        }
        return body
    }

    private fun indexOfHeaderEnd(raw: ByteArray): Int? {
        for (i in 0..raw.size - 4) {
            if (raw[i] == 13.toByte() && raw[i + 1] == 10.toByte() &&
                raw[i + 2] == 13.toByte() && raw[i + 3] == 10.toByte()
            ) {
                return i
            }
        }
        return null
    }

    private fun decodeChunked(body: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var index = 0
        while (true) {
            val lineEnd = findCrlf(body, index) ?: throw IOException("chunked 响应不完整")
            val sizeText = String(body, index, lineEnd - index, Charsets.ISO_8859_1)
                .substringBefore(';')
                .trim()
            val size = sizeText.toIntOrNull(16) ?: throw IOException("chunk 大小不合法")
            if (size == 0) break
            val start = lineEnd + 2
            if (start + size > body.size) throw IOException("chunk 数据不完整")
            out.write(body, start, size)
            index = start + size + 2
        }
        return out.toByteArray()
    }

    private fun findCrlf(bytes: ByteArray, from: Int): Int? {
        for (i in from..bytes.size - 2) {
            if (bytes[i] == 13.toByte() && bytes[i + 1] == 10.toByte()) return i
        }
        return null
    }
}
