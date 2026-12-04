package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.data.Defaults
import org.tuxai.shield.data.DnsProviders
import org.tuxai.shield.data.ShieldSettings
import org.tuxai.shield.data.effectiveDohEndpoint

class DnsProviderTest {
    @Test
    fun defaultsToOurs() {
        val settings = ShieldSettings()
        assertEquals(DnsProviders.OURS_ID, settings.dnsProvider)
        assertEquals(Defaults.DOH_ENDPOINT, settings.effectiveDohEndpoint())
    }

    @Test
    fun publicProviderUsesItsOwnEndpoint() {
        val ali = DnsProviders.PUBLIC.first()
        val settings = ShieldSettings(dnsProvider = ali.id, dohEndpoint = "https://mine.example.com/dns-query")
        assertEquals(ali.endpoint, settings.effectiveDohEndpoint())
        assertTrue(settings.effectiveDohEndpoint().startsWith("https://"))
    }

    @Test
    fun customProviderUsesEditableField() {
        val settings = ShieldSettings(
            dnsProvider = DnsProviders.CUSTOM_ID,
            dohEndpoint = "https://mine.example.com/dns-query",
        )
        assertEquals("https://mine.example.com/dns-query", settings.effectiveDohEndpoint())
    }

    @Test
    fun blankCustomEndpointFallsBackToDefault() {
        val settings = ShieldSettings(dnsProvider = DnsProviders.CUSTOM_ID, dohEndpoint = "   ")
        assertEquals(Defaults.DOH_ENDPOINT, settings.effectiveDohEndpoint())
    }

    @Test
    fun unknownProviderIdFallsBackToOurs() {
        val settings = ShieldSettings(dnsProvider = "no-such-provider")
        assertEquals(Defaults.DOH_ENDPOINT, settings.effectiveDohEndpoint())
    }

    @Test
    fun publicProvidersDeclarePrivacyCostAndAreNotOurs() {
        for (provider in DnsProviders.PUBLIC) {
            assertFalse(provider.privacyNote.isBlank())
            assertTrue(provider.endpoint.startsWith("https://"))
            assertTrue(provider.id != DnsProviders.OURS_ID)
        }
    }

    @Test
    fun idsAreUnique() {
        val ids = DnsProviders.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }
}
