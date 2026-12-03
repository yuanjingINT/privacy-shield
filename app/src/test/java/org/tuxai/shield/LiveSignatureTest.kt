package org.tuxai.shield

import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.tuxai.shield.data.Blocklist
import org.tuxai.shield.data.BlocklistSignature

/**
 * 用仓库内置公钥验证线上名单签名，默认跳过：
 * ./gradlew testDebugUnitTest -Dshield.live=true
 */
class LiveSignatureTest {
    private fun get(url: String): ByteArray {
        val connection = URL(url).openConnection() as HttpsURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("Accept", "*/*")
        try {
            check(connection.responseCode == 200) { "HTTP ${connection.responseCode} for $url" }
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun liveListVerifiesWithEmbeddedPublicKey() {
        assumeTrue(System.getProperty("shield.live") == "true")
        val keyFile = File("src/main/assets/blocklist-public.keys")
        val publicKeys = BlocklistSignature.decodeKeys(keyFile.readText())
        assertTrue("内置公钥无法解析", publicKeys.isNotEmpty())

        val listUrl = "https://dns.tuxai.org/shield/list.json"
        val body = get(listUrl)
        val signature = runCatching { get("$listUrl.sig").toString(Charsets.UTF_8) }
            .getOrElse { get("$listUrl.minisig").toString(Charsets.UTF_8) }

        assertTrue("线上名单验签失败", BlocklistSignature.verify(body, signature, publicKeys))
        val parsed = Blocklist.parse(body.toString(Charsets.UTF_8), 0L)
        assertNotNull(parsed)
        println("[live] signature ok: ${parsed!!.size} block entries, ${body.size} bytes")

        // 改一个字节必须失败（防止实现只比较类型不验内容）
        val tampered = body.copyOf()
        tampered[tampered.size / 2] = (tampered[tampered.size / 2].toInt() xor 0x01).toByte()
        assertFalse(BlocklistSignature.verify(tampered, signature, publicKeys))
    }
}
