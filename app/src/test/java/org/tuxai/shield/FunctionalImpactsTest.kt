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

    @Test
    fun reportsKnownFunctionalImpactsOnlyForBlockedDomains() {
        val impacts = FunctionalImpacts.collect(list("sec.miui.com", "sys.miui.com"))
        assertTrue(impacts.any { it.contains("云查杀不可用") })
        assertTrue(impacts.any { it.contains("云控特性失效") })
        assertFalse(impacts.any { it.contains("信息流") })
    }

    @Test
    fun noImpactWhenDomainNotBlocked() {
        val impacts = FunctionalImpacts.collect(list("tracking.miui.com"))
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
        val impacts = FunctionalImpacts.collect(list)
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
        val impacts = FunctionalImpacts.collect(list)
        assertTrue(impacts.contains("线上文案：云查杀与安全中心上报停用"))
        assertEquals(1, impacts.size)
    }
}
