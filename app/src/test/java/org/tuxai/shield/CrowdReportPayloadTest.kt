package org.tuxai.shield

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.diagnostics.ReportPayload

class CrowdReportPayloadTest {
    @Test
    fun onlyDomainsAndIdentityAreSent() {
        val json = JSONObject(
            ReportPayload.buildCrowd("install-1", "0.1.12", "14", "low", "2026.12.04-12",
                listOf("ads.example.com", "track.example.net")),
        )
        assertEquals(
            setOf("schema", "install_id", "app_version", "android_version", "protection_level", "blocklist_version", "custom_domains"),
            json.keys().asSequence().toSet(),
        )
        assertEquals(1, json.getInt("schema"))
        assertEquals("install-1", json.getString("install_id"))
        val domains = json.getJSONArray("custom_domains")
        assertEquals(2, domains.length())
        // 不携带时间、次数等字段
        assertFalse(json.has("ts"))
        assertFalse(json.has("blocked_count"))
    }

    @Test
    fun dedupesAndDropsInvalidEntries() {
        val json = JSONObject(
            ReportPayload.buildCrowd(
                "id", "0.1.12", "14", "low", "v1",
                listOf("ads.example.com", "ADS.example.com", "*.track.example.net", "bad", "", "x.y.z.example.org"),
            ),
        )
        val domains = json.getJSONArray("custom_domains")
        assertEquals(3, domains.length())
        assertEquals("ads.example.com", domains.getString(0))
        assertEquals("track.example.net", domains.getString(1))
    }

    @Test
    fun capsAtOneHundredDomains() {
        val many = (1..250).map { "d$it.example.com" }
        val json = JSONObject(ReportPayload.buildCrowd("id", "0.1.12", "14", "low", "v1", many))
        assertEquals(ReportPayload.MAX_CROWD_DOMAINS, json.getJSONArray("custom_domains").length())
    }

    @Test
    fun emptyListIsStillValidPayload() {
        val json = JSONObject(ReportPayload.buildCrowd("", "0.1.12", "14", "low", "v1", emptyList()))
        assertEquals("unknown-install", json.getString("install_id"))
        assertTrue(json.getJSONArray("custom_domains").length() == 0)
    }

    /** 接收端对这几类会整包 400，所以客户端必须先把它们筛掉，不能让预览里出现。 */
    @Test
    fun dropsDomainsTheServerWouldReject() {
        listOf("x.c", "-x.com", "bad..com", "nodot", "x.c0m", "a.b_c.com").forEach { bad ->
            assertEquals(bad, null, ReportPayload.reportableDomain(bad))
        }
        assertEquals("ads.example.com", ReportPayload.reportableDomain("Ads.Example.COM."))
    }
}
