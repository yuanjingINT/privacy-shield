package org.tuxai.shield.diagnostics

import android.content.Context
import android.os.Build
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tuxai.shield.data.Defaults
import org.tuxai.shield.data.ShieldPreferences
import org.tuxai.shield.data.ShieldSettings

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
        return ReportPayload.build(
            DiagnosticsSnapshot(
                installId = settings.installId.ifBlank { "pending" },
                appVersion = appVersion(),
                appBuild = Build.DISPLAY.orEmpty(),
                androidRelease = Build.VERSION.RELEASE.orEmpty(),
                model = model,
                tier = settings.tier.id,
                blocklistVersion = blocklistVersion,
                dohOk = null,
                dohLatencyMs = null,
                events = buffer.read(),
            ),
        )
    }

    fun appVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "unknown"

    suspend fun send(payload: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(payload.toByteArray().size <= ReportPayload.MAX_BODY_BYTES) { "上报体超过 64 KB" }
            val connection = URL(Defaults.REPORT_ENDPOINT).openConnection() as HttpsURLConnection
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            connection.disconnect()
            if (code !in 200..299) throw IOException("HTTP $code")
            prefs.setDiagnosticsLastSent(System.currentTimeMillis())
        }
    }
}
