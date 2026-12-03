package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.tuxai.shield.data.UpdateManifest
import org.tuxai.shield.data.UpdateSources

class UpdateSourcesTest {
    private val primary = "https://dns.tuxai.org/shield/latest.json"
    private val mirror = "https://mirror.example/shield"

    @Test
    fun manifestOrderIsLastGoodThenPrimaryThenMirrors() {
        val urls = UpdateSources.manifestUrls(
            primary = primary,
            lastGood = "https://a.example/shield/latest.json",
            cachedMirrors = listOf(mirror),
            builtInMirrors = listOf("https://builtin.example/shield"),
        )
        assertEquals(
            listOf(
                UpdateSources.Source("https://a.example/shield/latest.json"),
                UpdateSources.Source(primary),
                UpdateSources.Source("https://mirror.example/shield/latest.json"),
                UpdateSources.Source("https://builtin.example/shield/latest.json"),
            ),
            urls,
        )
    }

    @Test
    fun duplicatesAndInsecureSourcesAreDropped() {
        val urls = UpdateSources.manifestUrls(
            primary = primary,
            lastGood = primary,
            cachedMirrors = listOf(mirror, mirror + "/", "http://insecure.example/shield"),
            builtInMirrors = listOf(mirror),
        )
        assertEquals(
            listOf(
                UpdateSources.Source(primary),
                UpdateSources.Source("https://mirror.example/shield/latest.json"),
            ),
            urls,
        )
    }

    @Test
    fun pinnedSourceIsAppendedLast() {
        val pinned = UpdateSources.Source(
            url = "https://74.50.65.177/shield/latest.json",
            pinnedIp = "74.50.65.177",
            tlsHost = "74-50-65-177.sslip.io",
        )
        val urls = UpdateSources.manifestUrls(primary, null, emptyList(), emptyList(), pinned)
        assertEquals(listOf(primary, pinned.url), urls.map { it.url })
        assertEquals(pinned, urls.last())
    }

    @Test
    fun apkUrlsFollowMirrorLayout() {
        val urls = UpdateSources.apkUrls(
            "https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.11.apk",
            listOf(mirror),
        )
        assertEquals(
            listOf(
                "https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.11.apk",
                "https://mirror.example/shield/apk/privacy-shield-v0.1.11.apk",
            ),
            urls.map { it.url },
        )
    }

    @Test
    fun apkPinnedCandidateKeepsIpAndTlsHost() {
        val pinned = UpdateSources.Source(
            url = "https://74.50.65.177/shield/latest.json",
            pinnedIp = "74.50.65.177",
            tlsHost = "74-50-65-177.sslip.io",
        )
        val urls = UpdateSources.apkUrls(
            "https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.12.apk",
            emptyList(),
            pinned,
        )
        assertEquals(2, urls.size)
        assertEquals("https://74.50.65.177/shield/apk/privacy-shield-v0.1.12.apk", urls[1].url)
        assertEquals("74.50.65.177", urls[1].pinnedIp)
        assertEquals("74-50-65-177.sslip.io", urls[1].tlsHost)
        assertNull(urls[0].pinnedIp)
    }

    @Test
    fun torrentUrlsFollowMirrorLayout() {
        val urls = UpdateSources.torrentUrls(
            "https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.11.torrent",
            listOf(mirror),
        )
        assertEquals(
            listOf(
                "https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.11.torrent",
                "https://mirror.example/shield/apk/privacy-shield-v0.1.11.torrent",
            ),
            urls,
        )
        assertEquals(emptyList<String>(), UpdateSources.torrentUrls(null, listOf(mirror)))
    }

    @Test
    fun mirrorEntriesRequireHttps() {
        assertNull(UpdateSources.normalizeBase("http://mirror.example/shield"))
        assertNull(UpdateSources.normalizeBase(""))
        assertEquals("https://mirror.example/shield", UpdateSources.normalizeBase("https://mirror.example/shield/"))
    }

    @Test
    fun manifestParsesMirrorsArrayAndIgnoresJunk() {
        val json = """
            {"versionName":"0.1.11","versionCode":12,
             "apk_url":"https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.11.apk",
             "apk_sha256":"ae456e20f812d73c41f2f3de30549fdbd0ad56021577b75b0842bac0376af0e7",
             "apk_size":2978027,
             "mirrors":["https://mirror.example/shield", "", "  "]}
        """.trimIndent()
        val manifest = UpdateManifest.parse(json)
        assertEquals(listOf("https://mirror.example/shield"), manifest?.mirrors)
    }

    @Test
    fun oldManifestWithoutMirrorsStillParses() {
        val json = """
            {"versionName":"0.1.10","versionCode":11,
             "apk_url":"https://dns.tuxai.org/shield/apk/privacy-shield-v0.1.10.apk",
             "apk_sha256":"c4602c88a91e8e90cc6765529a007e7ab7089f3ea5d0bf45029c17676133f7cb",
             "apk_size":2961203}
        """.trimIndent()
        val manifest = UpdateManifest.parse(json)
        assertEquals(emptyList<String>(), manifest?.mirrors)
    }
}
