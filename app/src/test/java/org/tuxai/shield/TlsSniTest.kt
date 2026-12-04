package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.vpn.Tls

class TlsSniTest {
    /** 造一个最小可解析的 ClientHello，SNI 可指定；paddingExtLen 用来模拟长度变化。 */
    private fun clientHello(sni: String?, padding: Int = 0): ByteArray {
        val name = sni?.toByteArray(Charsets.US_ASCII)
        val sniExt = if (name == null) {
            ByteArray(0)
        } else {
            val list = 1 + 2 + name.size
            val ext = ByteArray(4 + 2 + list)
            ext[0] = 0; ext[1] = 0                       // type 0
            ext[2] = ((2 + list) shr 8).toByte(); ext[3] = (2 + list).toByte()
            ext[4] = (list shr 8).toByte(); ext[5] = list.toByte()
            ext[6] = 0                                    // host_name
            ext[7] = (name.size shr 8).toByte(); ext[8] = name.size.toByte()
            System.arraycopy(name, 0, ext, 9, name.size)
            ext
        }
        val padExt = if (padding == 0) ByteArray(0) else {
            val e = ByteArray(4 + padding)
            e[0] = 0x00; e[1] = 0x15                      // type padding
            e[2] = (padding shr 8).toByte(); e[3] = padding.toByte()
            e
        }
        val exts = sniExt + padExt
        val body = java.io.ByteArrayOutputStream()
        body.write(byteArrayOf(0x03, 0x03))               // version
        body.write(ByteArray(32))                         // random
        body.write(ByteArray(1))                          // session id len = 0
        body.write(byteArrayOf(0x00, 0x02, 0x13, 0x01))   // 1 cipher suite
        body.write(byteArrayOf(0x01, 0x00))               // compression: null
        body.write(byteArrayOf((exts.size shr 8).toByte(), exts.size.toByte()))
        body.write(exts)
        val handshake = body.toByteArray()
        val out = java.io.ByteArrayOutputStream()
        out.write(0x16)
        out.write(byteArrayOf(0x03, 0x01))
        out.write(byteArrayOf(((handshake.size + 4) shr 8).toByte(), (handshake.size + 4).toByte()))
        out.write(0x01)
        out.write(byteArrayOf((handshake.size shr 16).toByte(), (handshake.size shr 8).toByte(), handshake.size.toByte()))
        out.write(handshake)
        return out.toByteArray()
    }

    @Test
    fun extractsSni() {
        val hello = clientHello("ads.example.com")
        val result = Tls.parseSni(hello, hello.size)
        assertTrue(result is Tls.Result.Sni)
        assertEquals("ads.example.com", (result as Tls.Result.Sni).name)
    }

    @Test
    fun lowercasesSni() {
        val hello = clientHello("Ads.Example.COM")
        assertEquals("ads.example.com", (Tls.parseSni(hello, hello.size) as Tls.Result.Sni).name)
    }

    @Test
    fun incompleteRecordIsReportedAsIncomplete() {
        val hello = clientHello("ads.example.com")
        assertTrue(Tls.parseSni(hello, 10) is Tls.Result.Incomplete)
    }

    @Test
    fun nonTlsIsNoSni() {
        val data = "GET / HTTP/1.1\r\n\r\n".toByteArray()
        assertTrue(Tls.parseSni(data, data.size) is Tls.Result.NoSni)
    }

    @Test
    fun clientHelloWithoutSniIsNoSni() {
        val hello = clientHello(null)
        assertTrue(Tls.parseSni(hello, hello.size) is Tls.Result.NoSni)
    }

    @Test
    fun paddingExtensionBeforeSniDoesNotBreakParsing() {
        val hello = clientHello("a.b.c.example", padding = 128)
        assertEquals("a.b.c.example", (Tls.parseSni(hello, hello.size) as Tls.Result.Sni).name)
    }
}
