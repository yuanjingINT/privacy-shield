package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.data.CustomBlocklist

class CustomBlocklistTest {
    private val allowed: (String) -> Boolean = { it == "weixin.qq.com" || it.endsWith(".qq.com") }

    @Test
    fun normalizeAcceptsWildcardAndCase() {
        assertEquals("example.com", CustomBlocklist.normalizeEntry("*.Example.COM."))
        assertEquals("example.com", CustomBlocklist.normalizeEntry(" example.com "))
        assertNull(CustomBlocklist.normalizeEntry("http://example.com"))
        assertNull(CustomBlocklist.normalizeEntry("a..b"))
        assertNull(CustomBlocklist.normalizeEntry(""))
    }

    @Test
    fun addReportsOutcomes() {
        var set = emptySet<String>()
        var (next, outcome) = CustomBlocklist.add(set, "ads.example.com", allowed)
        assertEquals(CustomBlocklist.AddOutcome.ADDED, outcome)
        assertEquals(setOf("ads.example.com"), next)
        set = next

        val dup = CustomBlocklist.add(set, "ADS.example.com", allowed)
        assertEquals(CustomBlocklist.AddOutcome.DUPLICATE, dup.second)
        assertEquals(set, dup.first)

        val invalid = CustomBlocklist.add(set, "not a domain!", allowed)
        assertEquals(CustomBlocklist.AddOutcome.INVALID, invalid.second)

        // 内置放行优先：加不进去
        val allow = CustomBlocklist.add(set, "weixin.qq.com", allowed)
        assertEquals(CustomBlocklist.AddOutcome.ALLOWLISTED, allow.second)
        assertEquals(set, allow.first)
    }

    /** 名单里没有微信（我们不拦它），但用户手滑加 weixin.qq.com 也必须加不进去。 */
    @Test
    fun wechatIsAlwaysAllowedEvenWithoutOfficialEntry() {
        val noAllow: (String) -> Boolean = { false }
        listOf("weixin.qq.com", "pay.weixin.qq.com", "dns.weixin.qq.com.cn").forEach { domain ->
            val (_, outcome) = CustomBlocklist.add(emptySet(), domain, noAllow)
            assertEquals(domain, CustomBlocklist.AddOutcome.ALLOWLISTED, outcome)
        }
    }

    @Test
    fun capAtFiveHundred() {
        val full = (1..CustomBlocklist.MAX_ENTRIES).map { "d$it.example.com" }.toSet()
        val (next, outcome) = CustomBlocklist.add(full, "one-more.example.com", allowed)
        assertEquals(CustomBlocklist.AddOutcome.FULL, outcome)
        assertEquals(CustomBlocklist.MAX_ENTRIES, next.size)
    }

    @Test
    fun importSkipsAndCountsEveryReason() {
        val current = setOf("keep.example.com")
        val text = """
            new1.example.com
            new2.example.com, new1.example.com
            bad entry !! 
            weixin.qq.com
            keep.example.com
        """.trimIndent()
        val result = CustomBlocklist.import(current, text, allowed)
        assertEquals(2, result.added)
        assertEquals(2, result.duplicates) // new1 重复一次 + keep 已在列表
        assertEquals(3, result.invalid) // "bad"、"entry"、"!!" 三段
        assertEquals(1, result.allowlisted)
        assertEquals(0, result.overflow)
        assertEquals(
            setOf("keep.example.com", "new1.example.com", "new2.example.com"),
            result.domains,
        )
    }

    @Test
    fun importStopsAtCap() {
        val full = (1..CustomBlocklist.MAX_ENTRIES).map { "d$it.example.com" }.toSet()
        val result = CustomBlocklist.import(full, "a.example.com\nb.example.com", allowed)
        assertEquals(0, result.added)
        assertEquals(2, result.overflow)
        assertEquals(CustomBlocklist.MAX_ENTRIES, result.domains.size)
    }

    @Test
    fun matchesExactAndSubdomainsOnly() {
        val custom = setOf("example.com")
        assertTrue(CustomBlocklist.matches("example.com", custom))
        assertTrue(CustomBlocklist.matches("a.b.example.com", custom))
        assertFalse(CustomBlocklist.matches("notexample.com", custom))
        assertFalse(CustomBlocklist.matches("example.com.evil.net", custom))
        assertFalse(CustomBlocklist.matches("example.com", emptySet()))
    }
}
