package org.tuxai.shield.data

import android.content.Context
import android.provider.Settings

/**
 * 输入法检查：只读，不改任何设置。
 *
 * DNS 拦不全输入法：它们可以直连 IP、走自己的 DoH，真正管用的是系统里按 App 断网。
 * 所以这里只提示「该输入法会联网」「建议去系统设置关掉它的联网权限」，不自动改任何东西。
 */
object ImeCheck {
    /** 已知会联网的输入法包名 → 厂商名。只用于提示，不做拦截、不写名单。 */
    private val KNOWN: Map<String, String> = linkedMapOf(
        "com.sohu.inputmethod.sogou" to "搜狗输入法",
        "com.sohu.inputmethod.sogou.xiaomi" to "搜狗输入法（小米定制版）",
        "com.sohu.inputmethod.sogou.miui" to "搜狗输入法（MIUI 版）",
        "com.baidu.input" to "百度输入法",
        "com.baidu.input_mi" to "百度输入法（小米版）",
        "com.iflytek.inputmethod" to "讯飞输入法",
        "com.iflytek.inputmethod.miui" to "讯飞输入法（小米版）",
        "com.bytedance.inputmethod.doubao" to "豆包输入法",
        "com.larus.nova" to "豆包输入法",
    )

    /**
     * 包名不完全确定时按关键字兜底（豆包这类新产品包名会变），只用于提示，不用于拦截。
     * 命中即提示「会联网」——宁可多提醒一次，也不假装安全。
     */
    private val KEYWORDS: List<Pair<String, String>> = listOf(
        "sogou" to "搜狗输入法",
        "baidu.input" to "百度输入法",
        "iflytek" to "讯飞输入法",
        "doubao" to "豆包输入法",
        "larus" to "豆包输入法",
    )

    data class Current(val imeId: String, val packageName: String, val riskyVendor: String?)

    fun read(context: Context): Current? {
        val imeId = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        } catch (_: Exception) {
            null
        }?.trim().orEmpty()
        if (imeId.isEmpty()) return null
        val pkg = packageOf(imeId)
        if (pkg.isEmpty()) return null
        return Current(imeId = imeId, packageName = pkg, riskyVendor = riskyVendorOf(pkg))
    }

    /** `com.baidu.input/.ImeService` → `com.baidu.input`。 */
    fun packageOf(imeId: String): String = imeId.substringBefore('/').trim()

    /** 命中已知会联网的输入法时返回厂商名，否则 null。 */
    fun riskyVendorOf(packageName: String): String? {
        val pkg = packageName.trim().lowercase()
        if (pkg.isEmpty()) return null
        KNOWN[pkg]?.let { return it }
        return KEYWORDS.firstOrNull { pkg.contains(it.first) }?.second
    }
}
