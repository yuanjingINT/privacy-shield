package org.tuxai.shield.adb

import android.content.Context
import org.json.JSONObject

data class AdbEntry(
    val packageName: String,
    val label: String,
    val risk: String,
    val safeForUnknown: Boolean,
    val verified: String,
    val source: String?,
)

data class AdbGroup(
    val id: String,
    val label: String,
    val appliesTo: String,
    val status: String,
    val region: String,
    val entries: List<AdbEntry>,
) {
    val verified: Boolean get() = status == "verified"
}

/**
 * 停用清单从 assets 读取，按机型/版本分组；未知机型只取 safe_for_unknown 的条目。
 * 数据没核对过的分组只做展示，不生成命令。
 */
object AdbTargets {
    fun load(context: Context): List<AdbGroup> {
        val json = runCatching {
            context.assets.open("adb-targets.json").bufferedReader().use { it.readText() }
        }.getOrNull() ?: return emptyList()
        return runCatching {
            val root = JSONObject(json)
            val groups = root.optJSONArray("groups") ?: return emptyList()
            buildList {
                for (index in 0 until groups.length()) {
                    val group = groups.optJSONObject(index) ?: continue
                    val entries = group.optJSONArray("entries") ?: continue
                    val parsed = buildList {
                        for (entryIndex in 0 until entries.length()) {
                            val entry = entries.optJSONObject(entryIndex) ?: continue
                            val pkg = entry.optString("package", "")
                            if (pkg.isBlank()) continue
                            add(
                                AdbEntry(
                                    packageName = pkg,
                                    label = entry.optString("label", pkg),
                                    risk = entry.optString("risk", ""),
                                    safeForUnknown = entry.optBoolean("safe_for_unknown", false),
                                    verified = entry.optString("verified", "待核"),
                                    source = entry.optString("source", "").ifBlank { null },
                                ),
                            )
                        }
                    }
                    if (parsed.isEmpty()) continue
                    add(
                        AdbGroup(
                            id = group.optString("id", "group-$index"),
                            label = group.optString("label", ""),
                            appliesTo = group.optString("applies_to", ""),
                            status = group.optString("status", "needs-review"),
                            region = group.optString("region", "all"),
                            entries = parsed,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /** 通用安全子集：只有明确标记 safe_for_unknown 且所在分组已核对的条目。 */
    fun safeSubset(groups: List<AdbGroup>): List<AdbEntry> =
        groups.filter { it.verified }.flatMap { group -> group.entries.filter { it.safeForUnknown } }

    fun pendingGroups(groups: List<AdbGroup>): List<AdbGroup> =
        groups.filter { !it.verified }
}
