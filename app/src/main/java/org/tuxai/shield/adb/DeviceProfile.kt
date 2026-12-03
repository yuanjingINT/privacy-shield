package org.tuxai.shield.adb

import android.os.Build

/**
 * 机型画像：只读 Build 字段与小米系统属性，用来决定展示哪一组停用清单。
 * 属性读不到时返回 null，UI 回落到「通用安全子集」。
 */
data class DeviceProfile(
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val miuiVersionName: String?,
    val hyperOsVersionName: String?,
    val region: String?,
) {
    val isXiaomiBrand: Boolean
        get() = manufacturer.lowercase() in XIAOMI_BRANDS

    /** 版本是否可识别（MIUI 或 HyperOS 属性至少有一个）。 */
    val versionKnown: Boolean
        get() = !hyperOsVersionName.isNullOrBlank() || !miuiVersionName.isNullOrBlank()

    val versionLabel: String
        get() = when {
            !hyperOsVersionName.isNullOrBlank() -> "HyperOS ${hyperOsVersionName.removePrefix("OS")}"
            !miuiVersionName.isNullOrBlank() -> "MIUI $miuiVersionName"
            else -> "版本未识别"
        }

    /** 名单里的区域键：cn / global；未知返回 null。 */
    val regionKey: String?
        get() = when {
            region.isNullOrBlank() -> null
            region.equals("CN", ignoreCase = true) -> "cn"
            else -> "global"
        }

    val regionLabel: String
        get() = when (regionKey) {
            "cn" -> "中国版"
            "global" -> "国际版（$region）"
            else -> "区域未识别"
        }

    companion object {
        private val XIAOMI_BRANDS = setOf("xiaomi", "redmi", "poco")

        fun read(): DeviceProfile = DeviceProfile(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            miuiVersionName = systemProperty("ro.miui.ui.version.name"),
            hyperOsVersionName = systemProperty("ro.mi.os.version.name"),
            region = systemProperty("ro.miui.region"),
        )

        private fun systemProperty(key: String): String? = runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java)
            (get.invoke(null, key) as? String)?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
