package org.tuxai.shield

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.data.BlockEvent
import org.tuxai.shield.data.BlockLog
import org.tuxai.shield.data.BlockSource

class BlockLogTest {
    @After
    fun cleanup() {
        BlockLog.clear()
        BlockLog.setEnabled(true)
    }

    private fun event(domain: String) =
        BlockEvent(timeMillis = 0L, domain = domain, source = BlockSource.BUILTIN, category = "ad")

    @Test
    fun keepsNewestFirstAndCapsAt200() {
        repeat(205) { index -> BlockLog.record(event("d$index.example.com")) }
        val events = BlockLog.events.value
        assertEquals(BlockLog.CAPACITY, events.size)
        assertEquals("d204.example.com", events.first().domain)
        assertEquals("d5.example.com", events.last().domain)
    }

    @Test
    fun clearEmpties() {
        BlockLog.record(event("a.example.com"))
        assertEquals(1, BlockLog.events.value.size)
        BlockLog.clear()
        assertTrue(BlockLog.events.value.isEmpty())
    }

    @Test
    fun disabledLogRecordsNothingAndClearsExisting() {
        BlockLog.record(event("a.example.com"))
        BlockLog.setEnabled(false)
        assertFalse(BlockLog.isEnabled())
        assertTrue(BlockLog.events.value.isEmpty())
        BlockLog.record(event("b.example.com"))
        assertTrue(BlockLog.events.value.isEmpty())
    }
}
