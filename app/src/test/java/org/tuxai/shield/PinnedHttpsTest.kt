package org.tuxai.shield

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.data.PinnedHttps

class PinnedHttpsTest {
    private fun bytes(text: String) = text.toByteArray(Charsets.ISO_8859_1)

    @Test
    fun parsesContentLengthBody() {
        val raw = bytes("HTTP/1.1 200 OK\r\nContent-Length: 5\r\nServer: nginx\r\n\r\nhello")
        assertEquals("hello", String(PinnedHttps.parseResponse(raw), Charsets.ISO_8859_1))
    }

    @Test
    fun trimsToContentLengthWhenExtraBytesFollow() {
        val raw = bytes("HTTP/1.1 200 OK\r\nContent-Length: 4\r\n\r\nbodyEXTRA")
        assertEquals("body", String(PinnedHttps.parseResponse(raw), Charsets.ISO_8859_1))
    }

    @Test
    fun decodesChunkedBody() {
        val raw = bytes(
            "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n" +
                "5\r\nhello\r\n6\r\n world\r\n0\r\n\r\n",
        )
        assertEquals("hello world", String(PinnedHttps.parseResponse(raw), Charsets.ISO_8859_1))
    }

    @Test(expected = IOException::class)
    fun rejectsNon2xx() {
        PinnedHttps.parseResponse(bytes("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n"))
    }

    @Test
    fun rejectsIncompleteResponse() {
        val failed = runCatching { PinnedHttps.parseResponse(bytes("HTTP/1.1 200 OK\r\nContent-Length: 5\r\n")) }
        assertTrue(failed.exceptionOrNull() is IOException)
    }
}
