package org.tuxai.shield.data

import androidx.annotation.StringRes
import org.tuxai.shield.R

/**
 * 三档防护。描述写在资源里，方便以后翻译；这里的标签用于日志和持久化 id。
 */
enum class ProtectionTier(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val badgeRes: Int,
    @StringRes val summaryRes: Int,
) {
    LOW(
        id = "low",
        titleRes = R.string.tier_low_title,
        badgeRes = R.string.tier_low_badge,
        summaryRes = R.string.tier_low_summary,
    ),
    MID(
        id = "mid",
        titleRes = R.string.tier_mid_title,
        badgeRes = R.string.tier_mid_badge,
        summaryRes = R.string.tier_mid_summary,
    ),
    FULL(
        id = "full",
        titleRes = R.string.tier_full_title,
        badgeRes = R.string.tier_full_badge,
        summaryRes = R.string.tier_full_summary,
    ),
    ;

    companion object {
        fun fromId(id: String?): ProtectionTier = entries.firstOrNull { it.id == id } ?: LOW
    }
}
