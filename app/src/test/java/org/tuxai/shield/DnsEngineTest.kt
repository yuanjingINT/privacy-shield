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
            onBlocked = { _ -> blocked += 1 },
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
            onBlocked = { _ -> },
        )
        val response = engine.resolve(query("dm.wo.com.cn", DnsWire.TYPE_AAAA))!!
        assertEquals(0, ((response[6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF))
        assertEquals(0, response[3].toInt() and 0x0F)
        // allowlist 里的域名不会被本机拦截（会走上游，不应在这里合成应答）
        assertEquals(false, blocklist().isBlocked("api.installer.xiaomi.com"))
    }

    @Test
    fun strictModeBlocksHttpDnsEndpointLocally() {
        var blocked = 0
        val engine = DnsEngine(
            tier = ProtectionTier.MID,
            // 非法端点：一旦走上游就会立刻失败，保证这个用例不碰网络
            dohEndpoint = "http://127.0.0.1:9/dns-query",
            blocklistProvider = { Blocklist.empty() },
            protect = { _ -> },
            onBlocked = { _ -> blocked += 1 },
            strictMode = { true },
        )
        val response = engine.resolve(query("httpdns.meituan.com", DnsWire.TYPE_A))!!
        assertEquals(1, blocked)
        // 合成应答：NOERROR + ANCOUNT=1，rdata 0.0.0.0
        assertEquals(0, response[3].toInt() and 0x0F)
        assertEquals(1, ((response[6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF))
        assertEquals(0, response.copyOfRange(response.size - 4, response.size).sumOf { it.toInt() })
    }

    /** 严格模式关闭时，同一个端点不会被本应用拦，会照常走上游。 */
    @Test
    fun strictModeOffDoesNotBlockHttpDnsEndpoint() {
        var blocked = 0
        val engine = DnsEngine(
            tier = ProtectionTier.MID,
            dohEndpoint = "http://127.0.0.1:9/dns-query",
            blocklistProvider = { Blocklist.empty() },
            protect = { _ -> },
            onBlocked = { _ -> blocked += 1 },
        )
        val response = engine.resolve(query("httpdns.meituan.com", DnsWire.TYPE_A))!!
        assertEquals(0, blocked)
        // 上游不可用 → SERVFAIL，而不是本地合成的 0.0.0.0 应答
        assertEquals(2, response[3].toInt() and 0x0F)
    }

    @Test
    fun customDomainIsBlockedLocally() {
        var blocked = 0
        val engine = DnsEngine(
            tier = ProtectionTier.MID,
            dohEndpoint = "http://127.0.0.1:9/dns-query",
            blocklistProvider = { Blocklist.empty() },
            protect = { _ -> },
            onBlocked = { _ -> blocked += 1 },
            customDomains = { setOf("ads.example.com") },
        )
        val response = engine.resolve(query("x.ads.example.com", DnsWire.TYPE_A))!!
        assertEquals(1, blocked)
        assertEquals(1, ((response[6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF))
    }

    /** 自定义条目碰到内置放行，必须放行（内置 allow 优先）。 */
    @Test
    fun officialAllowBeatsCustomEntry() {
        var blocked = 0
        val engine = DnsEngine(
            tier = ProtectionTier.MID,
            dohEndpoint = "http://127.0.0.1:9/dns-query",
            blocklistProvider = ::blocklist,
            protect = { _ -> },
            onBlocked = { _ -> blocked += 1 },
            customDomains = { setOf("api.installer.xiaomi.com") },
        )
        val response = engine.resolve(query("api.installer.xiaomi.com", DnsWire.TYPE_A))!!
        assertEquals(0, blocked)
        // 走上了游（不可用 → SERVFAIL），没有被本地拦成 0.0.0.0
        assertEquals(2, response[3].toInt() and 0x0F)
    }

    @Test
    fun blockedEventCarriesSourceAndCategory() {
        val events = mutableListOf<org.tuxai.shield.vpn.BlockedQuery>()
        val engine = DnsEngine(
            tier = ProtectionTier.MID,
            dohEndpoint = "http://127.0.0.1:9/dns-query",
            blocklistProvider = {
                Blocklist(
                    entries = listOf(BlocklistEntry("dm.wo.com.cn", "carrier-dm", null, null, null)),
                    allowRaw = emptySet(),
                    version = 1,
                    updatedAtMillis = 0L,
                )
            },
            protect = { _ -> },
            onBlocked = { events += it },
            customDomains = { setOf("ads.example.com") },
            strictMode = { true },
        )
        engine.resolve(query("dm.wo.com.cn", DnsWire.TYPE_A))
        engine.resolve(query("ads.example.com", DnsWire.TYPE_A))
        engine.resolve(query("httpdns.meituan.com", DnsWire.TYPE_A))
        assertEquals(3, events.size)
        assertEquals(org.tuxai.shield.data.BlockSource.BUILTIN, events[0].source)
        assertEquals("carrier-dm", events[0].category)
        assertEquals(org.tuxai.shield.data.BlockSource.CUSTOM, events[1].source)
        assertEquals(org.tuxai.shield.data.BlockSource.STRICT, events[2].source)
        assertEquals("httpdns.meituan.com", events[2].domain)
    }
}
