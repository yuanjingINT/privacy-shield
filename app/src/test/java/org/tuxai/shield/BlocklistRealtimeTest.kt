package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Test
import org.tuxai.shield.data.BlocklistRealtime

class BlocklistRealtimeTest {
    @Test
    fun eventsUrlDerivedFromListUrl() {
        assertEquals(
            "https://dns.tuxai.org/shield/events",
            BlocklistRealtime.eventsUrlFor("https://dns.tuxai.org/shield/list.json"),
        )
        assertEquals(
            "https://dns.tuxai.org/shield/events",
            BlocklistRealtime.eventsUrlFor("https://dns.tuxai.org/shield/list.json/"),
        )
        assertEquals(
            "https://example.org/events",
            BlocklistRealtime.eventsUrlFor("https://example.org/list.json"),
        )
    }

    @Test
    fun nonHttpsOrBrokenUrlIsRejected() {
        assertEquals("", BlocklistRealtime.eventsUrlFor("http://dns.tuxai.org/shield/list.json"))
        assertEquals("", BlocklistRealtime.eventsUrlFor("https://"))
        assertEquals("", BlocklistRealtime.eventsUrlFor(""))
    }
}
