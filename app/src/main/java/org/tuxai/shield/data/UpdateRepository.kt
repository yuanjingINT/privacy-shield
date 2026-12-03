package org.tuxai.shield.data

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface UpdateCheck {
    data class Available(val manifest: UpdateManifest, val belowCompatibility: Boolean) : UpdateCheck
    data class UpToDate(val versionName: String) : UpdateCheck
    data class Failed(val reason: String) : UpdateCheck
    data object Skipped : UpdateCheck
}

/** 校验用的小工具：流式计算 sha256，边下边算，避免把 APK 整个读进内存。 */
object UpdateHashing {
    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/**
 * 更新检查与下载。
 *
 * 顺序不可颠倒：先验清单签名，再验 APK 的 sha256；任一失败就拒绝，绝不在验签失败时退回
 * 「直接下载最新包」——那等于把更新通道交给任何能改 kr22 的人。
 */
class UpdateRepository(
    context: Context,
    private val prefs: ShieldPreferences,
) {
    private val appContext = context.applicationContext

    suspend fun check(force: Boolean): UpdateCheck = withContext(Dispatchers.IO) {
        val snapshot = prefs.snapshot()
        val now = System.currentTimeMillis()
        if (!force && now - snapshot.updateLastCheck < Defaults.UPDATE_CHECK_INTERVAL_MS) {
            return@withContext UpdateCheck.Skipped
        }
        val result = try {
            val body = httpGet(Defaults.UPDATE_MANIFEST_URL)
            val signature = fetchSignature(Defaults.UPDATE_MANIFEST_URL)
                ?: return@withContext UpdateCheck.Failed("取不到清单签名")
            val keys = BlocklistSignature.loadPublicKeys(appContext)
            if (keys.isEmpty()) return@withContext UpdateCheck.Failed("本机没有可用公钥")
            if (!BlocklistSignature.verify(body, signature, keys)) {
                return@withContext UpdateCheck.Failed("清单签名校验失败")
            }
            val manifest = UpdateManifest.parse(body.toString(Charsets.UTF_8))
                ?: return@withContext UpdateCheck.Failed("清单字段不合法")
            val local = localVersionCode()
            if (!manifest.isNewerThan(local)) {
                UpdateCheck.UpToDate(manifest.versionName)
            } else {
                UpdateCheck.Available(manifest, manifest.isBelowCompatibility(local))
            }
        } catch (error: Exception) {
            UpdateCheck.Failed(error.message ?: "网络错误")
        } finally {
            // 无论成功失败都记时间：查更新最多 24 小时一次，失败也不反复打服务器
            prefs.setUpdateLastCheck(now)
        }
        result
    }

    /** 下载到缓存并校验；校验失败会删除文件并抛异常，调用方不得安装。 */
    suspend fun download(
        manifest: UpdateManifest,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val target = File(appContext.cacheDir, "update-${manifest.versionCode}.apk")
        // 上次下完但没装成（例如还没允许安装未知应用）：校验通过就直接复用，不重复下载
        if (target.isFile && target.length() == manifest.apkSize &&
            UpdateHashing.sha256Hex(target).equals(manifest.apkSha256, ignoreCase = true)
        ) {
            onProgress(1f)
            return@withContext target
        }
        if (target.exists()) target.delete()
        val connection = (URL(manifest.apkUrl).openConnection() as HttpsURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        written += read
                        if (manifest.apkSize > 0) {
                            onProgress((written.toFloat() / manifest.apkSize).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (written != manifest.apkSize) {
                target.delete()
                throw IOException("大小不符（期望 ${manifest.apkSize}，实际 $written）")
            }
            if (!actual.equals(manifest.apkSha256, ignoreCase = true)) {
                target.delete()
                throw IOException("sha256 不符")
            }
            onProgress(1f)
            target
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchSignature(manifestUrl: String): String? {
        for (candidate in listOf("$manifestUrl.sig", "$manifestUrl.minisig")) {
            val text = runCatching { httpGet(candidate).toString(Charsets.UTF_8) }.getOrNull()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    private fun httpGet(url: String): ByteArray {
        val connection = (URL(url).openConnection() as HttpsURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
        }
        return try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    fun localVersionCode(): Long = runCatching {
        val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }.getOrDefault(0L)

    fun localVersionName(): String = runCatching {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
    }.getOrNull() ?: "unknown"
}
