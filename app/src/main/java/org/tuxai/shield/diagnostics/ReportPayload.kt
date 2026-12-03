package org.tuxai.shield.diagnostics

import org.json.JSONObject

data class DiagnosticsSnapshot(
    val installId: String,
    val appVersion: String,
    val androidVersion: String,
    val model: String?,
    val protectionLevel: String,
    val blocklistVersion: String,
    val dohOk: Boolean?,
    val dohMs: Long?,
    val errorType: String?,
    val stack: String?,
    val timestampSeconds: Long = System.currentTimeMillis() / 1000,
)

/**
 * 上报体构造（纯函数）。字段严格限定为接收端白名单，多一个都会被 400：
 * schema/ts/app_version/android_version/model/protection_level/blocklist_version/
 * doh_ok/doh_ms/error_type/stack/install_id。
 *
 * 绝不包含查询域名、IP、账号或用户内容。
 */
object ReportPayload {
    const val MAX_STACK_BYTES = 8 * 1024
    const val MAX_BODY_BYTES = 64 * 1024

    fun build(snapshot: DiagnosticsSnapshot): String {
        val json = JSONObject()
        json.put("schema", 1)
        json.put("ts", snapshot.timestampSeconds)
        json.put("install_id", snapshot.installId)
        json.put("app_version", snapshot.appVersion.take(32))
        json.put("android_version", snapshot.androidVersion.take(16))
        snapshot.model?.takeIf { it.isNotBlank() }?.let { json.put("model", it.take(64)) }
        json.put("protection_level", snapshot.protectionLevel.take(16))
        json.put("blocklist_version", snapshot.blocklistVersion.take(32))
        snapshot.dohOk?.let { json.put("doh_ok", it) }
        snapshot.dohMs?.let { json.put("doh_ms", it.coerceIn(0, 600_000)) }
        snapshot.errorType?.takeIf { it.isNotBlank() }?.let { json.put("error_type", it.take(64)) }
        snapshot.stack?.takeIf { it.isNotBlank() }?.let {
            json.put("stack", truncateUtf8(it, MAX_STACK_BYTES))
        }
        return json.toString()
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
