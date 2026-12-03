package org.tuxai.shield

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.tuxai.shield.vpn.DnsWire
import org.tuxai.shield.vpn.DohClient

/**
 * 真实端点联调，默认跳过：./gradlew testDebugUnitTest -Dshield.live=true
 * 走的正是 App 里 DohClient 的同一段代码（HttpURLConnection + 系统信任链）。
 */
class LiveDohTest {
    @Test
    fun endpointAnswersRealQuery() {
        assumeTrue(System.getProperty("shield.live") == "true")
        val endpoint = System.getProperty("shield.live.endpoint") ?: "https://dns.tuxai.org/dns-query"
        val query = DnsWire.buildQuery("example.com", DnsWire.TYPE_A, id = 0x2345)

        val started = System.nanoTime()
        val response = DohClient.query(endpoint, query, 10_000)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000

        assertNotNull("DoH 无响应：$endpoint", response)
        assertTrue("响应不是合法 DNS 报文", DnsWire.isValidResponse(query, response!!))
        println("[live] DoH $endpoint -> ${response.size} bytes, ${elapsedMs}ms")
    }
}
