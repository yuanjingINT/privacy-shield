package org.tuxai.shield.data

import org.json.JSONObject

/**
 * 更新清单（运维发布，ed25519 签名覆盖整个清单文件）。
 *
 * fail-closed：任何字段不合法、签名验不过，都当作「没有更新」，绝不退回「直接下载最新包」。
 */
data class UpdateManifest(
    val versionName: String,
    val versionCode: Long,
    val apkUrl: String,
    val apkSha256: String,
    val apkSize: Long,
    val torrentUrl: String? = null,
    val infohash: String? = null,
    val notesUrl: String? = null,
    val publishedAt: String? = null,
    val minCompatibleVersionCode: Long? = null,
    /** 可选的「会关掉什么」变化摘要。 */
    val summary: String? = null,
    /** 清单里的 changes[]，弹窗最多展示三条。 */
    val changes: List<String> = emptyList(),
    /**
     * 备用镜像根地址（数组，每项形如 `https://mirror.example/shield`）。
     * 老客户端忽略未知字段；新客户端用它做清单/APK 的多源兜底。
     */
    val mirrors: List<String> = emptyList(),
) {
    /** 只有 versionCode 更大才算有更新；同版本不提示。 */
    fun isNewerThan(localVersionCode: Long): Boolean = versionCode > localVersionCode

    /** 本地版本低于兼容下限：提示「版本过旧」，但仍然由用户决定是否更新。 */
    fun isBelowCompatibility(localVersionCode: Long): Boolean =
        minCompatibleVersionCode != null && localVersionCode < minCompatibleVersionCode

    fun magnet(): String? {
        val hash = infohash?.trim()?.lowercase().orEmpty()
        if (hash.isBlank()) return null
        val name = "privacy-shield-v$versionName-preview.apk"
        val builder = StringBuilder("magnet:?xt=urn:btih:").append(hash).append("&dn=").append(name)
        if (apkUrl.startsWith("https://")) {
            builder.append("&ws=").append(java.net.URLEncoder.encode(apkUrl, "UTF-8"))
        }
        return builder.toString()
    }

    companion object {
        private val SHA256 = Regex("^[a-f0-9]{64}$")

        fun parse(json: String): UpdateManifest? = try {
            val root = JSONObject(json)
            val versionName = root.optString("versionName").trim()
            val versionCode = root.optLong("versionCode", 0L)
            val apkUrl = root.optString("apk_url").trim()
            val sha = root.optString("apk_sha256").trim().lowercase()
            val size = root.optLong("apk_size", 0L)
            when {
                versionName.isBlank() -> null
                versionCode <= 0L -> null
                !apkUrl.startsWith("https://") -> null
                !SHA256.matches(sha) -> null
                size <= 0L -> null
                else -> UpdateManifest(
                    versionName = versionName,
                    versionCode = versionCode,
                    apkUrl = apkUrl,
                    apkSha256 = sha,
                    apkSize = size,
                    torrentUrl = root.optString("torrent_url").trim().ifBlank { null },
                    infohash = root.optString("infohash").trim().ifBlank { null },
                    notesUrl = root.optString("notes_url").trim().ifBlank { null },
                    publishedAt = root.optString("published_at").trim().ifBlank { null },
                    minCompatibleVersionCode = root.optLong("min_compatible_versionCode", 0L).takeIf { it > 0L }
                        ?: root.optLong("min_compatible_versioncode", 0L).takeIf { it > 0L },
                    summary = root.optString("summary").trim().ifBlank { null },
                    changes = root.optJSONArray("changes")?.let { array ->
                        (0 until array.length()).mapNotNull { index ->
                            array.optString(index).trim().ifBlank { null }
                        }
                    } ?: emptyList(),
                    mirrors = root.optJSONArray("mirrors")?.let { array ->
                        (0 until array.length()).mapNotNull { index ->
                            array.optString(index).trim().ifBlank { null }
                        }
                    } ?: emptyList(),
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}
