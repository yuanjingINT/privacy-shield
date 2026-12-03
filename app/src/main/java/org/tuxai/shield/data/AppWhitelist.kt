package org.tuxai.shield.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.text.Collator
import java.util.Locale

/** 桌面可见的已安装应用，只用于「必要 App 白名单」页展示。 */
data class InstalledApp(val packageName: String, val label: String)

/**
 * 必要 App 白名单：靠 VpnService.addDisallowedApplication 做 per-app 排除。
 *
 * 被排除的 App 完全不走 tun（本机只接管 DNS，也没有默认路由），因此它们用系统原始
 * resolver，完全不受本应用拦截——不是「少拦几条」，而是「不受保护」。
 *
 * 不做域名表：DNS 层无法区分发起查询的 App，只有 per-app 排除这一条路。
 * 不申请 QUERY_ALL_PACKAGES：只通过 manifest 的 <queries> 查询带启动图标的桌面应用。
 */
object AppWhitelist {
    /** 兜底上限，避免有人把整机 App 全勾上后隧道参数过大。 */
    const val MAX_EXCLUDED = 64

    fun load(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        } catch (_: Exception) {
            emptyList()
        }
        val own = context.packageName
        val byPackage = LinkedHashMap<String, InstalledApp>()
        resolved.forEach { info ->
            val pkg = info.activityInfo?.packageName ?: return@forEach
            if (pkg == own) return@forEach
            if (pkg in byPackage) return@forEach
            val label = try {
                info.loadLabel(pm)?.toString()?.trim().orEmpty()
            } catch (_: Exception) {
                ""
            }
            byPackage[pkg] = InstalledApp(packageName = pkg, label = label.ifBlank { pkg })
        }
        return order(byPackage.values)
    }

    /**
     * 按显示名排序（中文按拼音，用 Collator 而不是码点，否则「微信」会排在「支付宝」前）；
     * 同名时按包名，保证每次打开顺序一致。
     */
    fun order(apps: Collection<InstalledApp>): List<InstalledApp> {
        val collator = Collator.getInstance(Locale.CHINA)
        return apps.sortedWith { a, b ->
            val byLabel = collator.compare(a.label, b.label)
            if (byLabel != 0) byLabel else a.packageName.compareTo(b.packageName)
        }
    }

    /** 过滤空串、去重、夹到上限；Android 的包名不会带空白，但用户态数据要防脏。 */
    fun sanitize(packages: Collection<String>): Set<String> =
        packages.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_EXCLUDED)
            .toSet()

    fun toggle(current: Set<String>, packageName: String, excluded: Boolean): Set<String> {
        val next = current.toMutableSet()
        if (excluded) next += packageName else next -= packageName
        return sanitize(next)
    }
}
