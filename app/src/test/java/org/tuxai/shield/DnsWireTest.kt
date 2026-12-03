package org.tuxai.shield

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.vpn.DnsWire

class DnsWireTest {
    private fun dnsQuery(name: String, type: Int, id: Int = 0x1234, edns: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        out.write((id shr 8) and 0xFF)
        out.write(id and 0xFF)
        out.write(0x01) // RD
        out.write(0x00)
        out.write(0x00); out.write(0x01) // QDCOUNT
        out.write(0x00); out.write(0x00) // ANCOUNT
        out.write(0x00); out.write(0x00) // NSCOUNT
        out.write(0x00); out.write(if (edns) 1 else 0) // ARCOUNT
        name.split('.').forEach { label ->
            out.write(label.length and 0xFF)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0)
        out.write((type shr 8) and 0xFF); out.write(type and 0xFF)
        out.write(0x00); out.write(0x01)
        if (edns) {
            out.write(0x00) // root
            out.write(0x00); out.write(0x29) // OPT
            out.write(0x10); out.write(0x00) // 4096
            out.write(0x00); out.write(0x00); out.write(0x00); out.write(0x00)
            out.write(0x00); out.write(0x00)
        }
        return out.toByteArray()
    }

    @Test
    fun parsesQuestionNameAndType() {
        val query = DnsWire.parseQuery(dnsQuery("dm.wo.com.cn", DnsWire.TYPE_A))
        assertNotNull(query)
        assertEquals("dm.wo.com.cn", query!!.name)
        assertEquals(DnsWire.TYPE_A, query.type)
        assertEquals(0x1234, query.id)
        assertTrue(query.recursionDesired)
    }

    @Test
    fun blockedAResolvesToZero() {
        val query = DnsWire.parseQuery(dnsQuery("dm.wo.com.cn", DnsWire.TYPE_A))!!
        val response = DnsWire.buildBlockedResponse(query)
        assertEquals(0x1234, ((response[0].toInt() and 0xFF) shl 8) or (response[1].toInt() and 0xFF))
        // QR=1
        assertTrue((response[2].toInt() and 0x80) != 0)
        // ANCOUNT = 1
        assertEquals(1, (response[6].toInt() shl 8) or (response[7].toInt() and 0xFF))
        // 最后 4 字节是 0.0.0.0
        val rdata = response.copyOfRange(response.size - 4, response.size)
        assertTrue(rdata.all { it == 0.toByte() })
    }

    @Test
    fun blockedAaaaHasNoAnswer() {
        val query = DnsWire.parseQuery(dnsQuery("dm.wo.com.cn", DnsWire.TYPE_AAAA))!!
        val response = DnsWire.buildBlockedResponse(query)
        // ANCOUNT = 0
        assertEquals(0, (response[6].toInt() shl 8) or (response[7].toInt() and 0xFF))
        // RCODE = 0
        assertEquals(0, response[3].toInt() and 0x0F)
    }

    @Test
    fun ednsOptIsEchoed() {
        val query = DnsWire.parseQuery(dnsQuery("api.installer.xiaomi.com", DnsWire.TYPE_A, edns = true))!!
        assertNotNull(query.optPayloadSize)
        assertEquals(4096, query.optPayloadSize)
        val response = DnsWire.buildBlockedResponse(query)
        // ARCOUNT = 1
        assertEquals(1, (response[10].toInt() shl 8) or (response[11].toInt() and 0xFF))
        // 最后 11 字节是重建的 OPT
        val opt = response.copyOfRange(response.size - 11, response.size)
        assertEquals(0, opt[0].toInt())
        assertEquals(41, (opt[1].toInt() shl 8) or (opt[2].toInt() and 0xFF))
        assertEquals(4096, (opt[3].toInt() shl 8) or (opt[4].toInt() and 0xFF))
    }

    @Test
    fun rejectsMalformedPackets() {
        assertNull(DnsWire.parseQuery(ByteArray(5)))
        assertNull(DnsWire.parseQuery(dnsQuery("a.com", DnsWire.TYPE_A).copyOfRange(0, 15)))
    }

    @Test
    fun buildQueryRoundTrips() {
        val built = DnsWire.buildQuery("example.com", DnsWire.TYPE_A, id = 0x0ABC)
        val parsed = DnsWire.parseQuery(built)
        assertNotNull(parsed)
        assertEquals("example.com", parsed!!.name)
        assertEquals(DnsWire.TYPE_A, parsed.type)
        assertEquals(0x0ABC, parsed.id)
        assertTrue(parsed.recursionDesired)
    }
}
