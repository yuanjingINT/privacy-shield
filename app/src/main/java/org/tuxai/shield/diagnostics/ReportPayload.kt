package org.tuxai.shield.diagnostics

import org.json.JSONObject

data class DiagnosticsSnapshot(
    val installId: String,
    val appVersion: String,
    val appBuild: String,
    val androidRelease: String,
    val model: String?,
    val tier: String,
    val blocklistVersion: String,
    val dohOk: Boolean?,
    val dohLatencyMs: Long?,
    val events: String,
)

/**
 * 上报体构造（纯函数，便于测试）。只允许白名单字段：
 * 不含查询域名、IP、账号、已安装应用列表或任何用户内容。
 */
object ReportPayload {
    const val MAX_EVENTS_BYTES = 8 * 1024
    const val MAX_BODY_BYTES = 64 * 1024

    fun build(snapshot: DiagnosticsSnapshot): String {
        val events = truncateUtf8(snapshot.events, MAX_EVENTS_BYTES)
        val json = JSONObject()
        json.put("schema", 1)
        json.put("install_id", snapshot.installId)
        json.put("app_version", snapshot.appVersion)
        json.put("app_build", snapshot.appBuild)
        json.put("android", snapshot.androidRelease)
        if (!snapshot.model.isNullOrBlank()) json.put("model", snapshot.model)
        json.put("tier", snapshot.tier)
        json.put("blocklist_version", snapshot.blocklistVersion)
        if (snapshot.dohOk != null || snapshot.dohLatencyMs != null) {
            val doh = JSONObject()
            snapshot.dohOk?.let { doh.put("ok", it) }
            snapshot.dohLatencyMs?.let { doh.put("latency_ms", it) }
            json.put("doh", doh)
        }
        json.put("events", events)
        json.put("events_truncated", events.length < snapshot.events.length)
        return json.toString(2)
    }

    /** 按 UTF-8 字节截断，尽量停在最后一行，避免半个字符。 */
    fun truncateUtf8(text: String, maxBytes: Int): String {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return text
        var prefix = String(bytes, 0, maxBytes, Charsets.UTF_8)
        val lastNewline = prefix.lastIndexOf('\n')
        if (lastNewline > maxBytes / 2) prefix = prefix.substring(0, lastNewline + 1)
        return prefix.trimEnd() + "\n…（已截断）"
    }
}
