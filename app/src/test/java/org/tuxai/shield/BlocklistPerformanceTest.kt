package org.tuxai.shield

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tuxai.shield.data.Blocklist
import org.tuxai.shield.data.BlocklistEntry

/**
 * 名单扩到数百条后的实际耗时基线。断言阈值故意放宽（CI 机器慢也不误报），
 * 数字打印出来用于文档；真正防的是从 O(labels) 退化回 O(条目数)。
 */
class BlocklistPerformanceTest {
    private fun hugeBlocklist(entryCount: Int): Blocklist {
        val entries = (0 until entryCount).map { index ->
            if (index % 2 == 0) {
                // 一半按厂商族组织：suffix
                BlocklistEntry(".telemetry$index.example.com", "telemetry", null, "test", null)
            } else {
                BlocklistEntry("host$index.telemetry$index.example.com", "telemetry", null, "test", null)
            }
        }
        return Blocklist(entries, allowRaw = setOf("api.installer.xiaomi.com"), version = 1, updatedAtMillis = 0L)
    }

    @Test
    fun suffixLookupStaysFastWithThousandsOfEntries() {
        val list = hugeBlocklist(2_000)
        val domains = (0 until 20_000).map { index ->
            "sub$index.telemetry${index % 2_000 * 2}.example.com"
        }
        // 预热 + 正确性
        assertTrue(list.isBlocked(domains.first()))

        val started = System.nanoTime()
        var hit = 0
        domains.forEach { if (list.isBlocked(it)) hit += 1 }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        println("[bench] 2000 entries x 20000 queries = ${elapsedMs}ms, hit=$hit")

        assertTrue("suffix 查询过慢：${elapsedMs}ms", elapsedMs < 2_000)
        assertTrue(hit > 0)
    }

    @Test
    fun parseThousandEntriesIsFast() {
        val array = JSONArray()
        repeat(1_000) { index ->
            array.put(
                JSONObject()
                    .put("domain", ".family$index.example.com")
                    .put("match", "suffix")
                    .put("action", "block")
                    .put("category", "telemetry")
                    .put("source", "test"),
            )
        }
        array.put(JSONObject().put("domain", "api.installer.xiaomi.com").put("action", "allow"))
        val json = JSONObject().put("version", "2026.12.03-1").put("updated", "2026-12-03T22:10:00+08:00").put("domains", array).toString()

        val started = System.nanoTime()
        val list = Blocklist.parse(json, 0L)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        println("[bench] parse 1001 entries = ${elapsedMs}ms")

        assertTrue(list != null)
        assertTrue(elapsedMs < 1_000)
        assertTrue(list!!.isBlocked("x.family42.example.com"))
    }

    @Test
    fun parsesShippedV2SnapshotQuickly() {
        val json = javaClass.classLoader!!.getResource("kr22-live-list.json")!!.readText()
        val started = System.nanoTime()
        val list = Blocklist.parse(json, 0L)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        println("[bench] real v7 snapshot (75 entries) parse = ${elapsedMs}ms")
        assertTrue(list != null)
        assertTrue(elapsedMs < 500)
        assertTrue(list!!.isBlocked("tracking.miui.com"))
        assertEquals(59, list.size)
    }
}
