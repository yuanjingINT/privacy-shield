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

    /** 众包上报：只发自定义屏蔽的域名本身，不发时间、次数、查询记录或任何其它字段。 */
    const val MAX_CROWD_DOMAINS = 100

    /**
     * 构造众包上报体。接收端要求带上诊断白名单里的几个版本/档位字段（缺了整包 400），
     * 但它们都不是行为数据：**没有时间戳、没有次数、没有任何未拦截的查询**。
     *
     * 域名先去重、限 100 条、逐条按接收端规则校验。
     */
    fun buildCrowd(
        installId: String,
        appVersion: String,
        androidVersion: String,
        protectionLevel: String,
        blocklistVersion: String,
        domains: Collection<String>,
    ): String {
        val cleaned = domains.asSequence()
            .mapNotNull { reportableDomain(it) }
            .distinct()
            .take(MAX_CROWD_DOMAINS)
            .toList()
        val json = JSONObject()
        json.put("schema", 1)
        json.put("install_id", installId.ifBlank { "unknown-install" })
        json.put("app_version", appVersion.take(32))
        json.put("android_version", androidVersion.take(16))
        json.put("protection_level", protectionLevel.take(16))
        json.put("blocklist_version", blocklistVersion.take(32))
        json.put("custom_domains", org.json.JSONArray(cleaned))
        return json.toString()
    }

    /**
     * 接收端的域名规则比「本机能不能拦」更严：至少两段、TLD 只允许字母且至少两位、
     * 标签不含首尾连字符；**任何一条不合法，服务端整包 400**，所以客户端先按同一套规则筛。
     */
    fun reportableDomain(raw: String): String? {
        val domain = org.tuxai.shield.data.CustomBlocklist.normalizeEntry(raw) ?: return null
        val labels = domain.split('.')
        if (labels.size < 2) return null
        labels.forEach { label ->
            if (label.isEmpty() || label.length > 63) return null
            if (label.startsWith('-') || label.endsWith('-')) return null
            if (!label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) return null
        }
        val tld = labels.last()
        if (tld.length < 2 || !tld.all { it in 'a'..'z' }) return null
        return domain
    }
}
