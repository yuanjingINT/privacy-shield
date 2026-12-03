package org.tuxai.shield.data

object Defaults {
    /** kr22 的 DoH 端点（由「运维」维护，最终以运维公布为准）。 */
    const val DOH_ENDPOINT = "https://dns.tuxai.org/dns-query"

    /** 名单热更新地址（kr22 接口，字段 domain/match/action/category/source）。 */
    const val BLOCKLIST_URL = "https://dns.tuxai.org/shield/list.json"

    /** 缓存超过 12 小时就在启动时后台刷新。 */
    const val REFRESH_INTERVAL_MS = 12L * 60 * 60 * 1000

    /** 更新清单（运维发布，ed25519 签名覆盖整个清单）。 */
    /** 发布证书的 SHA-256；签名对不上（例如 F-Droid 版）就关掉更新提示。 */
    const val EXPECTED_APK_CERT_SHA256 = "474f32c94639ff866ba35588a4bc0e549173aadcdcef363d296e6a5847f6520c"

    const val UPDATE_MANIFEST_URL = "https://dns.tuxai.org/shield/latest.json"

    /** 代码内置的备用镜像（清单里也会带 mirrors；这里用于「第一次安装、清单还没拿到」时兜底）。 */
    val UPDATE_MIRROR_BASES: List<String> = listOf("https://74-50-65-177.sslip.io/shield")

    /**
     * 硬编码 IP + SNI 的最后兜底（exit-us）：域名全被墙、但机器 IP 还通时用。
     * 由运维给出后填这里：IP 与证书上的主机名（sslip.io 形式）。
     */
    const val UPDATE_PINNED_IP: String = "74.50.65.177"
    const val UPDATE_PINNED_TLS_HOST: String = "74-50-65-177.sslip.io"
    val UPDATE_PINNED_SOURCE: UpdateSources.Source? =
        if (UPDATE_PINNED_IP.isNotBlank() && UPDATE_PINNED_TLS_HOST.isNotBlank()) {
            UpdateSources.Source(
                url = "https://$UPDATE_PINNED_IP/shield/latest.json",
                pinnedIp = UPDATE_PINNED_IP,
                tlsHost = UPDATE_PINNED_TLS_HOST,
            )
        } else {
            null
        }

    /** 最多 24 小时查一次更新，避免每次启动都打服务器。 */
    const val UPDATE_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

    /** 自愿诊断上报端点（与 DoH 同域同证书）。 */
    const val REPORT_ENDPOINT = "https://dns.tuxai.org/report/v1"
}
