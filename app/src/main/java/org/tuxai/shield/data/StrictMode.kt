package org.tuxai.shield.data

/**
 * 「严格模式」：把 App 自带的 HTTPDNS 端点拦掉，逼它们回落到系统 DNS，
 * 这样我们的名单才有机会生效（否则 App 自己解析、绕过本面名单）。
 *
 * 这六个域名**写死在代码里，不进 list.json**。原因：名单解析器是「非 allow 即 block」，
 * 如果在名单里新增一个 action（如 strict），老客户端会把它当成 block 执行，
 * 等于给所有老用户强开严格模式——这个坑不能埋。
 *
 * 范围由 Chief 于 2026-12-04 批准，只到这六条。微信（dns.weixin.qq.com.cn、
 * aedns.weixin.qq.com、paydns.weixin.qq.com）与 Apple（doh.dns.apple.com）绝不在此列，
 * 拦了会直接影响微信支付和系统服务。
 */
object StrictMode {
    /** 拦截的端点，仅六个；顺序即文档里的展示顺序。 */
    val domains: List<String> = listOf(
        "httpdns.bilivideo.com",       // B 站播放/点播
        "httpdns.bcelive.com",         // B 站直播
        "httpdns.meituan.com",         // 美团
        "httpdnsmultiapi.meituan.com", // 美团（多接口实例）
        "union-httpdns.gslb.yy.com",   // YY
        "httpdns.alicdn.com",          // 阿里系
    )

    /**
     * 精确匹配或子域匹配（`a.httpdns.meituan.com` 也算命中）。
     * 只有六条，逐个 endsWith 足够，不必上 HashSet。
     */
    fun matches(rawDomain: String): Boolean {
        val domain = Blocklist.normalize(rawDomain)
        if (domain.isEmpty()) return false
        domains.forEach { entry ->
            if (domain == entry || domain.endsWith(".$entry")) return true
        }
        return false
    }
}
