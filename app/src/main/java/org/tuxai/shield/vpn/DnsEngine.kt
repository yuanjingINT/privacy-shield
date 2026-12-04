package org.tuxai.shield.vpn

import java.net.DatagramSocket
import org.tuxai.shield.data.Blocklist
import org.tuxai.shield.data.BlockSource
import org.tuxai.shield.data.CustomBlocklist
import org.tuxai.shield.data.ProtectionTier
import org.tuxai.shield.data.StrictMode

/**
 * 单个 DNS 查询的处理：命中名单 → 合成应答；未命中 → 按档位选上游。
 */
class DnsEngine(
    private val tier: ProtectionTier,
    private val dohEndpoint: String,
    private val blocklistProvider: () -> Blocklist,
    private val protect: (DatagramSocket) -> Unit,
    private val onBlocked: (BlockedQuery) -> Unit,
    private val onUpstreamProblem: () -> Unit = {},
    private val onUpstreamRecovered: () -> Unit = {},
    /** 严格模式：只有在用户于设置页打开后才为 true；默认关闭。 */
    private val strictMode: () -> Boolean = { false },
    /** 用户自定义屏蔽：内置 allow 优先，所以先看名单是否放行。 */
    private val customDomains: () -> Set<String> = { emptySet() },
) {
    private val health = UpstreamHealthTracker()

    fun resolve(packet: ByteArray): ByteArray? {
        val query = DnsWire.parseQuery(packet) ?: return null
        val domain = Blocklist.normalize(query.name)
        if (strictMode() && StrictMode.matches(domain)) {
            onBlocked(BlockedQuery(domain, BlockSource.STRICT, "App 自带 HTTPDNS 端点"))
            return DnsWire.buildBlockedResponse(query)
        }
        blocklistProvider().matchBlocked(domain)?.let { entry ->
            onBlocked(BlockedQuery(domain, BlockSource.BUILTIN, entry.category))
            return DnsWire.buildBlockedResponse(query)
        }
        customDomains().let { custom ->
            if (custom.isNotEmpty() && !blocklistProvider().isAllowed(domain) && CustomBlocklist.matches(domain, custom)) {
                onBlocked(BlockedQuery(domain, BlockSource.CUSTOM, "自定义屏蔽"))
                return DnsWire.buildBlockedResponse(query)
            }
        }
        val upstream = if (tier == ProtectionTier.LOW) {
            UdpUpstream.query(packet, protect)
        } else {
            DohClient.query(dohEndpoint, packet)
        }
        if (upstream == null || !DnsWire.isValidResponse(packet, upstream)) {
            // 中级/终极档 DoH 失败时不静默降级到明文，直接 SERVFAIL，让问题暴露出来
            if (health.recordFailure()) onUpstreamProblem()
            return DnsWire.buildEmpty(query, rcode = 2)
        }
        if (health.recordSuccess()) onUpstreamRecovered()
        return upstream
    }
}

/** 一次拦截事件：域名、来源（内置/自定义/严格模式）、分类。计数与日志都走这一条。 */
data class BlockedQuery(
    val domain: String,
    val source: BlockSource,
    val category: String,
)
