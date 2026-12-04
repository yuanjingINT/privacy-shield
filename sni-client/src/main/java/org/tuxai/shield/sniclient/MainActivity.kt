package org.tuxai.shield.sniclient

import android.app.Activity
import android.os.Bundle
import android.util.Log
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

/** 测量客户端：一次 GET 记首字节时间、总耗时、字节数、吞吐。 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra("url")
        val blocked = intent.getStringExtra("blocked")
        thread(name = "sni-client") {
            try {
                Thread.sleep(1500)
                val report = buildString {
                    append(measure("pass", url))
                    if (blocked != null) append("\n").append(measure("blocked", blocked))
                }
                Log.i("SniClient", "REPORT\n$report")
            } catch (error: Exception) {
                Log.w("SniClient", "failed", error)
            } finally {
                runOnUiThread { finish() }
            }
        }
    }

    private fun measure(kind: String, urlText: String?): String {
        if (urlText == null) return "{\"kind\":\"$kind\",\"error\":\"no url\"}"
        val started = System.nanoTime()
        var firstByteMs = -1L
        var bytes = 0L
        var status = -1
        var error: String? = null
        try {
            val connection = URL(urlText).openConnection() as HttpURLConnection
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = false
            status = connection.responseCode
            firstByteMs = (System.nanoTime() - started) / 1_000_000
            connection.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    bytes += read
                }
            }
        } catch (failure: Exception) {
            error = failure.javaClass.simpleName + ": " + (failure.message ?: "")
        }
        val totalMs = (System.nanoTime() - started) / 1_000_000
        val mbps = if (totalMs > 0 && bytes > 0) bytes * 8.0 / totalMs / 1000.0 else 0.0
        return String.format(
            Locale.US,
            "{\"kind\":\"%s\",\"url\":\"%s\",\"status\":%d,\"firstByteMs\":%d,\"totalMs\":%d,\"bytes\":%d,\"mbps\":%.2f,\"error\":%s}",
            kind, urlText, status, firstByteMs, totalMs, bytes, mbps,
            if (error == null) "null" else "\"${error.replace("\"", "'")}\"",
        )
    }
}
