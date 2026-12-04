package org.tuxai.shield.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.shieldDataStore: DataStore<Preferences> by preferencesDataStore(name = "shield")

data class ShieldSettings(
    val tier: ProtectionTier = ProtectionTier.LOW,
    val dohEndpoint: String = Defaults.DOH_ENDPOINT,
    val blocklistUrl: String = Defaults.BLOCKLIST_URL,
    val lastRefresh: Long = 0L,
    val blockedTotal: Long = 0L,
    val diagnosticsEnabled: Boolean = false,
    val diagnosticsIncludeModel: Boolean = false,
    val installId: String = "",
    val diagnosticsLastSent: Long = 0L,
    val lastDohOk: Boolean? = null,
    val lastDohMs: Long? = null,
    /** 「必要 App 白名单」：这些包名走系统原始 DNS，完全绕过本防护。默认空。 */
    val excludedPackages: Set<String> = emptySet(),
    /** 上次检查更新的时间（毫秒），用于 24 小时节流。 */
    val updateLastCheck: Long = 0L,
    /** 上次安装结果（PackageInstaller 回调写入，下次打开展示）。 */
    val updateInstallStatus: String = "",
    /** 用户点过「稍后」的版本号，避免同一个版本反复弹。 */
    val updateSkippedVersionCode: Long = 0L,
    /** 最近一次服务器测速的时间与失败原因；成功与否看 lastDohOk / lastDohMs。 */
    val dohCheckedAt: Long = 0L,
    val dohError: String = "",
    /** 「严格模式」：拦掉 App 自带的 HTTPDNS 端点，逼它们回落系统 DNS。默认关闭。 */
    val strictMode: Boolean = false,
    /** 用户自定义屏蔽（只在本机生效，不上传）；上限见 CustomBlocklist.MAX_ENTRIES。 */
    val customDomains: Set<String> = emptySet(),
    /** 上次验签通过的更新源；下次先试它，避免每次都在被墙的主源上等 3 秒。 */
    val updateLastGoodSource: String = "",
    /** 上次验签通过的名单源；下次拉名单先试它（服务器被墙时仍能拿到新名单）。 */
    val blocklistLastGoodSource: String = "",
    /** 上次成功解析的清单原文；全源失败时用它给种子兜底（磁力链接）。 */
    val updateCachedManifest: String = "",
    /** 拦截日志开关：只记被拦的域名，内存 200 条；关闭即清空。 */
    val blockLogEnabled: Boolean = true,
    /** 众包上报：默认关闭；只上报自定义屏蔽的域名本身。 */
    val crowdReportEnabled: Boolean = false,
    /** 「托管服务器」页选中的解析来源：ours（默认）/ public-* / custom。 */
    val dnsProvider: String = DnsProviders.OURS_ID,
)

class ShieldPreferences(context: Context) {
    private val appContext = context.applicationContext

    private object Keys {
        val tier = stringPreferencesKey("tier")
        val doh = stringPreferencesKey("doh_endpoint")
        val blocklistUrl = stringPreferencesKey("blocklist_url")
        val lastRefresh = longPreferencesKey("last_refresh")
        val blockedTotal = longPreferencesKey("blocked_total")
        val diagnosticsEnabled = booleanPreferencesKey("diagnostics_enabled")
        val diagnosticsIncludeModel = booleanPreferencesKey("diagnostics_include_model")
        val installId = stringPreferencesKey("install_id")
        val diagnosticsLastSent = longPreferencesKey("diagnostics_last_sent")
        val lastDohOk = androidx.datastore.preferences.core.intPreferencesKey("last_doh_ok")
        val lastDohMs = longPreferencesKey("last_doh_ms")
        val excludedPackages = stringSetPreferencesKey("excluded_packages")
        val updateLastCheck = longPreferencesKey("update_last_check")
        val updateInstallStatus = stringPreferencesKey("update_install_status")
        val updateSkipped = longPreferencesKey("update_skipped_version")
        val dohCheckedAt = longPreferencesKey("doh_checked_at")
        val dohError = stringPreferencesKey("doh_error")
        val strictMode = booleanPreferencesKey("strict_mode")
        val customDomains = stringSetPreferencesKey("custom_domains")
        val updateLastGoodSource = stringPreferencesKey("update_last_good_source")
        val blocklistLastGoodSource = stringPreferencesKey("blocklist_last_good_source")
        val updateCachedManifest = stringPreferencesKey("update_cached_manifest")
        val blockLogEnabled = booleanPreferencesKey("block_log_enabled")
        val crowdReportEnabled = booleanPreferencesKey("crowd_report_enabled")
        val dnsProvider = stringPreferencesKey("dns_provider")
    }

    val settings: Flow<ShieldSettings> = appContext.shieldDataStore.data
        .catch { error ->
            if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw error
        }
        .map { prefs ->
            ShieldSettings(
                tier = ProtectionTier.fromId(prefs[Keys.tier]),
                dohEndpoint = prefs[Keys.doh] ?: Defaults.DOH_ENDPOINT,
                blocklistUrl = prefs[Keys.blocklistUrl] ?: Defaults.BLOCKLIST_URL,
                lastRefresh = prefs[Keys.lastRefresh] ?: 0L,
                blockedTotal = prefs[Keys.blockedTotal] ?: 0L,
                diagnosticsEnabled = prefs[Keys.diagnosticsEnabled] ?: false,
                diagnosticsIncludeModel = prefs[Keys.diagnosticsIncludeModel] ?: false,
                installId = prefs[Keys.installId] ?: "",
                diagnosticsLastSent = prefs[Keys.diagnosticsLastSent] ?: 0L,
                lastDohOk = prefs[Keys.lastDohOk]?.let { it == 1 },
                lastDohMs = prefs[Keys.lastDohMs]?.takeIf { it >= 0 },
                excludedPackages = prefs[Keys.excludedPackages] ?: emptySet(),
                updateLastCheck = prefs[Keys.updateLastCheck] ?: 0L,
                updateInstallStatus = prefs[Keys.updateInstallStatus] ?: "",
                updateSkippedVersionCode = prefs[Keys.updateSkipped] ?: 0L,
                dohCheckedAt = prefs[Keys.dohCheckedAt] ?: 0L,
                dohError = prefs[Keys.dohError] ?: "",
                strictMode = prefs[Keys.strictMode] ?: false,
                customDomains = prefs[Keys.customDomains] ?: emptySet(),
                updateLastGoodSource = prefs[Keys.updateLastGoodSource] ?: "",
                blocklistLastGoodSource = prefs[Keys.blocklistLastGoodSource] ?: "",
                updateCachedManifest = prefs[Keys.updateCachedManifest] ?: "",
                blockLogEnabled = prefs[Keys.blockLogEnabled] ?: true,
                crowdReportEnabled = prefs[Keys.crowdReportEnabled] ?: false,
                dnsProvider = prefs[Keys.dnsProvider] ?: DnsProviders.OURS_ID,
            )
        }

    suspend fun snapshot(): ShieldSettings = settings.first()

    suspend fun setTier(tier: ProtectionTier) {
        appContext.shieldDataStore.edit { it[Keys.tier] = tier.id }
    }

    suspend fun setDnsProvider(providerId: String) {
        appContext.shieldDataStore.edit { it[Keys.dnsProvider] = providerId }
    }

    suspend fun setDohEndpoint(endpoint: String) {
        appContext.shieldDataStore.edit { it[Keys.doh] = endpoint }
    }

    suspend fun setBlocklistLastGoodSource(url: String) {
        appContext.shieldDataStore.edit { it[Keys.blocklistLastGoodSource] = url }
    }

    suspend fun setBlocklistUrl(url: String) {
        appContext.shieldDataStore.edit { it[Keys.blocklistUrl] = url }
    }

    suspend fun setLastRefresh(millis: Long) {
        appContext.shieldDataStore.edit { it[Keys.lastRefresh] = millis }
    }

    suspend fun addBlocked(count: Long) {
        if (count <= 0) return
        appContext.shieldDataStore.edit { prefs ->
            prefs[Keys.blockedTotal] = (prefs[Keys.blockedTotal] ?: 0L) + count
        }
    }

    suspend fun setDiagnosticsEnabled(enabled: Boolean) {
        appContext.shieldDataStore.edit { it[Keys.diagnosticsEnabled] = enabled }
    }

    suspend fun setDiagnosticsIncludeModel(include: Boolean) {
        appContext.shieldDataStore.edit { it[Keys.diagnosticsIncludeModel] = include }
    }

    suspend fun setInstallId(id: String) {
        appContext.shieldDataStore.edit { it[Keys.installId] = id }
    }

    suspend fun setDiagnosticsLastSent(millis: Long) {
        appContext.shieldDataStore.edit { it[Keys.diagnosticsLastSent] = millis }
    }

    suspend fun setLastDohResult(ok: Boolean, latencyMs: Long?, error: String? = null) {
        appContext.shieldDataStore.edit {
            it[Keys.lastDohOk] = if (ok) 1 else 0
            it[Keys.lastDohMs] = latencyMs ?: -1L
            it[Keys.dohCheckedAt] = System.currentTimeMillis()
            it[Keys.dohError] = if (ok) "" else (error ?: "未知错误")
        }
    }

    suspend fun setExcludedPackages(packages: Set<String>) {
        appContext.shieldDataStore.edit { it[Keys.excludedPackages] = packages }
    }

    suspend fun setUpdateLastCheck(millis: Long) {
        appContext.shieldDataStore.edit { it[Keys.updateLastCheck] = millis }
    }

    suspend fun setUpdateInstallStatus(status: String) {
        appContext.shieldDataStore.edit { it[Keys.updateInstallStatus] = status }
    }

    suspend fun setUpdateSkippedVersion(versionCode: Long) {
        appContext.shieldDataStore.edit { it[Keys.updateSkipped] = versionCode }
    }

    suspend fun setStrictMode(enabled: Boolean) {
        appContext.shieldDataStore.edit { it[Keys.strictMode] = enabled }
    }

    suspend fun setCustomDomains(domains: Set<String>) {
        appContext.shieldDataStore.edit { it[Keys.customDomains] = domains }
    }

    suspend fun setUpdateLastGoodSource(url: String) {
        appContext.shieldDataStore.edit { it[Keys.updateLastGoodSource] = url }
    }

    suspend fun setUpdateCachedManifest(json: String) {
        appContext.shieldDataStore.edit { it[Keys.updateCachedManifest] = json }
    }

    suspend fun setBlockLogEnabled(enabled: Boolean) {
        appContext.shieldDataStore.edit { it[Keys.blockLogEnabled] = enabled }
    }

    suspend fun setCrowdReportEnabled(enabled: Boolean) {
        appContext.shieldDataStore.edit { it[Keys.crowdReportEnabled] = enabled }
    }
}
