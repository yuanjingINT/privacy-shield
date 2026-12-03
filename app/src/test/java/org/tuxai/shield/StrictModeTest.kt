package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.data.StrictMode

class StrictModeTest {
    @Test
    fun scopeIsExactlySixEndpoints() {
        assertEquals(6, StrictMode.domains.size)
        assertEquals(
            listOf(
                "httpdns.bilivideo.com",
                "httpdns.bcelive.com",
                "httpdns.meituan.com",
                "httpdnsmultiapi.meituan.com",
                "union-httpdns.gslb.yy.com",
                "httpdns.alicdn.com",
            ),
            StrictMode.domains,
        )
    }

    @Test
    fun wechatAndAppleAreNeverTouched() {
        // 拦了会直接影响微信支付与系统服务，Chief 明确不碰
        listOf(
            "dns.weixin.qq.com.cn",
            "aedns.weixin.qq.com",
            "paydns.weixin.qq.com",
            "doh.dns.apple.com",
            "doh.cleanbrowsing.org",
        ).forEach { assertFalse(it, StrictMode.matches(it)) }
    }

    @Test
    fun exactAndSubdomainMatch() {
        StrictMode.domains.forEach { assertTrue(it, StrictMode.matches(it)) }
        assertTrue(StrictMode.matches("HTTPDNS.BiliVideo.com"))
        assertTrue(StrictMode.matches("a.httpdns.meituan.com"))
        assertTrue(StrictMode.matches("httpdns.meituan.com."))
    }

    @Test
    fun nearMissesDoNotMatch() {
        listOf(
            "httpdns.example.com",
            "api.bilibili.com",
            "httpdns.bilivideo.com.cn",
            "nothttpdns.alicdn.com",
            "",
        ).forEach { assertFalse(it, StrictMode.matches(it)) }
    }
}
