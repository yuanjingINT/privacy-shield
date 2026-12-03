package org.tuxai.shield

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.diagnostics.DiagnosticsSnapshot
import org.tuxai.shield.diagnostics.ReportPayload

class ReportPayloadTest {
    private fun snapshot(events: String, model: String? = null) = DiagnosticsSnapshot(
        installId = "11111111-2222-3333-4444-555555555555",
        appVersion = "0.1.2",
        appBuild = "test",
        androidRelease = "16",
        model = model,
        tier = "mid",
        blocklistVersion = "2026.12.03-3",
        dohOk = true,
        dohLatencyMs = 412,
        events = events,
    )

    @Test
    fun payloadContainsOnlyWhitelistedFields() {
        val json = JSONObject(ReportPayload.build(snapshot("boot ok\n")))
        val allowed = setOf(
            "schema", "install_id", "app_version", "app_build",
            "android", "model", "tier", "blocklist_version", "doh",
            "events", "events_truncated",
        )
        assertTrue(json.keys().asSequence().all { it in allowed })
        assertTrue(json.getString("events").contains("boot ok"))
        assertFalse(json.has("ip"))
        assertFalse(json.has("domain"))
    }

    @Test
    fun modelOmittedWhenDisabled() {
        val json = JSONObject(ReportPayload.build(snapshot("x", model = null)))
        assertFalse(json.has("model"))
    }

    @Test
    fun eventsTruncatedToEightKilobytes() {
        val huge = "x".repeat(20_000)
        val events = ReportPayload.build(snapshot(huge))
        val json = JSONObject(events)
        assertTrue(json.getBoolean("events_truncated"))
        assertTrue(json.getString("events").toByteArray().size <= ReportPayload.MAX_EVENTS_BYTES + 64)
        assertTrue(events.toByteArray().size <= ReportPayload.MAX_BODY_BYTES)
    }
}
