package org.tuxai.shield.data

/**
 * 解析走谁：三组内置选项。数据写死在 App 里，不走接口。
 *
 * - [OURS] 我们的服务器（默认）：带名单兜底与 ECS，隐私边界见隐私协议第 4 节。
 * - [PUBLIC] 公共加密 DNS：只作我们的服务器不可用时的兜底，能看到你的查询。
 * - [CUSTOM] 自建：端点用设置页里那个可编辑的「DoH 端点」，不另开输入框。
 */
enum class DnsProviderKind { OURS, PUBLIC, CUSTOM }

data class DnsProvider(
    val id: String,
    val kind: DnsProviderKind,
    val title: String,
    val endpoint: String,
    /** 一行说明：这档干什么、速度/地域特点。 */
    val summary: String,
    /** 隐私代价。公共 DNS 必须写清，界面上用强调色展示。 */
    val privacyNote: String,
) {
    /** 自建的端点由用户填，其余内置。 */
    val isBuiltIn: Boolean get() = kind != DnsProviderKind.CUSTOM
}

object DnsProviders {
    const val OURS_ID = "ours"
    const val CUSTOM_ID = "custom"

    val OURS = DnsProvider(
        id = OURS_ID,
        kind = DnsProviderKind.OURS,
        title = "我们的服务器",
        endpoint = Defaults.DOH_ENDPOINT,
        summary = "默认。带签名名单兜底，国内站点按你的大致地区（/24）解析",
        privacyNote = "查询在服务器落地：能看到你的 IP、查询的域名和时间，两层日志各留 14 天，不建立用户画像、不出售。详见隐私协议第 4 节。",
    )

    /** 只作兜底：默认不选，选了要把代价写明白。 */
    val PUBLIC: List<DnsProvider> = listOf(
        DnsProvider(
            id = "public-ali",
            kind = DnsProviderKind.PUBLIC,
            title = "阿里公共 DNS（DoH）",
            endpoint = "https://dns.alidns.com/dns-query",
            summary = "国内延迟低，我们的服务器连不上时可用",
            privacyNote = "这是阿里云的解析器，不是我们的：它能看到你的源 IP、查询的域名和时间，日志与保留期由它自己的隐私政策决定，我们看不到也管不了。",
        ),
        DnsProvider(
            id = "public-tencent",
            kind = DnsProviderKind.PUBLIC,
            title = "腾讯公共 DNS（DoH）",
            endpoint = "https://doh.pub/dns-query",
            summary = "另一个国内兜底，适合判断是不是单一服务商的问题",
            privacyNote = "这是腾讯的解析器，不是我们的：它能看到你的源 IP、查询的域名和时间，日志与保留期由它自己的隐私政策决定，我们看不到也管不了。",
        ),
    )

    val CUSTOM = DnsProvider(
        id = CUSTOM_ID,
        kind = DnsProviderKind.CUSTOM,
        title = "自建 DoH 服务器",
        endpoint = "",
        summary = "端点用设置页里的「DoH 端点」，填你自己的服务器",
        privacyNote = "查询直接发到你填的那台服务器，看到这些数据的人就是你自己。",
    )

    val ALL: List<DnsProvider> = listOf(OURS) + PUBLIC + listOf(CUSTOM)

    fun byId(id: String?): DnsProvider = ALL.firstOrNull { it.id == id } ?: OURS

    /** 当前生效的 DoH 端点：内置的直接用内置值，自建的用设置里那个字段。 */
    fun effectiveEndpoint(providerId: String?, customEndpoint: String): String {
        val provider = byId(providerId)
        return if (provider.kind == DnsProviderKind.CUSTOM) {
            customEndpoint.ifBlank { Defaults.DOH_ENDPOINT }
        } else {
            provider.endpoint
        }
    }
}

/** 当前设置下真正会用的 DoH 端点。服务端启动、测速、显示都读它。 */
fun ShieldSettings.effectiveDohEndpoint(): String =
    DnsProviders.effectiveEndpoint(dnsProvider, dohEndpoint)
