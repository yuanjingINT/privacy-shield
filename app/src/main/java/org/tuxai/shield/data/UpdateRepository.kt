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
    /** 本机 APK 的签名不是发布签名（例如 F-Droid 版）：不弹更新，避免装不上还反复提示。 */
    data object SignatureMismatch : UpdateCheck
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
        val cached = runCatching { UpdateManifest.parse(snapshot.updateCachedManifest) }.getOrNull()
        val candidates = UpdateSources.manifestUrls(
            primary = Defaults.UPDATE_MANIFEST_URL,
            lastGood = snapshot.updateLastGoodSource.ifBlank { null },
            cachedMirrors = cached?.mirrors ?: emptyList(),
            builtInMirrors = Defaults.UPDATE_MIRROR_BASES,
            pinned = Defaults.UPDATE_PINNED_SOURCE,
        )
        val keys = BlocklistSignature.loadPublicKeys(appContext)
        val result = try {
            if (keys.isEmpty()) {
                UpdateCheck.Failed("本机没有可用公钥")
            } else {
                fetchFirstValidManifest(candidates, keys) ?: UpdateCheck.Failed(
                    if (candidates.size <= 1) {
                        "更新源连不上（${candidates.size} 个源都试过了）"
                    } else {
                        "所有更新源都连不上（${candidates.size} 个源都试过了），可能被墙"
                    },
                )
            }
        } finally {
            // 无论成功失败都记时间：查更新最多 24 小时一次，失败也不反复打服务器
            prefs.setUpdateLastCheck(now)
        }
        result
    }

    /**
     * 依次尝试候选清单，谁先「取到 + 验签通过 + 字段合法」就用谁。
     * 镜像被篡改也过不了签名，所以多源只是提高可达性，不降低安全性。
     */
    private suspend fun fetchFirstValidManifest(
        candidates: List<UpdateSources.Source>,
        keys: List<ByteArray>,
    ): UpdateCheck? {
        for (source in candidates) {
            try {
                val body = httpGet(source, timeoutMs = SOURCE_TIMEOUT_MS)
                val signature = fetchSignature(source)
                    ?: throw IOException("取不到签名")
                if (!BlocklistSignature.verify(body, signature, keys)) {
                    throw IOException("签名校验失败")
                }
                val text = body.toString(Charsets.UTF_8)
                val manifest = UpdateManifest.parse(text)
                    ?: throw IOException("清单字段不合法")
                prefs.setUpdateLastGoodSource(source.url)
                prefs.setUpdateCachedManifest(text)
                if (!signerMatchesRelease()) {
                    return UpdateCheck.SignatureMismatch
                }
                val local = localVersionCode()
                return if (!manifest.isNewerThan(local)) {
                    UpdateCheck.UpToDate(manifest.versionName)
                } else {
                    UpdateCheck.Available(manifest, manifest.isBelowCompatibility(local))
                }
            } catch (error: Exception) {
                // 换下一个源；全部失败时由调用方给出「所有源都连不上」的结论
            }
        }
        return null
    }

    /** 全源失败时给 UI 用：上次成功记下的清单里的磁力链接。 */
    suspend fun cachedMagnet(): String? {
        val cached = prefs.snapshot().updateCachedManifest
        return runCatching { UpdateManifest.parse(cached)?.magnet() }.getOrNull()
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
        val mirrors = manifest.mirrors + Defaults.UPDATE_MIRROR_BASES
        val candidates = UpdateSources.apkUrls(manifest.apkUrl, mirrors, Defaults.UPDATE_PINNED_SOURCE)
        var lastError: Exception? = null
        for (source in candidates) {
            try {
                downloadOne(source, target, manifest, onProgress)
                onProgress(1f)
                return@withContext target
            } catch (error: Exception) {
                lastError = error
                if (target.exists()) target.delete()
            }
        }
        throw IOException(
            "所有下载源都失败（${candidates.size} 个）：${lastError?.message ?: "未知错误"}",
        )
    }

    /** 从单个 URL 下到 target 并校验大小 + sha256；任何不符都删文件抛异常，让外层换源。 */
    private fun downloadOne(
        source: UpdateSources.Source,
        target: File,
        manifest: UpdateManifest,
        onProgress: (Float) -> Unit,
    ) {
        val connection = (URL(source.url).openConnection() as HttpsURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        // 直连 IP 的兜底源：证书按 tlsHost 校验，Host/SNI 也用它（见 PinnedHttps）
        val pinnedIp = source.pinnedIp
        if (pinnedIp != null) {
            val body = PinnedHttps.get(
                url = source.url,
                ip = pinnedIp,
                tlsHost = source.tlsHost ?: URL(source.url).host,
                timeoutMs = 30_000,
            )
            target.writeBytes(body)
            if (body.size.toLong() != manifest.apkSize) {
                throw IOException("大小不符（期望 ${manifest.apkSize}，实际 ${body.size}）")
            }
            val actual = UpdateHashing.sha256Hex(body)
            if (!actual.equals(manifest.apkSha256, ignoreCase = true)) throw IOException("sha256 不符")
            return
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
                            onProgress((written.toFloat() / manifest.apkSize).coerceIn(0f, 0.99f))
                        }
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (written != manifest.apkSize) {
                throw IOException("大小不符（期望 ${manifest.apkSize}，实际 $written）")
            }
            if (!actual.equals(manifest.apkSha256, ignoreCase = true)) {
                throw IOException("sha256 不符")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchSignature(source: UpdateSources.Source): String? {
        for (suffix in listOf(".sig", ".minisig")) {
            val candidate = source.copy(url = source.url + suffix)
            val text = runCatching {
                httpGet(candidate, timeoutMs = SOURCE_TIMEOUT_MS).toString(Charsets.UTF_8)
            }.getOrNull()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    private fun httpGet(source: UpdateSources.Source, timeoutMs: Int): ByteArray {
        val pinnedIp = source.pinnedIp
        if (pinnedIp != null) {
            return PinnedHttps.get(
                url = source.url,
                ip = pinnedIp,
                tlsHost = source.tlsHost ?: URL(source.url).host,
                timeoutMs = timeoutMs,
            )
        }
        val connection = (URL(source.url).openConnection() as HttpsURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
        }
        return try {
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    /**
     * 本机是否用我们的发布证书签名。F-Droid 版用 F-Droid 的密钥签名，装不上我们的 APK，
     * 所以在这种构建上直接关掉更新提示，而不是让用户点「更新」再失败。
     * debug 构建本来就不是发布证书，跳过检查，免得本地联调被挡。
     */
    private fun signerMatchesRelease(): Boolean {
        val debuggable = (appContext.applicationInfo.flags and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (debuggable) return true
        return runCatching {
            val info = appContext.packageManager.getPackageInfo(
                appContext.packageName,
                android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES,
            )
            val signer = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return true
            val digest = MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
                .joinToString("") { "%02x".format(it) }
            digest.equals(Defaults.EXPECTED_APK_CERT_SHA256, ignoreCase = true)
        }.getOrDefault(true)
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

    private companion object {
        /** 每个源 3 秒：够拿一份 1 KB 的清单，又不至于把用户晾在那。 */
        const val SOURCE_TIMEOUT_MS = 3_000
    }
}
