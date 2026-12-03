package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.data.AppWhitelist
import org.tuxai.shield.data.InstalledApp

class AppWhitelistTest {
    @Test
    fun orderIsStableByNameThenPackage() {
        val ordered = AppWhitelist.order(
            listOf(
                InstalledApp("com.b", "微信"),
                InstalledApp("com.a", "支付宝"),
                InstalledApp("com.c", "支付宝"),
            ),
        )
        // 拼音序：微信(wēixìn) 在 支付宝(zhīfùbǎo) 之前；同名按包名
        assertEquals(listOf("com.b", "com.a", "com.c"), ordered.map { it.packageName })
    }

    @Test
    fun sanitizeDropsBlankAndDuplicates() {
        val sanitized = AppWhitelist.sanitize(listOf(" com.a ", "", "com.a", "com.b"))
        assertEquals(setOf("com.a", "com.b"), sanitized)
    }

    @Test
    fun sanitizeCapsListSize() {
        val many = (1..AppWhitelist.MAX_EXCLUDED + 5).map { "com.example.$it" }
        assertEquals(AppWhitelist.MAX_EXCLUDED, AppWhitelist.sanitize(many).size)
    }

    @Test
    fun toggleAddsAndRemoves() {
        val added = AppWhitelist.toggle(emptySet(), "com.a", true)
        assertEquals(setOf("com.a"), added)
        assertTrue(added.contains("com.a"))
        val removed = AppWhitelist.toggle(added, "com.a", false)
        assertTrue(removed.isEmpty())
        assertFalse(removed.contains("com.a"))
    }

    @Test
    fun toggleIsIdempotent() {
        val once = AppWhitelist.toggle(setOf("com.a"), "com.a", true)
        val twice = AppWhitelist.toggle(once, "com.a", true)
        assertEquals(setOf("com.a"), twice)
    }
}
