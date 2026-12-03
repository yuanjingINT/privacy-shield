package org.tuxai.shield

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.tuxai.shield.diagnostics.DiagnosticsSnapshot
import org.tuxai.shield.diagnostics.ReportPayload

/**
 * 用真实接收端验证字段契约（会占用该 IP 每小时 5 次配额中的 1 次），默认跳过：
 * ./gradlew testDebugUnitTest -Dshield.live=true
 */
class LiveReportTest {
    @Test
    fun liveReceiverAcceptsOurPayload() {
        assumeTrue(System.getProperty("shield.live") == "true")
        val installId = "test-" + (System.nanoTime().toString(16).take(12))
        val payload = ReportPayload.build(
            DiagnosticsSnapshot(
                installId = installId,
                appVersion = "0.1.3",
                androidVersion = "16",
                model = null,
                protectionLevel = "medium",
                blocklistVersion = "2026.12.04-1",
                dohOk = true,
                dohMs = 300,
                errorType = "live-test",
                stack = "contract test\n",
            ),
        )
        val connection = URL("https://dns.tuxai.org/report/v1").openConnection() as HttpsURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.outputStream.use { it.write(payload.toByteArray()) }
        val code = connection.responseCode
        val body = runCatching { connection.inputStream.bufferedReader().readText() }.getOrDefault("")
        connection.disconnect()
        println("[live] report POST -> $code $body")
        assertEquals(200, code)
    }
}
