package org.tuxai.shield.data

/**
 * 更新源的选择与改写（纯逻辑，单测覆盖）。
 *
 * 约定：镜像的根就是 kr22 上 `/shield` 那一层的镜像，布局完全一致：
 *
 * ```
 * <base>/latest.json
 * <base>/apk/privacy-shield-vX.apk
 * <base>/apk/privacy-shield-vX.torrent
 * <base>/list.json
 * ```
 *
 * 所以客户端只需要把「主源 URL 里的文件名」搬到镜像根下，不必知道主源路径前缀。
 * 镜像内容由运维从 kr22 单向同步，签名原样保留——镜像只能决定「给不给」，不能决定「给什么」。
 */
object UpdateSources {
    /**
     * 一个候选更新源。`pinnedIp` 非空时直连该 IP、TLS 仍按 `tlsHost` 校验证书（见 [PinnedHttps]）。
     */
    data class Source(
        val url: String,
        val pinnedIp: String? = null,
        val tlsHost: String? = null,
    )

    fun normalizeBase(raw: String): String? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        return trimmed.trimEnd('/')
    }

    /**
     * 清单候选地址，按尝试顺序：上次成功的源 → 主源 → 清单里带的镜像 → 代码内置镜像。
     * 去重后返回；非 https 的条目直接丢掉。
     */
    fun manifestUrls(
        primary: String,
        lastGood: String?,
        cachedMirrors: List<String>,
        builtInMirrors: List<String>,
        pinned: Source? = null,
    ): List<Source> {
        val ordered = ArrayList<Source>()
        lastGood?.let { ordered += Source(it) }
        ordered += Source(primary)
        (cachedMirrors + builtInMirrors).forEach { raw ->
            normalizeBase(raw)?.let { ordered += Source("$it/latest.json") }
        }
        pinned?.let { ordered += it }
        return ordered
            .filter { it.url.startsWith("https://", ignoreCase = true) }
            .distinctBy { it.url }
    }

    /** 只取 URL 的最后一段文件名，用来在镜像上拼同样的文件名。 */
    fun fileName(url: String): String? {
        val path = url.trim().substringBefore('?').substringBefore('#')
        val name = path.substringAfterLast('/')
        return name.ifBlank { null }
    }

    /** APK 候选：主源清单里的 apk_url 优先，后面跟每个镜像同名文件。 */
    fun apkUrls(apkUrl: String, mirrors: List<String>, pinned: Source? = null): List<Source> {
        val name = fileName(apkUrl) ?: return listOf(Source(apkUrl))
        val candidates = ArrayList<Source>()
        candidates += Source(apkUrl)
        mirrors.forEach { raw ->
            normalizeBase(raw)?.let { candidates += Source("$it/apk/$name") }
        }
        pinned?.let { p ->
            val base = p.url.substringBefore("/latest.json")
            candidates += Source("$base/apk/$name", p.pinnedIp, p.tlsHost)
        }
        return candidates.distinctBy { it.url }
    }

    /** 种子候选：`torrent_url` 走主源，镜像按同名文件拼。 */
    fun torrentUrls(torrentUrl: String?, mirrors: List<String>): List<String> {
        if (torrentUrl.isNullOrBlank()) return emptyList()
        val name = fileName(torrentUrl) ?: return listOf(torrentUrl)
        val candidates = ArrayList<String>()
        candidates += torrentUrl
        mirrors.forEach { raw ->
            normalizeBase(raw)?.let { candidates += "$it/apk/$name" }
        }
        return candidates.distinct()
    }
}
