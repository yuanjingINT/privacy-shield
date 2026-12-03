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

    suspend fun refresh(): RefreshOutcome = withContext(Dispatchers.IO) {
        val url = prefs.snapshot().blocklistUrl
        if (!url.startsWith("https://", ignoreCase = true)) {
            return@withContext RefreshOutcome.Failed("只接受 https 名单地址")
        }
        val publicKeys = BlocklistSignature.loadPublicKeys(appContext)
        if (publicKeys.isEmpty()) {
            return@withContext RefreshOutcome.Failed("未内置名单签名公钥，暂用内置/缓存名单")
        }
        val bodyBytes = try {
            fetchBytes(url)
        } catch (error: Exception) {
            return@withContext RefreshOutcome.Failed(error.message ?: "网络请求失败")
        }
        val signature = try {
            fetchSignature(url)
        } catch (error: Exception) {
            return@withContext RefreshOutcome.Failed("签名文件不可用：${error.message ?: "请求失败"}")
        }
        if (!BlocklistSignature.verify(bodyBytes, signature, publicKeys)) {
            return@withContext RefreshOutcome.Failed("名单签名校验失败，已保留旧名单")
        }
        val body = bodyBytes.toString(Charsets.UTF_8)
        val blocklist = Blocklist.parse(body, fallbackUpdatedAt = System.currentTimeMillis())
            ?: return@withContext RefreshOutcome.Failed("名单格式不合法或为空")
        try {
            cacheFile.writeText(body)
        } catch (_: IOException) {
            // 写缓存失败不影响本次使用
        }
        current = blocklist
        source = BlocklistSource.REMOTE
        prefs.setLastRefresh(System.currentTimeMillis())
        RefreshOutcome.Updated(blocklist)
    }

    private fun fetchSignature(listUrl: String): String {
        val candidates = listOf("$listUrl.sig", "$listUrl.minisig")
        var lastError: Exception? = null
        for (candidate in candidates) {
            try {
                return fetchBytes(candidate).toString(Charsets.UTF_8)
            } catch (error: Exception) {
                lastError = error
            }
        }
        throw lastError ?: IOException("签名文件不存在")
    }

    private fun fetchBytes(url: String): ByteArray {
        val connection = URL(url).openConnection() as? HttpsURLConnection
            ?: throw IOException("不是 HTTPS 连接")
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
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
        private const val TIMEOUT_MS = 8_000
        private const val MAX_BYTES = 1_048_576
    }
}
