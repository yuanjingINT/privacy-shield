package org.tuxai.shield.data

import android.content.Context
import androidx.annotation.WorkerThread
import java.io.File
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface RefreshOutcome {
    data class Updated(val blocklist: Blocklist) : RefreshOutcome
    data object Skipped : RefreshOutcome
    data class Failed(val reason: String) : RefreshOutcome
}

enum class BlocklistSource(val label: String) {
    BUNDLED("内置名单"),
    CACHE("本地缓存"),
    REMOTE("在线名单"),
}

class BlocklistRepository(
    context: Context,
    private val prefs: ShieldPreferences,
) {
    private val appContext = context.applicationContext
    private val cacheFile = File(appContext.filesDir, CACHE_NAME)
    private val etagFile = File(appContext.filesDir, ETAG_NAME)

    @Volatile
    var current: Blocklist = loadBundled()
        private set

    @Volatile
    var source: BlocklistSource = BlocklistSource.BUNDLED
        private set

    init {
        restoreCache()
    }

    private fun loadBundled(): Blocklist = try {
        val json = appContext.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
        Blocklist.parse(json, fallbackUpdatedAt = 0L) ?: Blocklist.empty()
    } catch (_: Exception) {
        Blocklist.empty()
    }

    private fun restoreCache() {
        if (!cacheFile.isFile) return
        try {
            val blocklist = Blocklist.parse(cacheFile.readText(), fallbackUpdatedAt = cacheFile.lastModified())
            if (blocklist != null) {
                current = blocklist
                source = BlocklistSource.CACHE
            }
        } catch (_: Exception) {
            // 缓存损坏就继续用内置名单
        }
    }

    @WorkerThread
    suspend fun refreshIfStale(maxAgeMillis: Long = Defaults.REFRESH_INTERVAL_MS): RefreshOutcome {
        val age = System.currentTimeMillis() - prefs.snapshot().lastRefresh
        if (age in 0 until maxAgeMillis && source != BlocklistSource.BUNDLED) return RefreshOutcome.Skipped
        return refresh()
    }

    /**
     * 实时/前台用的条件请求：带上上次的 ETag，304 就什么都不做（Skipped），
     * 只有内容真变了才下载、验签、热替换。失败保持旧名单，不弹错。
     */
    suspend fun refreshConditional(): RefreshOutcome = refresh(conditional = true)

    suspend fun refresh(): RefreshOutcome = refresh(conditional = false)

    /**
     * 多源拉名单：上次成功的源 → 主源 → 清单 `mirrors[]` → 内置镜像。
     *
     * 每个源都必须验签——任意源都可能被冒充，签名是唯一信任根；任一源拿到且验签通过就热替换，
     * 全失败保持旧名单并返回 Failed（自动刷新路径不弹错）。
     */
    private suspend fun refresh(conditional: Boolean): RefreshOutcome = withContext(Dispatchers.IO) {
        val settings = prefs.snapshot()
        val primary = settings.blocklistUrl
        if (!primary.startsWith("https://", ignoreCase = true)) {
            return@withContext RefreshOutcome.Failed("只接受 https 名单地址")
        }
        val publicKeys = BlocklistSignature.loadPublicKeys(appContext)
        if (publicKeys.isEmpty()) {
            return@withContext RefreshOutcome.Failed("未内置名单签名公钥，暂用内置/缓存名单")
        }

        var lastReason = "所有源都不可用"
        for ((index, url) in candidateSources(settings, primary).withIndex()) {
            val isPrimary = url == primary
            val useConditional = conditional && isPrimary
            val timeout = if (index == 0 || isPrimary) TIMEOUT_MS else FALLBACK_TIMEOUT_MS
            try {
                val bodyBytes = if (useConditional) {
                    fetchConditional(url, readEtag(), timeout) ?: run {
                        // 主源 304：内容没变，不算失败
                        prefs.setLastRefresh(System.currentTimeMillis())
                        return@withContext RefreshOutcome.Skipped
                    }
                } else {
                    fetchBytes(url, timeout)
                }
                val signature = fetchSignature(url, timeout)
                if (!BlocklistSignature.verify(bodyBytes, signature, publicKeys)) {
                    lastReason = "名单签名校验失败：$url"
                    continue
                }
                val body = bodyBytes.toString(Charsets.UTF_8)
                val blocklist = Blocklist.parse(body, fallbackUpdatedAt = System.currentTimeMillis())
                if (blocklist == null) {
                    lastReason = "名单格式不合法或为空：$url"
                    continue
                }
                runCatching { cacheFile.writeText(body) }
                current = blocklist
                source = BlocklistSource.REMOTE
                prefs.setLastRefresh(System.currentTimeMillis())
                prefs.setBlocklistLastGoodSource(url)
                return@withContext RefreshOutcome.Updated(blocklist)
            } catch (error: Exception) {
                lastReason = "${error.message ?: "网络请求失败"}：$url"
            }
        }
        RefreshOutcome.Failed(lastReason)
    }

    private fun candidateSources(settings: ShieldSettings, primary: String): List<String> =
        BlocklistSources.candidates(settings, primary)

    private fun fetchSignature(listUrl: String, timeoutMs: Int = TIMEOUT_MS): String {
        val candidates = listOf("$listUrl.sig", "$listUrl.minisig")
        var lastError: Exception? = null
        for (candidate in candidates) {
            try {
                return fetchBytes(candidate, timeoutMs).toString(Charsets.UTF_8)
            } catch (error: Exception) {
                lastError = error
            }
        }
        throw lastError ?: IOException("签名文件不存在")
    }

    private fun readEtag(): String? = runCatching {
        etagFile.readText().trim().ifBlank { null }
    }.getOrNull()

    private fun saveEtag(etag: String?) {
        if (etag.isNullOrBlank()) return
        runCatching { etagFile.writeText(etag) }
    }

    /** 返回 null 表示 304（内容没变）。 */
    private fun fetchConditional(url: String, etag: String?, timeoutMs: Int = TIMEOUT_MS): ByteArray? {
        val connection = URL(url).openConnection() as? HttpsURLConnection
            ?: throw IOException("不是 HTTPS 连接")
        connection.connectTimeout = timeoutMs
        connection.readTimeout = timeoutMs
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/json")
        if (!etag.isNullOrBlank()) connection.setRequestProperty("If-None-Match", etag)
        try {
            val code = connection.responseCode
            if (code == HttpsURLConnection.HTTP_NOT_MODIFIED) return null
            if (code != HttpsURLConnection.HTTP_OK) throw IOException("HTTP $code")
            saveEtag(connection.getHeaderField("ETag"))
            val bytes = connection.inputStream.use { it.readBytes() }
            if (bytes.size > MAX_BYTES) throw IOException("文件超出大小上限")
            return bytes
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchBytes(url: String, timeoutMs: Int = TIMEOUT_MS): ByteArray {
        val connection = URL(url).openConnection() as? HttpsURLConnection
            ?: throw IOException("不是 HTTPS 连接")
        connection.connectTimeout = timeoutMs
        connection.readTimeout = timeoutMs
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/json")
        try {
            val code = connection.responseCode
            if (code != HttpsURLConnection.HTTP_OK) throw IOException("HTTP $code")
            val bytes = connection.inputStream.use { it.readBytes() }
            if (bytes.size > MAX_BYTES) throw IOException("文件超出大小上限")
            return bytes
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val ASSET_NAME = "blocklist.json"
        private const val CACHE_NAME = "blocklist.cache.json"
        private const val ETAG_NAME = "blocklist.etag"
        private const val TIMEOUT_MS = 8_000
        /** 回退源不等太久：主源/上次成功的源失败后，镜像再各等 8 秒会让前台卡太久。 */
        private const val FALLBACK_TIMEOUT_MS = 4_000
        private const val MAX_BYTES = 1_048_576
    }
}

/**
 * 名单候选源：顺序与去重规则单独放这里，便于单测。
 *
 * 顺序固定为「上次验签通过的源 → 主源 → 清单 `mirrors[]` 里的 `<base>/list.json` → 内置镜像」。
 * 每个源都要过签名验证，所以这里只负责「试的顺序」，不负责信任。
 */
internal object BlocklistSources {
    fun candidates(settings: ShieldSettings, primary: String): List<String> {
        val out = LinkedHashSet<String>()
        settings.blocklistLastGoodSource.trim()
            .takeIf { it.startsWith("https://", ignoreCase = true) }
            ?.let { out += it }
        out += primary
        val manifestMirrors = runCatching {
            UpdateManifest.parse(settings.updateCachedManifest)?.mirrors ?: emptyList()
        }.getOrDefault(emptyList())
        (manifestMirrors + Defaults.UPDATE_MIRROR_BASES).forEach { base ->
            val trimmed = base.trim().trimEnd('/')
            if (trimmed.startsWith("https://", ignoreCase = true)) out += "$trimmed/list.json"
        }
        return out.toList()
    }
}
