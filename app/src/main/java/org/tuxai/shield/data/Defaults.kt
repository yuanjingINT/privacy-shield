package org.tuxai.shield.data

object Defaults {
    /** kr22 的 DoH 端点（由「运维」维护，最终以运维公布为准）。 */
    const val DOH_ENDPOINT = "https://dns.tuxai.org/dns-query"

    /** 名单热更新地址（kr22 接口，字段 domain/match/action/category/source）。 */
    const val BLOCKLIST_URL = "https://dns.tuxai.org/shield/list.json"

    /** 缓存超过 12 小时就在启动时后台刷新。 */
    const val REFRESH_INTERVAL_MS = 12L * 60 * 60 * 1000

    /** 更新清单（运维发布，ed25519 签名覆盖整个清单）。 */
    const val UPDATE_MANIFEST_URL = "https://dns.tuxai.org/shield/latest.json"

    /** 最多 24 小时查一次更新，避免每次启动都打服务器。 */
    const val UPDATE_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

    /** 自愿诊断上报端点（与 DoH 同域同证书）。 */
    const val REPORT_ENDPOINT = "https://dns.tuxai.org/report/v1"
}
