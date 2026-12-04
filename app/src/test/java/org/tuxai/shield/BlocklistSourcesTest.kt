package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.data.BlocklistSources
import org.tuxai.shield.data.Defaults
import org.tuxai.shield.data.ShieldSettings

class BlocklistSourcesTest {
    private val primary = "https://dns.tuxai.org/shield/list.json"

    @Test
    fun lastGoodComesFirstThenPrimary() {
        val settings = ShieldSettings(
            blocklistUrl = primary,
            blocklistLastGoodSource = "https://74-50-65-177.sslip.io/shield/list.json",
        )
        val list = BlocklistSources.candidates(settings, primary)
        assertEquals("https://74-50-65-177.sslip.io/shield/list.json", list[0])
        assertEquals(primary, list[1])
    }

    @Test
    fun manifestMirrorsComeBeforeBuiltInMirrors() {
        val sha = "a".repeat(64)
        val manifest = """{"versionName":"0.1.15","versionCode":16,"apk_url":"https://x/a.apk",
            "apk_sha256":"$sha","apk_size":3017627,"min_compatible_versionCode":1,
            "mirrors":["https://mirror.example.org/shield/"]}"""
        val settings = ShieldSettings(blocklistUrl = primary, updateCachedManifest = manifest)
        val list = BlocklistSources.candidates(settings, primary)
        val mirrorIndex = list.indexOf("https://mirror.example.org/shield/list.json")
        assertTrue(mirrorIndex > 0)
        val builtIn = Defaults.UPDATE_MIRROR_BASES.first().trimEnd('/') + "/list.json"
        assertTrue(list.indexOf(builtIn) > mirrorIndex)
    }

    @Test
    fun deduplicatesWhenLastGoodIsPrimary() {
        val settings = ShieldSettings(blocklistUrl = primary, blocklistLastGoodSource = primary)
        assertEquals(1, BlocklistSources.candidates(settings, primary).count { it == primary })
    }

    @Test
    fun builtInMirrorAlwaysTriedLast() {
        val list = BlocklistSources.candidates(ShieldSettings(blocklistUrl = primary), primary)
        assertTrue(list.last().endsWith("/list.json"))
        assertTrue(list.size >= 2)
    }

    @Test
    fun insecureLastGoodIsIgnored() {
        val settings = ShieldSettings(blocklistUrl = primary, blocklistLastGoodSource = "http://evil.example/list.json")
        assertEquals(primary, BlocklistSources.candidates(settings, primary).first())
    }
}
