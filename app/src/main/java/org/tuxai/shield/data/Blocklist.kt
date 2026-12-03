package org.tuxai.shield.data

import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

data class BlocklistEntry(
    val domain: String,
    val category: String,
    val packageName: String?,
    val source: String?,
    val verified: String?,
    val note: String? = null,
    /** 名单可选的「会伤及什么功能」说明；没有时由 App 内置的 FunctionalImpacts 兜底。 */
    val impact: String? = null,
    val vendor: String? = null,
    /** 大白话说明这个域名为什么有害，名单详情里展示。 */
    val harm: String? = null,
    /** 名单里的人话名称，例如「系统更新（国内）」；放行项主要用于展示。 */
    val label: String? = null,
)

/**
 * 不可变名单。解析失败或为空时返回 null，调用方保留旧名单。
 *
 * 匹配规则：allow 优先；其次精确域名；最后是 "." 开头的后缀条目（含子域）。
 */
class Blocklist(
    val entries: List<BlocklistEntry>,
    allowRaw: Set<String>,
    val version: Int,
    val updatedAtMillis: Long,
    /** 显式放行的条目（含理由），只用于展示；匹配仍走下面的 HashSet。 */
    val allowEntries: List<BlocklistEntry> = emptyList(),
    /** 名单原始版本号（形如 `2026.12.04-4`），展示与反馈模板用；纯数字版本时为空。 */
    val versionLabel: String = "",
) {
    private val exact = HashSet<String>(entries.size.coerceAtLeast(4) * 2)
    private val suffixDomains = HashSet<String>()
    private val exactEntries = HashMap<String, BlocklistEntry>(entries.size.coerceAtLeast(4) * 2)
    private val suffixEntries = HashMap<String, BlocklistEntry>()
    private val allowExact = HashSet<String>()
    private val allowSuffixDomains = HashSet<String>()

    init {
        entries.forEach { entry ->
            if (entry.domain.startsWith(".")) {
                suffixDomains += entry.domain.removePrefix(".")
                suffixEntries[entry.domain.removePrefix(".")] = entry
            } else {
                exact += entry.domain
                exactEntries[entry.domain] = entry
            }
        }
        allowRaw.forEach { raw ->
            val normalized = normalize(raw)
            if (normalized.startsWith(".")) {
                allowSuffixDomains += normalized.removePrefix(".")
            } else {
                allowExact += normalized
            }
        }
        allowEntries.forEach { entry ->
            val normalized = normalize(entry.domain)
            if (normalized.startsWith(".")) {
                allowSuffixDomains += normalized.removePrefix(".")
            } else {
                allowExact += normalized
            }
        }
    }

    val size: Int get() = entries.size

    val allowCount: Int get() = allowEntries.size

    fun isBlocked(rawDomain: String): Boolean {
        return matchBlocked(rawDomain) != null
    }

    /** 命中的拦截条目（含分类），日志要用；放行优先。 */
    fun matchBlocked(rawDomain: String): BlocklistEntry? {
        val domain = normalize(rawDomain)
        if (domain.isEmpty()) return null
        if (matches(domain, allowExact, allowSuffixDomains)) return null
        exactEntries[domain]?.let { return it }
        if (suffixEntries.isEmpty()) return null
        suffixEntries[domain]?.let { return it }
        var dot = domain.indexOf('.')
        while (dot >= 0) {
            suffixEntries[domain.substring(dot + 1)]?.let { return it }
            dot = domain.indexOf('.', dot + 1)
        }
        return null
    }

    /** 内置官方放行是否覆盖这个域名（自定义屏蔽要用它做优先级判断）。 */
    fun isAllowed(rawDomain: String): Boolean {
        val domain = normalize(rawDomain)
        if (domain.isEmpty()) return false
        return matches(domain, allowExact, allowSuffixDomains)
    }

    /**
     * 逐级去掉最左标签，用 HashSet 查每一级后缀：O(标签数) 次哈希而非 O(条目数) 次 endsWith。
     * 后缀条目同时覆盖自身（".mi-fds.com" 命中 "mi-fds.com" 与 "a.mi-fds.com"）。
     */
    private fun matches(domain: String, exactSet: Set<String>, suffixSet: Set<String>): Boolean {
        if (domain in exactSet) return true
        if (suffixSet.isEmpty()) return false
        if (domain in suffixSet) return true
        var dot = domain.indexOf('.')
        while (dot >= 0) {
            val parent = domain.substring(dot + 1)
            if (parent in suffixSet) return true
            dot = domain.indexOf('.', dot + 1)
        }
        return false
    }

    companion object {
        private val DOMAIN_PATTERN = Regex(
            "^[.]?[a-z0-9_]([a-z0-9_-]{0,61}[a-z0-9_])?(\\.[a-z0-9_]([a-z0-9_-]{0,61}[a-z0-9_])?)*$",
        )

        fun normalize(raw: String): String = raw.trim().lowercase().trimEnd('.')

        fun isValidDomain(raw: String): Boolean {
            if (raw.isEmpty() || raw.length > 253) return false
            if (!DOMAIN_PATTERN.matches(raw)) return false
            return !raw.contains("..")
        }

        fun empty(): Blocklist = Blocklist(emptyList(), emptySet(), 0, 0L)

        /**
         * 同时兼容两种名单格式：
         * 1. 本项目内置格式：{"version":1,"entries":[{"domain":...}],"allow":[...]}
         * 2. kr22 接口格式：{"entries":[{"domain":...,"match":"exact|suffix","action":"block|allow",...}]}
         *    也接受 items/domains/rules 作为数组键，或根节点直接是数组。
         */
        fun parse(json: String, fallbackUpdatedAt: Long): Blocklist? {
            return try {
                val trimmed = json.trim()
                val root = if (trimmed.startsWith("[")) null else JSONObject(trimmed)
                val array = when {
                    root == null -> JSONArray(trimmed)
                    else -> entriesArray(root) ?: return null
                }

                val parsed = ArrayList<BlocklistEntry>(array.length())
                val allow = mutableSetOf<String>()
                val allowed = LinkedHashMap<String, BlocklistEntry>()
                for (index in 0 until array.length()) {
                    val item = array.opt(index)
                    val obj = item as? JSONObject
                    val rawDomain = when {
                        obj != null -> normalize(obj.optString("domain", ""))
                        item is String -> normalize(item)
                        else -> ""
                    }
                    var domain = rawDomain
                    if (domain.startsWith("*.")) domain = "." + domain.removePrefix("*.")
                    if (domain.isEmpty() || !isValidDomain(domain)) continue

                    val action = obj?.optString("action", "block")?.lowercase().orEmpty()
                    val match = obj?.optString("match", "")?.lowercase().orEmpty()
                    val suffix = domain.startsWith(".") || match.contains("suffix") || match.contains("wildcard")
                    val normalized = if (suffix && !domain.startsWith(".")) ".$domain" else domain

                    if (action == "allow") {
                        allow += normalized
                        allowed[normalized] = BlocklistEntry(
                            domain = normalized,
                            category = obj?.optString("category", "allow")?.ifBlank { "allow" } ?: "allow",
                            packageName = null,
                            source = obj?.optString("source", "")?.ifBlank { null },
                            verified = obj?.optString("verified", "")?.ifBlank { null },
                            note = obj?.optString("note", "")?.ifBlank { null },
                            impact = obj?.optString("impact", "")?.ifBlank { null },
                            vendor = obj?.optString("vendor", "")?.ifBlank { null },
                            harm = obj?.optString("harm", "")?.ifBlank { null },
                            label = obj?.optString("label", "")?.ifBlank { null },
                        )
                        continue
                    }
                    if (action.isNotEmpty() && action != "block" && action != "deny" && action != "reject") continue

                    parsed += BlocklistEntry(
                        domain = normalized,
                        category = obj?.optString("category", "unknown")?.ifBlank { "unknown" } ?: "unknown",
                        packageName = obj?.let { entry ->
                            entry.optString("package", "").ifBlank {
                                entry.optString("component", "")
                            }.ifBlank { null }
                        },
                        source = obj?.optString("source", "")?.ifBlank { null },
                        verified = obj?.optString("verified", "")?.ifBlank { null },
                        note = obj?.optString("note", "")?.ifBlank { null },
                        impact = obj?.let { entry ->
                            entry.optString("impact", "").ifBlank {
                                entry.optString("effects", "")
                            }.ifBlank { null }
                        },
                        vendor = obj?.optString("vendor", "")?.ifBlank { null },
                        harm = obj?.optString("harm", "")?.ifBlank { null },
                        label = obj?.optString("label", "")?.ifBlank { null },
                    )
                }
                if (parsed.isEmpty()) return null

                root?.optJSONArray("allow")?.let { allowArray ->
                    for (index in 0 until allowArray.length()) {
                        val domain = normalize(allowArray.optString(index, ""))
                        if (isValidDomain(domain)) {
                            allow += domain
                            allowed.getOrPut(domain) {
                                BlocklistEntry(
                                    domain = domain,
                                    category = "allow",
                                    packageName = null,
                                    source = null,
                                    verified = null,
                                )
                            }
                        }
                    }
                }

                val updated = root?.let { node ->
                    parseTime(
                        node.optString("updated_at").ifBlank {
                            node.optString("updatedAt").ifBlank {
                                node.optString("updated")
                            }
                        },
                    )
                }

                Blocklist(
                    entries = parsed,
                    allowRaw = allow,
                    version = parseVersion(root?.opt("version")),
                    updatedAtMillis = updated ?: fallbackUpdatedAt,
                    allowEntries = allowed.values.toList(),
                    versionLabel = root?.optString("version").orEmpty().trim(),
                )
            } catch (_: Exception) {
                null
            }
        }

        private fun entriesArray(root: JSONObject): JSONArray? =
            root.optJSONArray("entries")
                ?: root.optJSONArray("items")
                ?: root.optJSONArray("domains")
                ?: root.optJSONArray("rules")

        /** version 可能是数字，也可能是 "2026.12.03-1" 这类字符串；取不到就记 0。 */
        private fun parseVersion(value: Any?): Int = when (value) {
            is Number -> value.toInt()
            is String -> value.takeWhile { it.isDigit() }.take(9).toIntOrNull() ?: 0
            else -> 0
        }

        private fun parseTime(raw: String): Long? {
            if (raw.isBlank()) return null
            return try {
                Instant.parse(raw).toEpochMilli()
            } catch (_: Exception) {
                try {
                    java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli()
                } catch (_: Exception) {
                    null
                }
            }
        }
    }
}
