package org.tuxai.shield.data

import android.content.Context
import java.security.MessageDigest
import java.util.Base64
import net.i2p.crypto.eddsa.EdDSAEngine
import net.i2p.crypto.eddsa.EdDSAPublicKey
import net.i2p.crypto.eddsa.spec.EdDSANamedCurveTable
import net.i2p.crypto.eddsa.spec.EdDSAPublicKeySpec

/**
 * 名单签名校验（Ed25519）。
 *
 * 信任模型：kr22 上只放公钥对应的私钥签名后的名单；App 内置公钥。
 * 即使 kr22 被拿下、攻击者改写名单，没有私钥就签不出合法签名，App 会拒用并保留旧名单。
 *
 * 签名文件格式（二选一）：
 * 1. 纯 base64 的 64 字节 Ed25519 签名（推荐，文件 list.json.sig）；
 * 2. minisign 风格：第二行 base64（74 字节 = 算法 2 + key id 8 + 签名 64），取末尾 64 字节。
 */
object BlocklistSignature {
    private const val PUBLIC_KEYS_ASSET = "blocklist-public.keys"
    private const val LEGACY_PUBLIC_KEY_ASSET = "blocklist-public.key"

    /**
     * 读取可接受公钥集合：每行一把 base64，`#` 开头为注释。
     * 没有任何可用公钥时返回空列表（调用方必须 fail-closed）。
     */
    fun loadPublicKeys(context: Context): List<ByteArray> {
        val keys = LinkedHashMap<String, ByteArray>()
        runCatching {
            context.assets.open(PUBLIC_KEYS_ASSET).bufferedReader().use { it.readText() }
        }.getOrNull()?.let { text ->
            decodeKeys(text).forEach { keys[it.toHex()] = it }
        }
        if (keys.isEmpty()) {
            // 兼容旧版单文件
            runCatching {
                context.assets.open(LEGACY_PUBLIC_KEY_ASSET).bufferedReader().use { it.readText() }
            }.getOrNull()?.let(::decodeKey)?.let { keys[it.toHex()] = it }
        }
        return keys.values.toList()
    }

    fun decodeKeys(text: String): List<ByteArray> = text.lineSequence()
        .map(String::trim)
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .mapNotNull(::decodeKey)
        .distinctBy { it.toHex() }
        .toList()

    fun decodeKey(text: String): ByteArray? = try {
        val decoded = Base64.getDecoder().decode(squash(text))
        decoded.takeIf { it.size == 32 }
    } catch (_: Exception) {
        null
    }

    fun parseSignature(text: String): ByteArray? {
        val trimmed = text.trim()
        // 兼容 {"signature":"..."} 的 JSON 包装
        if (trimmed.startsWith("{")) {
            val raw = Regex("\"signature\"\\s*:\\s*\"([A-Za-z0-9+/=]+)\"").find(trimmed)?.groupValues?.get(1)
                ?: return null
            return decodeSignature(raw)
        }
        val squashed = squash(trimmed)
        decodeSignature(squashed)?.let { return it }
        // minisign：逐行找可解码的 74 字节
        return trimmed.lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("untrusted comment") && !it.startsWith("trusted comment") }
            .mapNotNull(::decodeSignature)
            .firstOrNull { it.isNotEmpty() }
    }

    fun verify(data: ByteArray, signatureText: String, publicKey: ByteArray): Boolean {
        val signature = parseSignature(signatureText) ?: return false
        if (signature.size != 64 || publicKey.size != 32) return false
        return runCatching {
            val spec = EdDSANamedCurveTable.getByName(EdDSANamedCurveTable.ED_25519)
            val key = EdDSAPublicKey(EdDSAPublicKeySpec(publicKey, spec))
            val engine = EdDSAEngine(MessageDigest.getInstance(spec.hashAlgorithm))
            engine.initVerify(key)
            engine.update(data)
            engine.verify(signature)
        }.getOrDefault(false)
    }

    /** 公钥集合：任何一把验过即接受，用于 key 轮换过渡。 */
    fun verify(data: ByteArray, signatureText: String, publicKeys: List<ByteArray>): Boolean =
        publicKeys.any { verify(data, signatureText, it) }

    private fun ByteArray.toHex(): String = joinToString("") { byte -> "%02x".format(byte) }

    private fun decodeSignature(raw: String): ByteArray? = try {
        val decoded = Base64.getDecoder().decode(raw)
        when (decoded.size) {
            64 -> decoded
            74 -> decoded.copyOfRange(10, 74)
            else -> null
        }
    } catch (_: Exception) {
        null
    }

    private fun squash(text: String): String = text
        .lineSequence()
        .filterNot { it.startsWith("untrusted comment") || it.startsWith("trusted comment") }
        .joinToString("")
        .trim()
}
