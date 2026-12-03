package org.tuxai.shield

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.tuxai.shield.data.Blocklist
import org.tuxai.shield.data.BlocklistEntry
import org.tuxai.shield.data.ProtectionTier
import org.tuxai.shield.vpn.DnsEngine
import org.tuxai.shield.vpn.DnsWire

class DnsEngineTest {
    private fun query(name: String, type: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0x12); out.write(0x34)
        out.write(0x01); out.write(0x00)
        out.write(0x00); out.write(0x01)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)
        name.split('.').forEach { label ->
            out.write(label.length and 0xFF)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0)
        out.write((type shr 8) and 0xFF); out.write(type and 0xFF)
        out.write(0x00); out.write(0x01)
        return out.toByteArray()
    }

    private fun blocklist() = Blocklist(
        entries = listOf(BlocklistEntry("dm.wo.com.cn", "carrier-dm", null, null, null)),
        allowRaw = setOf("api.installer.xiaomi.com"),
        version = 1,
        updatedAtMillis = 0L,
    )

    @Test
    fun blockedDomainIsAnsweredLocally() {
        var blocked = 0
        val engine = DnsEngine(
            tier = ProtectionTier.LOW,
            dohEndpoint = "https://dns.tuxai.org/dns-query",
            blocklistProvider = ::blocklist,
            protect = { _ -> },
            onBlocked = { blocked += 1 },
        )
        val response = engine.resolve(query("dm.wo.com.cn", DnsWire.TYPE_A))
        assertNotNull(response)
        assertEquals(1, blocked)
        // ANCOUNT = 1，rdata 为 0.0.0.0
        assertEquals(1, ((response!![6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF))
        val rdata = response.copyOfRange(response.size - 4, response.size)
        assertEquals(0, rdata.sumOf { it.toInt() })
    }

    @Test
    fun aaaaBlockedWithoutAnswerAndAllowlistUntouched() {
        val engine = DnsEngine(
            tier = ProtectionTier.MID,
            dohEndpoint = "https://dns.tuxai.org/dns-query",
            blocklistProvider = ::blocklist,
            protect = { _ -> },
            onBlocked = {},
        )
        val response = engine.resolve(query("dm.wo.com.cn", DnsWire.TYPE_AAAA))!!
        assertEquals(0, ((response[6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF))
        assertEquals(0, response[3].toInt() and 0x0F)
        // allowlist 里的域名不会被本机拦截（会走上游，不应在这里合成应答）
        assertEquals(false, blocklist().isBlocked("api.installer.xiaomi.com"))
    }
}
