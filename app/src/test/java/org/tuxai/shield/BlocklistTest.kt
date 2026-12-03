package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.data.Blocklist
import org.tuxai.shield.data.BlocklistEntry

class BlocklistTest {
    private val json = """
        {
          "version": 3,
          "updated_at": "2026-12-03T00:00:00Z",
          "entries": [
            {"domain": "dm.wo.com.cn", "category": "carrier-dm", "package": "com.mobiletools.systemhelper", "source": "acxun/hyperos-dm-report"},
            {"domain": "event-log.cnbj1.mi-fds.com", "category": "telemetry"},
            {"domain": ".mi-fds.com", "category": "telemetry-suffix"},
            {"domain": "bad..domain", "category": "invalid"},
            {"domain": "UPPER.CASE.COM", "category": "carrier-dm"}
          ],
          "allow": ["api.installer.xiaomi.com"]
        }
    """.trimIndent()

    @Test
    fun parsesAndMatchesExactDomains() {
        val list = Blocklist.parse(json, 0L)
        assertNotNull(list)
        assertEquals(4, list!!.size) // 非法条目被丢弃
        assertEquals(3, list.version)
        assertTrue(list.updatedAtMillis > 0)
        assertTrue(list.isBlocked("dm.wo.com.cn"))
        assertTrue(list.isBlocked("DM.WO.COM.CN"))
        assertTrue(list.isBlocked("dm.wo.com.cn."))
    }

    @Test
    fun suffixEntriesCoverSubdomains() {
        val list = Blocklist.parse(json, 0L)!!
        assertTrue(list.isBlocked("event-log.cnbj1.mi-fds.com"))
        assertTrue(list.isBlocked("events.other.mi-fds.com"))
        assertFalse(list.isBlocked("mi-fds.com.attacker.example"))
    }

    @Test
    fun allowlistAlwaysWins() {
        val list = Blocklist.parse(json, 0L)!!
        assertFalse(list.isBlocked("api.installer.xiaomi.com"))
        // 即使名单里出现该域名也不会拦
        val forced = Blocklist.parse(
            """{"entries":[{"domain":"api.installer.xiaomi.com"}],"allow":["api.installer.xiaomi.com"]}""",
            0L,
        )!!
        assertFalse(forced.isBlocked("api.installer.xiaomi.com"))
    }

    @Test
    fun rejectsBrokenOrEmptyJson() {
        assertEquals(null, Blocklist.parse("{not json", 0L))
        assertEquals(null, Blocklist.parse("""{"entries":[]}""", 0L))
        assertEquals(null, Blocklist.parse("""{"entries":[{"domain":"bad..domain"}]}""", 0L))
    }

    @Test
    fun normalizesDomain() {
        assertEquals("a.b.c", Blocklist.normalize("  A.B.C. "))
        assertTrue(Blocklist.isValidDomain("a.b.c"))
        assertFalse(Blocklist.isValidDomain("-bad.com"))
        assertFalse(Blocklist.isValidDomain("bad..com"))
        assertFalse(Blocklist.isValidDomain(""))
    }

    @Test
    fun parsesKr22ApiFormat() {
        val list = Blocklist.parse(
            """
            {
              "version": 7,
              "updated_at": "2026-12-03T13:57:00Z",
              "entries": [
                {"domain": "dm.wo.com.cn", "match": "exact", "action": "block", "category": "carrier-dm", "source": "report"},
                {"domain": "a.fxltsbl.com", "match": "suffix", "action": "block"},
                {"domain": "api.installer.xiaomi.com", "match": "exact", "action": "allow"}
              ]
            }
            """.trimIndent(),
            0L,
        )
        assertNotNull(list)
        assertEquals(2, list!!.size)
        assertEquals(7, list.version)
        assertTrue(list.isBlocked("dm.wo.com.cn"))
        assertTrue(list.isBlocked("a.fxltsbl.com"))
        assertTrue(list.isBlocked("m.a.fxltsbl.com"))
        assertFalse(list.isBlocked("api.installer.xiaomi.com"))
    }

    @Test
    fun parsesRootArrayFormat() {
        val list = Blocklist.parse("""["dm.wo.com.cn", "a.fxltsbl.com"]""", 0L)
        assertNotNull(list)
        assertEquals(2, list!!.size)
        assertTrue(list.isBlocked("a.fxltsbl.com"))
    }

    @Test
    fun parsesShippedKr22Sample() {
        val json = javaClass.classLoader!!.getResource("kr22-list-example.json")!!.readText()
        val list = Blocklist.parse(json, 0L)
        assertNotNull(list)
        assertEquals(6, list!!.size)
        assertTrue(list.isBlocked("dm.wo.com.cn"))
        assertTrue(list.isBlocked("a.fxltsbl.com"))
        assertTrue(list.isBlocked("zzhc.vnet.cn"))
        assertTrue(list.isBlocked("typdm.tydevice.com"))
        assertTrue(list.isBlocked("event-log.cnbj1.mi-fds.com"))
        assertTrue(list.isBlocked("detection-aigc.engine.miui.com"))
        assertFalse(list.isBlocked("api.installer.xiaomi.com"))
    }

    @Test
    fun parsesLiveKr22Response() {
        // 2026-12-03 从 kr22 实际拉到的 /shield/list.json 快照：
        // 数组键是 domains、字段用 component、时间是 updated、version 是字符串、match 全是 suffix
        val json = javaClass.classLoader!!.getResource("kr22-live-list.json")!!.readText()
        val list = Blocklist.parse(json, 0L)
        assertNotNull(list)
        // v7 共 75 条：59 条 block + 16 条 allow，allow 不进 block 列表
        assertEquals(59, list!!.size)
        assertEquals(16, list.allowEntries.size)
        assertTrue(list.updatedAtMillis > 0)
        assertTrue(list.isBlocked("dm.wo.com.cn"))
        assertTrue(list.isBlocked("x.dm.wo.com.cn"))
        assertTrue(list.isBlocked("tracking.miui.com"))
        assertTrue(list.isBlocked("events.tracking.miui.com"))
        assertTrue(list.isBlocked("a.market.xiaomi.com"))
        assertFalse("market.xiaomi.com 本身不在任何 block 族里", list.isBlocked("market.xiaomi.com"))
        assertTrue(list.isBlocked("event-log.cnbj1.mi-fds.com"))
        // allow 优先：安装器、OTA、账号、推送、主题、钱包、云服务
        assertFalse(list.isBlocked("api.installer.xiaomi.com"))
        assertFalse(list.isBlocked("update.miui.com"))
        assertFalse(list.isBlocked("account.xiaomi.com"))
        assertFalse(list.isBlocked("xmpush.xiaomi.com"))
        assertFalse(list.isBlocked("zhuti.xiaomi.com"))
        assertFalse(list.isBlocked("pay.xiaomi.com"))
        assertFalse(list.isBlocked("i.mi.com"))
        // v5 起每条 block 都带 harm（大白话危害），impact（代价）只给会伤及功能的族
        assertEquals(59, list.entries.count { !it.harm.isNullOrBlank() })
        assertTrue(list.entries.count { !it.impact.isNullOrBlank() } >= 20)
        assertTrue(
            list.entries.first { it.domain.contains("sec.miui.com") }.impact!!.contains("云查杀"),
        )
    }

    @Test
    fun baiduMapIsBlockedLikeAnyOtherEntry() {
        val list = Blocklist(
            entries = listOf(
                BlocklistEntry("loc.map.baidu.com", "baidu-telemetry", null, null, null, vendor = "baidu", harm = "后台上报定位"),
                BlocklistEntry("map.baidu.com", "baidu-map-full", null, null, null, vendor = "baidu", harm = "地图持续上报位置"),
            ),
            allowRaw = emptySet(),
            version = 1,
            updatedAtMillis = 0L,
        )
        assertTrue(list.isBlocked("loc.map.baidu.com"))
        assertTrue("用户要求直接墙地图", list.isBlocked("map.baidu.com"))
        assertTrue(list.isBlocked("map.baidu.com",))
        assertEquals(2, list.size)
    }

    @Test
    fun parsesVendorAndHarm() {
        val list = Blocklist.parse(
            """{"version":"2026.12.04-2","entries":[
                {"domain":"map.baidu.com","match":"suffix","action":"block","vendor":"baidu",
                 "harm":"地图持续上报位置与轨迹","category":"baidu-map-full"}
            ]}""".trimIndent(),
            0L,
        )
        assertNotNull(list)
        val map = list!!.entries.first()
        assertEquals("baidu", map.vendor)
        assertEquals("地图持续上报位置与轨迹", map.harm)
    }

    @Test
    fun parsesAllowEntriesWithReasonsFromLiveList() {
        val json = javaClass.classLoader!!.getResource("kr22-live-list.json")!!.readText()
        val list = Blocklist.parse(json, 0L)!!
        assertTrue("线上名单应带显式放行条目", list.allowEntries.isNotEmpty())
        // 放行条目 domain 带前导点表示后缀匹配（match: suffix）
        val update = list.allowEntries.firstOrNull { it.domain.removePrefix(".") == "update.miui.com" }
        assertNotNull("放行条目要保留理由", update)
        assertFalse(update!!.note.isNullOrBlank())
        assertEquals("系统更新（国内）", update.label)
        assertEquals("xiaomi", update.vendor)
        assertFalse(list.isBlocked("update.miui.com"))
        assertTrue(list.isBlocked("sub.update.miui.com").not())
    }

    @Test
    fun countsComeFromCurrentListNotConstants() {
        val json = """
            {
              "version": "2026.12.04-9",
              "domains": [
                {"domain": "a.example.com", "match": "suffix", "action": "block", "category": "ads"},
                {"domain": "b.example.com", "match": "suffix", "action": "block", "category": "ads"},
                {"domain": "keep.example.com", "match": "suffix", "action": "allow", "category": "OTA", "note": "拦了会坏"}
              ]
            }
        """.trimIndent()
        val list = Blocklist.parse(json, 0L)!!
        assertEquals(2, list.entries.size)
        assertEquals(1, list.allowEntries.size)
        assertEquals(3, list.entries.size + list.allowEntries.size)
        assertEquals("2026.12.04-9", list.versionLabel)
        assertTrue(list.isBlocked("a.example.com"))
        assertFalse(list.isBlocked("keep.example.com"))
    }
}
