package org.tuxai.shield

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.diagnostics.DiagnosticsBuffer

class DiagnosticsBufferTest {
    private fun tempFile() = Files.createTempFile("diag", ".log").toFile()

    @Test
    fun disabledBufferWritesNothing() {
        val file = tempFile()
        val buffer = DiagnosticsBuffer(file)
        buffer.append("vpn", "established")
        assertEquals(0L, buffer.sizeBytes())
        file.delete()
    }

    @Test
    fun enabledBufferTrimsToLimit() {
        val file = tempFile()
        val buffer = DiagnosticsBuffer(file, maxBytes = 4 * 1024)
        buffer.enabled = true
        repeat(500) { index ->
            buffer.append("dns", "event-$index " + "x".repeat(40))
        }
        assertTrue("缓冲不得超过上限", buffer.sizeBytes() <= 4 * 1024 + 256)
        assertTrue(buffer.read().contains("event-499"))
        file.delete()
    }

    @Test
    fun clearRemovesFile() {
        val file = tempFile()
        val buffer = DiagnosticsBuffer(file)
        buffer.enabled = true
        buffer.append("vpn", "x")
        buffer.clear()
        assertEquals("", buffer.read())
    }
}
