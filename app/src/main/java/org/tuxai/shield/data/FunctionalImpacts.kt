package org.tuxai.shield.data

/**
 * 首页「这档会关掉什么」的数据来源：
 * 1. 优先用名单条目自带的 `impact` 字段（运维后续可补，App 不用改）；
 * 2. 名单还没带时，用这里维护的已知功能影响兜底，只对「确实在拦截列表里」的域名生效。
 *
 * 只登记会伤及用户功能的族；纯上报/广告目标不列，避免把正常拦截说成损失。
 */
object FunctionalImpacts {
    /** 一档代价的分组：title 为 null 的是普通功能影响，非 null 的按类别单列（如输入法云功能）。 */
    data class Group(val title: String?, val items: List<String>)

    private val FALLBACK: Map<String, String> = linkedMapOf(
        "sec.miui.com" to "云查杀不可用（本地扫描保留）",
        "sys.miui.com" to "部分云控特性失效（不影响开机与系统更新）",
        "mcc.miui.com" to "信息流内容可能加载失败",
        "detection-aigc.engine.miui.com" to "AI 通话反诈检测失效（通话本身不受影响）",
        "fraud-detection.engine.miui.com" to "诈骗号码云端比对失效",
        "dm.wo.com.cn" to "联通卡 DM 注册可能受影响",
        "a.fxltsbl.com" to "移动卡 DM 注册可能受影响",
        "zzhc.vnet.cn" to "设备注册/查找手机关联功能可能受影响",
    )

    /** 「关掉后体验变差但不影响使用」的判定：以名单文案为准，不按厂商硬编码。 */
    private val DEGRADATION_HINTS = listOf("变差", "推荐", "广告推荐", "个性化")

    fun isDegradation(text: String): Boolean = DEGRADATION_HINTS.any { text.contains(it) }

    fun collect(blocklist: Blocklist): List<Group> {
        val main = LinkedHashSet<String>()
        val ime = LinkedHashSet<String>()
        val degraded = LinkedHashSet<String>()
        val domainsWithServerImpact = HashSet<String>()
        blocklist.entries.forEach { entry ->
            val text = entry.impact?.trim().orEmpty()
            if (text.isNotEmpty()) {
                // 输入法云上传单列：代价是「云输入/词库同步/语音输入」没了，本地打字不受影响，
                // 混进普通功能影响会让人以为输入法坏了。
                when {
                    entry.category.startsWith("ime-cloud") -> ime += text
                    isDegradation(text) -> degraded += text
                    else -> main += text
                }
                // 后缀条目的 domain 形如 ".mi-fds.com"，比较时去掉前导点
                domainsWithServerImpact += entry.domain.removePrefix(".")
            }
        }
        FALLBACK.forEach { (domain, text) ->
            // 线上已给该域名写了 impact 时，内置兜底让位，避免同一功能出现两套文案
            if (domain !in domainsWithServerImpact && blocklist.isBlocked(domain)) main += text
        }
        return buildList {
            if (main.isNotEmpty()) add(Group(null, main.toList()))
            if (ime.isNotEmpty()) add(Group("输入法云功能", ime.toList()))
            if (degraded.isNotEmpty()) add(Group("体验会变差（不影响使用）", degraded.toList()))
        }
    }
}
