package org.tuxai.shield

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.data.Blocklist
import org.tuxai.shield.data.BlocklistEntry
import org.tuxai.shield.data.FunctionalImpacts

class FunctionalImpactsTest {
    private fun list(vararg domains: String) = Blocklist(
        entries = domains.map { BlocklistEntry(it, "telemetry", null, null, null) },
        allowRaw = emptySet(),
        version = 1,
        updatedAtMillis = 0L,
    )

    private fun flat(list: Blocklist): List<String> = FunctionalImpacts.collect(list).flatMap { it.items }

    @Test
    fun reportsKnownFunctionalImpactsOnlyForBlockedDomains() {
        val impacts = flat(list("sec.miui.com", "sys.miui.com"))
        assertTrue(impacts.any { it.contains("云查杀不可用") })
        assertTrue(impacts.any { it.contains("云控特性失效") })
        assertFalse(impacts.any { it.contains("信息流") })
    }

    @Test
    fun noImpactWhenDomainNotBlocked() {
        val impacts = flat(list("tracking.miui.com"))
        assertTrue(impacts.isEmpty())
    }

    @Test
    fun serverProvidedImpactWinsAndIsIncluded() {
        val list = Blocklist(
            entries = listOf(
                BlocklistEntry(
                    domain = "stat.xiaomi.com",
                    category = "analytics",
                    packageName = null,
                    source = null,
                    verified = null,
                    impact = "自定义影响说明",
                ),
            ),
            allowRaw = emptySet(),
            version = 1,
            updatedAtMillis = 0L,
        )
        val impacts = flat(list)
        assertTrue(impacts.contains("自定义影响说明"))
    }

    @Test
    fun serverImpactSuppressesFallbackForSameDomain() {
        val list = Blocklist(
            entries = listOf(
                BlocklistEntry(
                    domain = ".sec.miui.com",
                    category = "security-report",
                    packageName = null,
                    source = null,
                    verified = null,
                    impact = "线上文案：云查杀与安全中心上报停用",
                ),
            ),
            allowRaw = emptySet(),
            version = 1,
            updatedAtMillis = 0L,
        )
        val impacts = flat(list)
        assertTrue(impacts.contains("线上文案：云查杀与安全中心上报停用"))
        assertEquals(1, impacts.size)
    }

    @Test
    fun imeCloudImpactsAreGroupedSeparately() {
        val list = Blocklist(
            entries = listOf(
                BlocklistEntry(
                    domain = "ime-client.qq.com",
                    category = "ime-cloud",
                    packageName = null,
                    source = null,
                    verified = null,
                    impact = "云输入、词库同步、语音输入不可用（本地打字不受影响）",
                    vendor = "sogou",
                ),
                BlocklistEntry(
                    domain = "stat.xiaomi.com",
                    category = "analytics",
                    packageName = null,
                    source = null,
                    verified = null,
                    impact = "统计上报停用",
                ),
            ),
            allowRaw = emptySet(),
            version = 1,
            updatedAtMillis = 0L,
        )
        val groups = FunctionalImpacts.collect(list)
        assertEquals(2, groups.size)
        assertEquals(null, groups[0].title)
        assertEquals("输入法云功能", groups[1].title)
        assertEquals(1, groups[1].items.size)
        assertTrue(groups[1].items[0].contains("本地打字不受影响"))
    }

    @Test
    fun degradationImpactsGetTheirOwnGroup() {
        val list = Blocklist(
            entries = listOf(
                BlocklistEntry(
                    domain = "cm.bilibili.com",
                    category = "ads",
                    packageName = null,
                    source = null,
                    verified = null,
                    impact = "B 站广告投放与观看行为上报中断；视频播放与弹幕不受影响，但推荐与观看记录可能变差",
                    vendor = "bilibili",
                ),
                BlocklistEntry(
                    domain = "detection-aigc.engine.miui.com",
                    category = "security-report",
                    packageName = null,
                    source = null,
                    verified = null,
                    impact = "AI 通话反诈检测失效",
                ),
            ),
            allowRaw = emptySet(),
            version = 1,
            updatedAtMillis = 0L,
        )
        val groups = FunctionalImpacts.collect(list)
        assertEquals(2, groups.size)
        assertEquals(null, groups[0].title)
        assertEquals("体验会变差（不影响使用）", groups[1].title)
        assertTrue(groups[1].items.single().contains("变差"))
        assertTrue(FunctionalImpacts.isDegradation("推荐与观看记录可能变差"))
    }
}
