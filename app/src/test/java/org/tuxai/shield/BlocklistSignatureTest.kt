package org.tuxai.shield

import java.security.MessageDigest
import java.util.Base64
import net.i2p.crypto.eddsa.EdDSAEngine
import net.i2p.crypto.eddsa.EdDSAPrivateKey
import net.i2p.crypto.eddsa.EdDSAPublicKey
import net.i2p.crypto.eddsa.spec.EdDSANamedCurveTable
import net.i2p.crypto.eddsa.spec.EdDSAPrivateKeySpec
import net.i2p.crypto.eddsa.spec.EdDSAPublicKeySpec
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.data.BlocklistSignature

class BlocklistSignatureTest {
    private val spec = EdDSANamedCurveTable.getByName(EdDSANamedCurveTable.ED_25519)
    private val seed = ByteArray(32) { index -> (index + 1).toByte() }
    private val privateKey = EdDSAPrivateKey(EdDSAPrivateKeySpec(seed, spec))
    private val publicKey = EdDSAPublicKey(EdDSAPublicKeySpec(privateKey.abyte, spec))

    private fun sign(data: ByteArray): ByteArray {
        val engine = EdDSAEngine(MessageDigest.getInstance(spec.hashAlgorithm))
        engine.initSign(privateKey)
        engine.update(data)
        return engine.sign()
    }

    @Test
    fun verifiesRawBase64Signature() {
        val data = """{"version":"test","entries":[]}""".toByteArray()
        val signature = Base64.getEncoder().encodeToString(sign(data))
        assertTrue(BlocklistSignature.verify(data, signature, publicKey.abyte))
    }

    @Test
    fun rejectsTamperedPayload() {
        val data = """{"version":"test"}""".toByteArray()
        val signature = Base64.getEncoder().encodeToString(sign(data))
        val tampered = """{"version":"evil"}""".toByteArray()
        assertFalse(BlocklistSignature.verify(tampered, signature, publicKey.abyte))
    }

    @Test
    fun acceptsMinisignStyle74Bytes() {
        val data = "list body".toByteArray()
        val raw = sign(data)
        val minisign = ByteArray(74)
        minisign[0] = 'E'.code.toByte()
        minisign[1] = 'd'.code.toByte()
        System.arraycopy(raw, 0, minisign, 10, 64)
        val text = "untrusted comment: signature\n" + Base64.getEncoder().encodeToString(minisign) + "\ntrusted comment: x\nAAAA"
        assertTrue(BlocklistSignature.verify(data, text, publicKey.abyte))
    }

    @Test
    fun decodesPublicKeyText() {
        val encoded = Base64.getEncoder().encodeToString(publicKey.abyte)
        val decoded = BlocklistSignature.decodeKey(encoded)
        assertNotNull(decoded)
        assertTrue(decoded!!.contentEquals(publicKey.abyte))
        assertFalse(BlocklistSignature.verify(ByteArray(0), "AAAA", decoded))
    }

    @Test
    fun acceptsSignatureFromAnyKeyInSet() {
        val otherSeed = ByteArray(32) { index -> (index + 99).toByte() }
        val otherKey = EdDSAPrivateKey(EdDSAPrivateKeySpec(otherSeed, spec))
        val otherPublic = EdDSAPublicKey(EdDSAPublicKeySpec(otherKey.abyte, spec))
        val data = "rotation test".toByteArray()
        val engine = EdDSAEngine(MessageDigest.getInstance(spec.hashAlgorithm))
        engine.initSign(otherKey)
        engine.update(data)
        val signature = Base64.getEncoder().encodeToString(engine.sign())

        assertFalse("只认老 key 时应失败", BlocklistSignature.verify(data, signature, listOf(publicKey.abyte)))
        assertTrue(
            "集合内含新 key 时应通过",
            BlocklistSignature.verify(data, signature, listOf(publicKey.abyte, otherPublic.abyte)),
        )
    }

    @Test
    fun decodesMultiKeyFileWithComments() {
        val text = """
            # comment
            ${Base64.getEncoder().encodeToString(publicKey.abyte)}

            ${Base64.getEncoder().encodeToString(publicKey.abyte)}
        """.trimIndent()
        val keys = BlocklistSignature.decodeKeys(text)
        assertEquals(1, keys.size)
    }
}
