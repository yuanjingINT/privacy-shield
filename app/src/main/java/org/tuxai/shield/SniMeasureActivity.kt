package org.tuxai.shield

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * 实验用的测量入口（只在 experiment/sni-gate 分支，不进主线、没有 UI）。
 *
 * 通过 adb 触发：
 *   adb shell am start -n org.tuxai.shield/.SniMeasureActivity \
 *       --es url 'https://speed.cloudflare.com/__down?bytes=10000000' \
 *       --es blocked 'https://www.doubleclick.net/'
 *
 * 它会启动 [org.tuxai.shield.vpn.SniProbeService]，等隧道建好后用本进程发起 HTTPS 请求
 * （本进程的流量同样进 tun，所以走的就是被测路径），把耗时、字节数、握手延迟写进
 * filesDir/sni-measure.json 并打到 logcat（tag = SniMeasure）。
 */
class SniMeasureActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra("url") ?: "https://speed.cloudflare.com/__down?bytes=10000000"
        val blocked = intent.getStringExtra("blocked")
        startProbe()
        thread(name = "sni-measure") {
            try {
                Thread.sleep(2500)  // 等 tun 起来
                val lines = mutableListOf<String>()
                lines += measure("pass", url)
                if (blocked != null) lines += measure("blocked", blocked)
                val report = lines.joinToString("\n")
                Log.i("SniMeasure", "REPORT\n$report")
                File(filesDir, "sni-measure.json").writeText(report)
            } catch (error: Exception) {
                Log.w("SniMeasure", "measure failed", error)
            } finally {
                runOnUiThread { finish() }
            }
        }
    }

    private fun startProbe() {
        val intent = Intent(this, org.tuxai.shield.vpn.SniProbeService::class.java).apply {
            action = org.tuxai.shield.vpn.SniProbeService.ACTION_START
        }
        startForegroundService(intent)
    }

    /** 一次 GET：记录首字节时间（≈ TLS 握手完成）、总耗时、字节数。 */
    private fun measure(kind: String, urlText: String): String {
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
        return buildString {
            append("{\"kind\":\"").append(kind).append("\",")
            append("\"url\":\"").append(urlText).append("\",")
            append("\"status\":").append(status).append(',')
            append("\"firstByteMs\":").append(firstByteMs).append(',')
            append("\"totalMs\":").append(totalMs).append(',')
            append("\"bytes\":").append(bytes).append(',')
            append("\"mbps\":").append(String.format("%.2f", mbps)).append(',')
            append("\"probe\":\"").append(org.tuxai.shield.vpn.SniProbeService.stats.snapshot().replace("\"", "'")).append("\",")
            append("\"error\":").append(if (error == null) "null" else "\"${error.replace("\"", "'")}\"")
            append("}")
        }
    }
}
