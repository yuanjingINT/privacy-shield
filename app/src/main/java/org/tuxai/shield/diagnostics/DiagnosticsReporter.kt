package org.tuxai.shield.diagnostics

import android.content.Context
import android.os.Build
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.tuxai.shield.data.Defaults
import org.tuxai.shield.data.ShieldPreferences
import org.tuxai.shield.data.ShieldSettings

/** 上报结果：成功、被限速、其它失败；限速不算成功，也不自动重试。 */
sealed interface SendResult {
    data object Success : SendResult
    data class RateLimited(val retryAfterSeconds: Long?) : SendResult
    data class Failed(val reason: String) : SendResult
}

object RateLimit {
    /**
     * 从 429 响应里取「等多久」：优先 Retry-After（秒数，或 HTTP 日期），其次 JSON 的 retry_after。
     * 取不到就返回 null，UI 退化成「请稍后再试」，绝不猜一个数字。
     */
    fun parseRetryAfter(headerValue: String?, body: String?, nowMillis: Long = System.currentTimeMillis()): Long? {
        val header = headerValue?.trim().orEmpty()
        if (header.isNotEmpty()) {
            header.toLongOrNull()?.let { return it.coerceAtLeast(0) }
            runCatching {
                // 用 SimpleDateFormat（lenient）：有的服务器 Retry-After 的星期几写错，
                // 严格的 RFC_1123 解析会直接抛异常，把整条限速信息变成 null。
                val format = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US)
                format.timeZone = java.util.TimeZone.getTimeZone("GMT")
                val whenMillis = format.parse(header)?.time ?: throw IllegalArgumentException("bad date")
                return ((whenMillis - nowMillis) / 1000).coerceAtLeast(0)
            }
        }
        val rawBody = body?.trim().orEmpty()
        if (rawBody.startsWith("{")) {
            runCatching {
                val json = JSONObject(rawBody)
                if (json.has("retry_after")) return json.optLong("retry_after").coerceAtLeast(0)
                if (json.has("retry_after_seconds")) return json.optLong("retry_after_seconds").coerceAtLeast(0)
            }
        }
        return null
    }

    /** 给用户看的话：不带原始状态码，说清等多久。 */
    fun message(retryAfterSeconds: Long?): String {
        if (retryAfterSeconds == null) return "提交次数过多，请稍后再试"
        val minutes = (retryAfterSeconds + 59) / 60
        return if (minutes <= 1) "提交次数过多，请 1 分钟后再试" else "提交次数过多，请 $minutes 分钟后再试"
    }
}

class DiagnosticsReporter(
    private val context: Context,
    private val prefs: ShieldPreferences,
    private val buffer: DiagnosticsBuffer,
) {
    fun buildPayload(settings: ShieldSettings, blocklistVersion: String): String {
        val model = if (settings.diagnosticsIncludeModel) {
            "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        } else {
            null
        }
        val events = buffer.read()
        return ReportPayload.build(
            DiagnosticsSnapshot(
                installId = settings.installId.ifBlank { "unknown-install" },
                appVersion = appVersion(),
                androidVersion = Build.VERSION.RELEASE.orEmpty(),
                model = model,
                protectionLevel = when (settings.tier) {
                    org.tuxai.shield.data.ProtectionTier.LOW -> "low"
                    org.tuxai.shield.data.ProtectionTier.MID -> "medium"
                    org.tuxai.shield.data.ProtectionTier.FULL -> "full"
                },
                blocklistVersion = blocklistVersion,
                dohOk = settings.lastDohOk,
                dohMs = settings.lastDohMs,
                errorType = lastEventKind(events),
                stack = events.ifBlank { null },
            ),
        )
    }

    private fun lastEventKind(events: String): String? = events.lineSequence()
        .lastOrNull { it.isNotBlank() }
        ?.substringAfter(' ', "")
        ?.substringBefore(':')
        ?.takeIf { it.isNotBlank() }

    fun appVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "unknown"

    /**
     * 发一次上报。429 单独成一种结果：不重试、不清缓冲、不写「已发送」时间。
     */
    suspend fun send(payload: String): SendResult = withContext(Dispatchers.IO) {
        post(payload, markDiagnostics = true)
    }

    /**
     * 众包上报：只发自定义域名列表。成功后不写「诊断已发送」时间，两套上报互不影响。
     */
    suspend fun sendCrowdReport(domains: Collection<String>, installId: String): SendResult =
        withContext(Dispatchers.IO) {
            val snapshot = prefs.snapshot()
            val payload = ReportPayload.buildCrowd(
                installId = installId,
                appVersion = appVersion(),
                androidVersion = Build.VERSION.RELEASE.orEmpty(),
                protectionLevel = when (snapshot.tier) {
                    org.tuxai.shield.data.ProtectionTier.LOW -> "low"
                    org.tuxai.shield.data.ProtectionTier.MID -> "medium"
                    org.tuxai.shield.data.ProtectionTier.FULL -> "full"
                },
                blocklistVersion = blocklistVersionLabel,
                domains = domains,
            )
            post(payload, markDiagnostics = false)
        }

    /** 由构造方注入，避免这里再持有仓库依赖。 */
    var blocklistVersionLabel: String = "unknown"

    private suspend fun post(payload: String, markDiagnostics: Boolean): SendResult {
        return try {
            require(payload.toByteArray().size <= ReportPayload.MAX_BODY_BYTES) { "上报体超过 64 KB" }
            val connection = URL(Defaults.REPORT_ENDPOINT).openConnection() as HttpsURLConnection
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            when {
                code in 200..299 -> {
                    connection.disconnect()
                    if (markDiagnostics) prefs.setDiagnosticsLastSent(System.currentTimeMillis())
                    SendResult.Success
                }

                code == 429 -> {
                    val header = connection.getHeaderField("Retry-After")
                    val body = runCatching {
                        connection.errorStream?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                    connection.disconnect()
                    SendResult.RateLimited(RateLimit.parseRetryAfter(header, body))
                }

                else -> {
                    connection.disconnect()
                    SendResult.Failed("服务器返回 $code")
                }
            }
        } catch (error: Exception) {
            SendResult.Failed(error.message ?: "网络错误")
        }
    }
}
