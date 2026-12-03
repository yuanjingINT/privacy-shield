package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.tuxai.shield.diagnostics.RateLimit

class RateLimitTest {
    private val now = java.time.ZonedDateTime.parse("2026-12-04T01:30:00Z").toInstant().toEpochMilli()

    @Test
    fun readsSecondsFromRetryAfterHeader() {
        assertEquals(120L, RateLimit.parseRetryAfter("120", null, now))
    }

    @Test
    fun readsHttpDateFromRetryAfterHeader() {
        // 2026-12-04 是周五；01:30:00Z + 90s = 01:31:30Z
        assertEquals(90L, RateLimit.parseRetryAfter("Fri, 04 Dec 2026 01:31:30 GMT", null, now))
    }

    @Test
    fun toleratesWrongWeekdayInHttpDate() {
        // 真实服务器偶尔把星期几写错，不能让整条限速信息退化成 null
        assertEquals(90L, RateLimit.parseRetryAfter("Thu, 04 Dec 2026 01:31:30 GMT", null, now))
    }

    @Test
    fun fallsBackToJsonField() {
        assertEquals(300L, RateLimit.parseRetryAfter(null, """{"ok":false,"retry_after":300}""", now))
        assertEquals(60L, RateLimit.parseRetryAfter(null, """{"retry_after_seconds":60}""", now))
    }

    @Test
    fun headerWinsOverBodyAndGarbageGivesNull() {
        assertEquals(30L, RateLimit.parseRetryAfter("30", """{"retry_after":300}""", now))
        assertNull(RateLimit.parseRetryAfter(null, "not json", now))
        assertNull(RateLimit.parseRetryAfter(null, null, now))
    }

    @Test
    fun messageRoundsUpToMinutesAndHasNoStatusCode() {
        assertEquals("提交次数过多，请 1 分钟后再试", RateLimit.message(1))
        assertEquals("提交次数过多，请 1 分钟后再试", RateLimit.message(60))
        assertEquals("提交次数过多，请 2 分钟后再试", RateLimit.message(61))
        assertEquals("提交次数过多，请 5 分钟后再试", RateLimit.message(300))
        assertEquals("提交次数过多，请稍后再试", RateLimit.message(null))
        listOf(1L, 61L, 300L, null).forEach { assert(!RateLimit.message(it).contains("429")) }
    }
}
