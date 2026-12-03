package org.tuxai.shield.data

/**
 * 用户自定义屏蔽（v0.1.11）。
 *
 * 约定（Chief 2026-12-04 拍板）：
 * - 只在本机生效，**不上传服务器**，也不进诊断上报。存偏好里，导入导出走剪贴板/文件。
 * - 内置 `allow` 优先：用户手滑加了 `weixin.qq.com`，内置放行会赢，不会把微信弄死；加的时候直接告诉他不会生效。
 * - 上限 500 条。
 * - 匹配：精确 + 子域（填 `example.com` 连 `a.example.com` 一起拦）。
 */
object CustomBlocklist {
    const val MAX_ENTRIES = 500

    /**
     * 与名单版本无关的硬放行：名单里没有这些域（我们不拦微信），但用户手滑加进自定义屏蔽会把微信弄死。
     * 只放最关键的两条，覆盖微信与它的 DNS/支付通道；宁可少管，也不能让 App 背「用户一点就废掉微信」的锅。
     */
    private val ALWAYS_ALLOW = setOf(
        "weixin.qq.com",
        "dns.weixin.qq.com.cn",
    )

    fun isAlwaysAllowed(rawDomain: String): Boolean {
        val domain = normalizeEntry(rawDomain) ?: return false
        return matches(domain, ALWAYS_ALLOW)
    }

    private fun blockedByUser(rawDomain: String, isAllowed: (String) -> Boolean): Boolean =
        isAlwaysAllowed(rawDomain) || isAllowed(rawDomain)

    enum class AddOutcome { ADDED, DUPLICATE, INVALID, ALLOWLISTED, FULL }

    data class ImportResult(
        val domains: Set<String>,
        val added: Int,
        val duplicates: Int,
        val invalid: Int,
        val allowlisted: Int,
        val overflow: Int,
    )

    /** 一行一个；也接受逗号/空格分隔，方便从网页整段粘贴。 */
    fun parse(text: String): List<String> {
        val tokens = text.split('\n', '\r', ',', '，', ' ', '\t', ';', '；')
        val seen = LinkedHashSet<String>()
        tokens.forEach { token ->
            val domain = normalizeEntry(token)
            if (domain != null) seen += domain
        }
        return seen.toList()
    }

    /** `*.a.com`、`A.com.com` 这类输入统一成小写裸域名；不合法的返回 null。 */
    fun normalizeEntry(raw: String): String? {
        var domain = raw.trim().lowercase()
        if (domain.isEmpty()) return null
        if (domain.startsWith("*.")) domain = domain.removePrefix("*.")
        domain = domain.trimEnd('.').removePrefix(".")
        if (domain.isEmpty()) return null
        // 至少得有一个点：`bad`、`entry` 这类单词域名基本是粘错的垃圾，不收
        if (!domain.contains('.')) return null
        if (!Blocklist.isValidDomain(domain)) return null
        return domain
    }

    fun matches(domain: String, custom: Set<String>): Boolean {
        if (custom.isEmpty() || domain.isEmpty()) return false
        if (domain in custom) return true
        var dot = domain.indexOf('.')
        while (dot >= 0) {
            if (domain.substring(dot + 1) in custom) return true
            dot = domain.indexOf('.', dot + 1)
        }
        return false
    }

    fun add(current: Set<String>, raw: String, isAllowed: (String) -> Boolean): Pair<Set<String>, AddOutcome> {
        val domain = normalizeEntry(raw) ?: return current to AddOutcome.INVALID
        if (blockedByUser(domain, isAllowed)) return current to AddOutcome.ALLOWLISTED
        if (domain in current) return current to AddOutcome.DUPLICATE
        if (current.size >= MAX_ENTRIES) return current to AddOutcome.FULL
        return (current + domain) to AddOutcome.ADDED
    }

    fun import(current: Set<String>, text: String, isAllowed: (String) -> Boolean): ImportResult {
        val result = LinkedHashSet(current)
        var added = 0
        var duplicates = 0
        var invalid = 0
        var allowlisted = 0
        var overflow = 0
        val tokens = text.split('\n', '\r', ',', '，', ' ', '\t', ';', '；')
        tokens.forEach { token ->
            if (token.isBlank()) return@forEach
            val domain = normalizeEntry(token)
            when {
                domain == null -> invalid++
                blockedByUser(domain, isAllowed) -> allowlisted++
                domain in result -> duplicates++
                result.size >= MAX_ENTRIES -> overflow++
                else -> {
                    result += domain
                    added++
                }
            }
        }
        return ImportResult(result, added, duplicates, invalid, allowlisted, overflow)
    }

    fun exportText(domains: Set<String>): String = domains.joinToString("\n")
}
