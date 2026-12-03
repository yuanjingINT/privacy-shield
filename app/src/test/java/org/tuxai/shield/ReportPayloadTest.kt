package org.tuxai.shield

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.diagnostics.DiagnosticsSnapshot
import org.tuxai.shield.diagnostics.ReportPayload

class ReportPayloadTest {
    private fun snapshot(stack: String? = "boot ok\n", model: String? = null) = DiagnosticsSnapshot(
        installId = "11111111-2222-3333-4444-555555555555",
        appVersion = "0.1.3",
        androidVersion = "16",
        model = model,
        protectionLevel = "medium",
        blocklistVersion = "2026.12.04-1",
        dohOk = true,
        dohMs = 412,
        errorType = "dns",
        stack = stack,
        timestampSeconds = 1_764_000_000L,
    )

    @Test
    fun payloadMatchesReceiverWhitelistExactly() {
        val json = JSONObject(ReportPayload.build(snapshot()))
        val allowed = setOf(
            "schema", "ts", "app_version", "android_version", "model",
            "protection_level", "blocklist_version", "doh_ok", "doh_ms",
            "error_type", "stack", "install_id",
        )
        assertTrue("出现白名单外字段会被接收端 400", json.keys().asSequence().all { it in allowed })
        assertEquals(1, json.getInt("schema"))
        assertEquals("medium", json.getString("protection_level"))
        assertEquals("2026.12.04-1", json.getString("blocklist_version"))
        assertTrue(json.getBoolean("doh_ok"))
        assertEquals(412, json.getInt("doh_ms"))
        assertTrue(json.getString("install_id").matches(Regex("^[A-Za-z0-9_.-]{8,64}$")))
        assertFalse(json.has("ip"))
        assertFalse(json.has("domain"))
    }

    @Test
    fun modelOmittedWhenDisabled() {
        val json = JSONObject(ReportPayload.build(snapshot(model = null)))
        assertFalse(json.has("model"))
    }

    @Test
    fun stackTruncatedToEightKilobytes() {
        val huge = "x".repeat(20_000)
        val json = JSONObject(ReportPayload.build(snapshot(stack = huge)))
        assertTrue(json.getString("stack").toByteArray().size <= ReportPayload.MAX_STACK_BYTES + 64)
        assertTrue(ReportPayload.build(snapshot(stack = huge)).toByteArray().size <= ReportPayload.MAX_BODY_BYTES)
    }
}
