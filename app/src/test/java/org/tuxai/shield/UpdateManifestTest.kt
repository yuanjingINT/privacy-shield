package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.data.UpdateHashing
import org.tuxai.shield.data.UpdateManifest

class UpdateManifestTest {
    private val sha = "1f315ff0d7effe9d1de009c1d5b81b923861f1ea013399616dc98f68ed04280d"
    private val valid = """
        {
          "schema": 1,
          "versionName": "0.1.6",
          "versionCode": 7,
          "apk_url": "https://git.tuxai.org/personal/privacy-shield/-/raw/v0.1.6-preview/dist/app-release.apk",
          "apk_sha256": "$sha",
          "apk_size": 2656140,
          "torrent_url": "https://git.tuxai.org/personal/privacy-shield/-/raw/v0.1.6-preview/dist/x.torrent",
          "infohash": "BECFB56A19D55DA82CC328203FC1AF0D74B45F39",
          "notes_url": "https://git.tuxai.org/personal/privacy-shield/-/blob/v0.1.6-preview/docs/release-notes-v0.1.6-preview.md",
          "published_at": "2026-12-04T02:00:00+08:00",
          "min_compatible_versionCode": 5,
          "summary": "修上报限速提示"
        }
    """.trimIndent()

    @Test
    fun parsesAllFields() {
        val m = UpdateManifest.parse(valid)!!
        assertEquals("0.1.6", m.versionName)
        assertEquals(7L, m.versionCode)
        assertEquals(sha, m.apkSha256)
        assertEquals(2656140L, m.apkSize)
        assertEquals("BECFB56A19D55DA82CC328203FC1AF0D74B45F39", m.infohash)
        assertEquals(5L, m.minCompatibleVersionCode)
        assertEquals("修上报限速提示", m.summary)
    }

    @Test
    fun rejectsInvalidManifests() {
        assertNull(UpdateManifest.parse("{}"))
        assertNull(UpdateManifest.parse(valid.replace("\"versionCode\": 7", "\"versionCode\": 0")))
        assertNull(UpdateManifest.parse(valid.replace("https://git.tuxai.org", "http://git.tuxai.org")))
        assertNull(UpdateManifest.parse(valid.replace(sha, "deadbeef")))
        assertNull(UpdateManifest.parse(valid.replace("\"apk_size\": 2656140", "\"apk_size\": 0")))
        assertNull(UpdateManifest.parse("not json"))
    }

    @Test
    fun onlyNewerVersionCodeIsAnUpdate() {
        val m = UpdateManifest.parse(valid)!!
        assertTrue(m.isNewerThan(6))
        assertFalse(m.isNewerThan(7))
        assertFalse(m.isNewerThan(8))
        assertTrue(m.isBelowCompatibility(4))
        assertFalse(m.isBelowCompatibility(5))
    }

    @Test
    fun magnetHasInfohashNameAndWebseed() {
        val magnet = UpdateManifest.parse(valid)!!.magnet()!!
        assertTrue(magnet.startsWith("magnet:?xt=urn:btih:becfb56a19d55da82cc328203fc1af0d74b45f39"))
        assertTrue(magnet.contains("dn=privacy-shield-v0.1.6-preview.apk"))
        assertTrue(magnet.contains("ws=https%3A%2F%2Fgit.tuxai.org"))
    }

    @Test
    fun magnetIsNullWithoutInfohash() {
        val m = UpdateManifest.parse(valid.replace("\"infohash\": \"BECFB56A19D55DA82CC328203FC1AF0D74B45F39\",", ""))!!
        assertNull(m.magnet())
    }

    @Test
    fun sha256HelperMatchesKnownDigest() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            UpdateHashing.sha256Hex(ByteArray(0)),
        )
    }
}
