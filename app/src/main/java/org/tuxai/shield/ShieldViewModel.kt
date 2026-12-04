package org.tuxai.shield

import android.app.Application
import java.util.UUID
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tuxai.shield.data.BlocklistRepository
import org.tuxai.shield.data.BlocklistEntry
import org.tuxai.shield.data.BlockEvent
import org.tuxai.shield.data.BlockLog
import org.tuxai.shield.data.CustomBlocklist
import org.tuxai.shield.data.DnsProvider
import org.tuxai.shield.data.DnsProviders
import org.tuxai.shield.data.effectiveDohEndpoint
import org.tuxai.shield.data.FunctionalImpacts
import org.tuxai.shield.data.AppWhitelist
import org.tuxai.shield.data.InstalledApp
import org.tuxai.shield.data.ProtectionTier
import org.tuxai.shield.data.RefreshOutcome
import org.tuxai.shield.data.ShieldPreferences
import org.tuxai.shield.data.ShieldSettings
import org.tuxai.shield.data.UpdateCheck
import org.tuxai.shield.data.UpdateManifest
import org.tuxai.shield.data.UpdateRepository
import org.tuxai.shield.update.UpdateInstaller
import org.tuxai.shield.update.UpdateState
import org.tuxai.shield.diagnostics.RateLimit
import org.tuxai.shield.diagnostics.SendResult
import org.tuxai.shield.vpn.DnsWire
import org.tuxai.shield.vpn.DohClient
import org.tuxai.shield.vpn.DohOutcome
import org.tuxai.shield.vpn.ProtectionState
import org.tuxai.shield.vpn.VpnController
import org.tuxai.shield.vpn.VpnState

data class BlocklistInfo(
    /** 拦截条目数（allow 不在其中）。 */
    val blockCount: Int = 0,
    /** 显式放行条目数。 */
    val allowCount: Int = 0,
    /** 拦截 + 放行，页面上的「共 N 条」。 */
    val totalCount: Int = 0,
    val version: Int = 0,
    val versionLabel: String = "",
    val updatedAtMillis: Long = 0L,
    val source: String = "",
)

data class DohTestResult(val ok: Boolean, val message: String)

class ShieldViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ShieldApp
    private val prefs: ShieldPreferences = app.prefs
    private val repository: BlocklistRepository = app.repository
    private val updateRepository = UpdateRepository(application, prefs)

    var settings by mutableStateOf(ShieldSettings())
        private set

    var blocklistInfo by mutableStateOf(BlocklistInfo())
        private set

    /** 当前名单会伤及的功能，首页展示。 */
    var functionalImpacts by mutableStateOf<List<FunctionalImpacts.Group>>(emptyList())
        private set

    var blocklistEntries by mutableStateOf<List<BlocklistEntry>>(emptyList())
        private set

    /** 名单里显式放行的条目（含理由），名单详情页单列一栏。 */
    var allowlistEntries by mutableStateOf<List<BlocklistEntry>>(emptyList())
        private set

    /** null = 还没加载；只在打开「必要 App 白名单」页时读一次。 */
    var installedApps by mutableStateOf<List<InstalledApp>?>(null)
        private set

    var refreshing by mutableStateOf(false)
        private set

    var availableUpdate by mutableStateOf<UpdateManifest?>(null)
        private set
    var updateBelowCompatibility by mutableStateOf(false)
        private set
    var checkingUpdate by mutableStateOf(false)
        private set
    var downloadingUpdate by mutableStateOf(false)
        private set
    var updateProgress by mutableStateOf(0f)
        private set
    var updateError by mutableStateOf<String?>(null)
        private set
    /** 检测到新版本就弹窗；「以后再说」只关掉本次会话，下次启动仍会检测。 */
    var updateDialogVisible by mutableStateOf(false)
        private set
    private var dialogDismissedThisSession = false

    /** 所有更新源都连不上时的兜底提示（可能被墙），带上次记住的磁力链接。 */
    var updateOfflineVisible by mutableStateOf(false)
        private set
    var updateOfflineMagnet by mutableStateOf<String?>(null)
        private set
    var updateOfflineReason by mutableStateOf("")
        private set

    var notice by mutableStateOf<String?>(null)
        private set

    var testingDoh by mutableStateOf(false)
        private set

    var dohTestResult by mutableStateOf<DohTestResult?>(null)
        private set

    var diagnosticsSending by mutableStateOf(false)
        private set
    var diagnosticsMessage by mutableStateOf<String?>(null)
        private set
    /** 消息是「问题」还是「正常结果」：429 和失败必须用错误色，不能看着像发送成功。 */
    var diagnosticsMessageIsProblem by mutableStateOf(false)
        private set
    var diagnosticsPreview by mutableStateOf<String?>(null)
        private set

    /** 「拦截日志」：内存里的最近 200 条，只在 App 打开时存在。 */
    var blockEvents by mutableStateOf<List<BlockEvent>>(emptyList())
        private set

    /** 众包上报预览：列出将要发送的自定义域名，可逐条取消。 */
    var crowdPreviewVisible by mutableStateOf(false)
        private set
    var crowdPreviewDomains by mutableStateOf<List<String>>(emptyList())
        private set
    var crowdSelected by mutableStateOf<Set<String>>(emptySet())
        private set
    var crowdSending by mutableStateOf(false)
        private set
    var crowdMessage by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            prefs.settings.collect {
                settings = it
                BlockLog.setEnabled(it.blockLogEnabled)
            }
        }
        viewModelScope.launch {
            BlockLog.events.collect { blockEvents = it }
        }
        publishBlocklistInfo()
        viewModelScope.launch { checkForUpdate(minimal = true) }
        viewModelScope.launch { publishInstallResult() }
    }

    private suspend fun publishInstallResult() {
        val status = prefs.snapshot().updateInstallStatus
        if (status.isBlank()) return
        prefs.setUpdateInstallStatus("")
        notice = when {
            status == "installed" -> "更新已安装，重启 App 后生效"
            status == "cancelled" -> "已取消安装，未做任何更改"
            status.startsWith("failed:") -> "安装失败：${status.removePrefix("failed:")}"
            else -> return
        }
    }

    /** 进入前台：有 SSE 走 SSE，断线时由实时类每 60 秒带 ETag 补一次。 */
    fun onForeground() {
        app.realtime.start()
        viewModelScope.launch {
            when (val outcome = repository.refreshConditional()) {
                is RefreshOutcome.Updated -> publishBlocklistInfo()
                else -> Unit
            }
        }
    }

    fun onBackground() {
        app.realtime.stop()
    }

    /** 启动时最多 24 小时查一次；force 用于设置页手动检查。 */
    fun checkForUpdate(force: Boolean = false, minimal: Boolean = false) {
        if (checkingUpdate) return
        checkingUpdate = true
        updateError = null
        viewModelScope.launch {
            val result = updateRepository.check(force)
            when (result) {
                is UpdateCheck.Available -> {
                    availableUpdate = result.manifest
                    updateBelowCompatibility = result.belowCompatibility
                    updateError = null
                    if (!dialogDismissedThisSession) updateDialogVisible = true
                    if (force) notice = "有新版本 v${result.manifest.versionName}"
                }

                is UpdateCheck.UpToDate -> if (force) notice = "已是最新版本（v${result.versionName}）"
                UpdateCheck.SignatureMismatch -> {
                    // F-Droid 版/第三方重签：装不上我们的包，就别弹窗打扰，只在手动检查时说明原因
                    if (force) notice = "当前安装包的签名不是发布签名（可能是 F-Droid 版），已关闭自动更新"
                    app.diagnosticsBuffer.append("update", "signature mismatch, auto-update disabled")
                }
                is UpdateCheck.Failed -> {
                    // fail-closed：验签失败就当没有更新，不退回直接下载
                    if (force) {
                        updateError = "检查失败：${result.reason}"
                        updateOfflineReason = result.reason
                        updateOfflineMagnet = updateRepository.cachedMagnet()
                        updateOfflineVisible = true
                    }
                    app.diagnosticsBuffer.append("update", "check failed: ${result.reason}")
                }

                UpdateCheck.Skipped -> Unit
            }
            checkingUpdate = false
        }
    }

    fun downloadAndInstallUpdate() {
        val manifest = availableUpdate ?: return
        if (downloadingUpdate) return
        downloadingUpdate = true
        updateProgress = 0f
        updateError = null
        viewModelScope.launch {
            try {
                val file = updateRepository.download(manifest) { progress -> updateProgress = progress }
                when (val started = UpdateInstaller.startInstall(getApplication(), file)) {
                    UpdateInstaller.StartResult.Started -> Unit

                    UpdateInstaller.StartResult.NeedsInstallPermission -> {
                        updateError = "还差一步：系统设置里要允许本应用「安装未知应用」，已帮你打开该开关。"
                        updateDialogVisible = true
                        UpdateInstaller.openInstallPermissionSettings(getApplication())
                    }

                    is UpdateInstaller.StartResult.Failed -> {
                        updateError = "安装失败：${started.message}"
                        updateDialogVisible = true
                    }
                }
            } catch (error: Exception) {
                updateError = "下载或校验失败：${error.message ?: "网络错误"}"
                updateDialogVisible = true
            } finally {
                downloadingUpdate = false
            }
        }
    }

    /** 「以后再说」：只关本次会话，不写偏好、下次启动照样检测。 */
    fun dismissUpdateDialog() {
        updateDialogVisible = false
        dialogDismissedThisSession = true
    }

    fun dismissUpdateError() {
        updateError = null
    }

    fun dismissUpdateOffline() {
        updateOfflineVisible = false
    }

    fun setBlockLogEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBlockLogEnabled(enabled)
            BlockLog.setEnabled(enabled)
            notice = if (enabled) "拦截日志已开启（只在内存，最多 200 条）" else "拦截日志已关闭，已有记录已清空"
        }
    }

    fun clearBlockLog() {
        BlockLog.clear()
        notice = "拦截日志已清空"
    }

    /**
     * 众包上报（默认关）。只取自定义屏蔽列表，每次最多 100 条；发送前先给预览，可逐条取消。
     * 绝不上报查询记录、时间、次数。
     */
    fun setCrowdReportEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setCrowdReportEnabled(enabled)
            if (enabled) {
                notice = "众包上报已开启：只发你自己添加的屏蔽域名"
                openCrowdPreview()
            } else {
                notice = "众包上报已关闭，不会再发送"
            }
        }
    }

    fun openCrowdPreview() {
        val domains = settings.customDomains
            .mapNotNull { org.tuxai.shield.diagnostics.ReportPayload.reportableDomain(it) }
            .distinct()
            .sorted()
            .take(org.tuxai.shield.diagnostics.ReportPayload.MAX_CROWD_DOMAINS)
        if (domains.isEmpty()) {
            notice = "自定义屏蔽列表是空的，先加几条再上报"
            return
        }
        crowdPreviewDomains = domains
        crowdSelected = domains.toSet()
        crowdMessage = null
        crowdPreviewVisible = true
    }

    fun toggleCrowdDomain(domain: String) {
        crowdSelected = if (domain in crowdSelected) crowdSelected - domain else crowdSelected + domain
    }

    fun setAllCrowdSelected(selected: Boolean) {
        crowdSelected = if (selected) crowdPreviewDomains.toSet() else emptySet()
    }

    fun dismissCrowdPreview() {
        if (crowdSending) return
        crowdPreviewVisible = false
    }

    fun sendCrowdReport() {
        if (crowdSending) return
        val domains = crowdPreviewDomains
            .filter { it in crowdSelected }
            .mapNotNull { org.tuxai.shield.diagnostics.ReportPayload.reportableDomain(it) }
            .distinct()
        if (domains.isEmpty()) {
            crowdMessage = "没有可上报的域名（未勾选，或勾选的都不符合上报规则），没有发送"
            return
        }
        crowdSending = true
        crowdMessage = null
        viewModelScope.launch {
            val installId = settings.installId.ifBlank { "unknown-install" }
            app.diagnosticsReporter.blocklistVersionLabel =
                repository.current.versionLabel.ifBlank { repository.current.version.toString() }
            when (val result = app.diagnosticsReporter.sendCrowdReport(domains, installId)) {
                is SendResult.Success ->
                    crowdMessage = "已发送 ${domains.size} 条域名（没有时间戳、次数或查询记录）"
                is SendResult.RateLimited ->
                    crowdMessage = RateLimit.message(result.retryAfterSeconds)
                is SendResult.Failed ->
                    crowdMessage = "发送失败：${result.reason}"
            }
            crowdSending = false
        }
    }

    fun copyOfflineMagnet() {
        copyMagnet(updateOfflineMagnet, "本机还没记下种子信息：先成功检查一次更新，之后被墙时才有磁力可用")
    }

    /** 种子兜底：复制 magnet，顺带尝试唤起已装的 BT 客户端。 */
    fun copyUpdateMagnet() {
        copyMagnet(availableUpdate?.magnet(), "清单里没有 infohash，无法生成种子链接")
    }

    private fun copyMagnet(magnet: String?, emptyHint: String) {
        if (magnet == null) {
            notice = emptyHint
            return
        }
        val clipboard = getApplication<Application>().getSystemService(android.content.ClipboardManager::class.java)
        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("magnet", magnet))
        val opened = runCatching {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(magnet))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(intent)
            true
        }.getOrDefault(false)
        notice = if (opened) "magnet 已复制，正在打开 BT 客户端" else "magnet 已复制到剪贴板，粘到任意 BT 客户端即可"
    }

    fun localVersionName(): String = updateRepository.localVersionName()

    private fun publishBlocklistInfo() {
        val list = repository.current
        blocklistInfo = BlocklistInfo(
            blockCount = list.entries.size,
            allowCount = list.allowEntries.size,
            totalCount = list.entries.size + list.allowEntries.size,
            version = list.version,
            versionLabel = list.versionLabel,
            updatedAtMillis = list.updatedAtMillis,
            source = repository.source.label,
        )
        functionalImpacts = FunctionalImpacts.collect(repository.current)
        blocklistEntries = repository.current.entries
        allowlistEntries = repository.current.allowEntries
    }

    /** 打开白名单页时调用：只列桌面可见应用，读到的列表留在内存，不落盘、不上传。 */
    fun loadInstalledApps(force: Boolean = false) {
        if (!force && installedApps != null) return
        viewModelScope.launch {
            installedApps = withContext(Dispatchers.IO) { AppWhitelist.load(getApplication()) }
        }
    }

    fun setAppExcluded(packageName: String, excluded: Boolean) {
        if (packageName.isBlank()) return
        viewModelScope.launch {
            val current = settings.excludedPackages
            val next = AppWhitelist.toggle(current, packageName, excluded)
            if (excluded && packageName !in current && next.size >= AppWhitelist.MAX_EXCLUDED) {
                notice = "最多排除 ${AppWhitelist.MAX_EXCLUDED} 个 App"
                return@launch
            }
            prefs.setExcludedPackages(next)
            val rebuilt = restartIfRunning()
            notice = when {
                excluded && rebuilt -> "已排除：该 App 不再受保护（隧道已重建，网络闪断一下）"
                excluded -> "已排除：该 App 不再受保护，开启防护后生效"
                rebuilt -> "已恢复防护（隧道已重建，网络闪断一下）"
                else -> "已恢复防护，开启防护后生效"
            }
        }
    }

    fun clearExcludedApps() {
        if (settings.excludedPackages.isEmpty()) return
        viewModelScope.launch {
            prefs.setExcludedPackages(emptySet())
            restartIfRunning()
            notice = "已清空白名单，全部 App 重新受防护"
        }
    }

    /**
     * 隧道参数（档位、端点、排除列表）改了就必须重建，否则不生效。
     *
     * 注意：刚写进 DataStore 的值要过一会儿才会回流到 [settings]，所以新建隧道时不能读 [settings]
     * 里的同一项——必须由调用方把「新值」显式传进来，否则会用旧端点重建（切托管服务器时会踩）。
     */
    private fun restartIfRunning(
        strictMode: Boolean = settings.strictMode,
        tier: ProtectionTier = settings.tier,
        endpoint: String = settings.effectiveDohEndpoint(),
    ): Boolean {
        if (VpnState.state.value is ProtectionState.Running) {
            VpnController.start(getApplication(), tier, endpoint, strictMode)
            return true
        }
        return false
    }

    fun selectTier(tier: ProtectionTier) {
        viewModelScope.launch {
            prefs.setTier(tier)
            if (VpnState.state.value is ProtectionState.Running) {
                VpnController.start(getApplication(), tier, settings.effectiveDohEndpoint(), settings.strictMode)
            }
        }
    }

    fun startProtection() {
        VpnController.start(getApplication(), settings.tier, settings.effectiveDohEndpoint(), settings.strictMode)
    }

    /**
     * 严格模式：拦掉 App 自带的 HTTPDNS 端点。默认关；打开/关闭都要重建隧道才生效
     * （端点集合在 DnsEngine 构造时确定），重建会让网络闪断一下。
     */
    fun setStrictMode(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setStrictMode(enabled)
            val rebuilt = restartIfRunning(strictMode = enabled)
            notice = when {
                !enabled -> "严格模式已关闭：App 恢复用自己的 DNS，我们只能拦到走系统 DNS 的部分"
                rebuilt -> "严格模式已开启（隧道已重建，网络闪断一下）"
                else -> "严格模式已开启，开启防护后生效"
            }
        }
    }

    fun stopProtection() {
        VpnController.stop(getApplication())
    }

    fun saveDohEndpoint(value: String) {
        val trimmed = value.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            notice = "DoH 端点必须是 https:// 地址"
            return
        }
        viewModelScope.launch {
            prefs.setDohEndpoint(trimmed)
            val usingCustom = DnsProviders.byId(settings.dnsProvider).kind ==
                org.tuxai.shield.data.DnsProviderKind.CUSTOM
            val rebuilt = if (usingCustom) restartIfRunning(endpoint = trimmed) else false
            notice = when {
                usingCustom && rebuilt -> "自建端点已保存，隧道已按新端点重建（网络闪断一下）"
                usingCustom -> "自建端点已保存；当前解析来源是自建，开防护后生效"
                else -> "DoH 端点已保存；当前解析来源不是「自建」，要切过去才生效"
            }
        }
    }

    fun saveBlocklistUrl(value: String) {
        val trimmed = value.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            notice = "名单地址必须是 https:// 地址"
            return
        }
        viewModelScope.launch {
            prefs.setBlocklistUrl(trimmed)
            notice = "名单地址已保存"
        }
    }

    fun refreshBlocklist() {
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            when (val outcome = repository.refresh()) {
                is RefreshOutcome.Updated -> {
                    publishBlocklistInfo()
                    notice = "名单已更新：拦截 ${outcome.blocklist.entries.size} 条 · 放行 ${outcome.blocklist.allowEntries.size} 条"
                }

                is RefreshOutcome.Failed -> notice = "更新失败：${outcome.reason}"
                RefreshOutcome.Skipped -> notice = "名单已是最新"
            }
            refreshing = false
        }
    }

    /**
     * 自定义屏蔽：只在本机生效、不上传。内置 allow 优先，所以添加前先问名单。
     * 隧道不用重建——服务端收集偏好热更新这份快照。
     */
    fun addCustomDomain(raw: String) {
        viewModelScope.launch {
            val blocklist = repository.current
            val (next, outcome) = CustomBlocklist.add(settings.customDomains, raw, blocklist::isAllowed)
            when (outcome) {
                CustomBlocklist.AddOutcome.ADDED -> {
                    prefs.setCustomDomains(next)
                    notice = "已添加 ${raw.trim().lowercase()}（只在本机生效）"
                }
                CustomBlocklist.AddOutcome.DUPLICATE -> notice = "这条已经在列表里了"
                CustomBlocklist.AddOutcome.INVALID -> notice = "不是合法域名：${raw.trim()}"
                CustomBlocklist.AddOutcome.ALLOWLISTED ->
                    notice = "这条在官方放行名单里，拦了会出问题，所以不会生效（未添加）"
                CustomBlocklist.AddOutcome.FULL ->
                    notice = "最多 ${CustomBlocklist.MAX_ENTRIES} 条，先删几条再加"
            }
        }
    }

    fun removeCustomDomain(domain: String) {
        viewModelScope.launch {
            prefs.setCustomDomains(settings.customDomains - domain)
            notice = "已移除 $domain"
        }
    }

    fun importCustomDomains(text: String) {
        viewModelScope.launch {
            val blocklist = repository.current
            val result = CustomBlocklist.import(settings.customDomains, text, blocklist::isAllowed)
            prefs.setCustomDomains(result.domains)
            val parts = buildList {
                add("新增 ${result.added} 条")
                if (result.duplicates > 0) add("重复 ${result.duplicates}")
                if (result.invalid > 0) add("不是域名 ${result.invalid}")
                if (result.allowlisted > 0) add("官方放行跳过 ${result.allowlisted}")
                if (result.overflow > 0) add("超出 ${CustomBlocklist.MAX_ENTRIES} 条跳过 ${result.overflow}")
            }
            notice = "导入完成：" + parts.joinToString(" · ")
        }
    }

    /** 导出给剪贴板；纯文本，一行一个。 */
    fun exportCustomDomains(): String = CustomBlocklist.exportText(settings.customDomains)

    fun clearNotice() {
        notice = null
    }

    fun showNotice(text: String) {
        notice = text
    }

    fun previewDiagnostics(): String {
        val payload = app.diagnosticsReporter.buildPayload(settings, repository.current.version.toString())
        diagnosticsPreview = payload
        return payload
    }

    fun enableDiagnostics(sendNow: Boolean) {
        viewModelScope.launch {
            prefs.setDiagnosticsEnabled(true)
            app.diagnosticsBuffer.enabled = true
            if (sendNow) sendDiagnostics()
            setDiagnosticsMessage("已开启，本地只保留最近 256 KB 技术日志", problem = false)
        }
    }

    fun disableDiagnostics() {
        viewModelScope.launch {
            prefs.setDiagnosticsEnabled(false)
            app.diagnosticsBuffer.enabled = false
            app.diagnosticsBuffer.clear()
            setDiagnosticsMessage("已关闭，本地缓冲已清空", problem = false)
        }
    }

    fun setDiagnosticsIncludeModel(include: Boolean) {
        viewModelScope.launch { prefs.setDiagnosticsIncludeModel(include) }
    }

    private fun setDiagnosticsMessage(text: String, problem: Boolean) {
        diagnosticsMessage = text
        diagnosticsMessageIsProblem = problem
    }

    fun sendDiagnostics() {
        if (diagnosticsSending) return
        if (!settings.diagnosticsEnabled) {
            setDiagnosticsMessage("请先打开上报开关", problem = true)
            return
        }
        diagnosticsSending = true
        diagnosticsMessage = null
        viewModelScope.launch {
            val payload = app.diagnosticsReporter.buildPayload(settings, repository.current.version.toString())
            when (val result = app.diagnosticsReporter.send(payload)) {
                SendResult.Success -> {
                    app.diagnosticsBuffer.clear()
                    diagnosticsPreview = null
                    setDiagnosticsMessage("已发送（不含域名与 IP）", problem = false)
                }

                is SendResult.RateLimited -> {
                    // 限速不算成功：保留缓冲，也不自动重试，免得继续占用配额
                    setDiagnosticsMessage("未发送：${RateLimit.message(result.retryAfterSeconds)}", problem = true)
                }

                is SendResult.Failed -> setDiagnosticsMessage("发送失败：${result.reason}", problem = true)
            }
            diagnosticsSending = false
        }
    }

    fun resetInstallId() {
        viewModelScope.launch {
            prefs.setInstallId(UUID.randomUUID().toString())
            setDiagnosticsMessage("匿名 ID 已重置", problem = false)
        }
    }

    fun diagnosticsBufferSize(): Long = app.diagnosticsBuffer.sizeBytes()

    /** 从手机侧直接打一次 DoH，用户可据此区分「端点坏了」和「本机网络坏了」。 */
    fun testDohEndpoint() {
        testEndpoint(settings.effectiveDohEndpoint(), providerId = settings.dnsProvider, persist = true)
    }

    /** 每个托管服务器各自的测速结果（只在内存里，重启 App 清空）。 */
    var providerProbes by mutableStateOf<Map<String, DohTestResult>>(emptyMap())
        private set

    /** 「托管服务器」页：选一个来源，立即切 DNS；正在防护时重建隧道，并顺手测一次速。 */
    fun selectDnsProvider(id: String) {
        if (settings.dnsProvider == id) {
            probeProvider(id)
            return
        }
        viewModelScope.launch {
            prefs.setDnsProvider(id)
            val provider = DnsProviders.byId(id)
            val endpoint = DnsProviders.effectiveEndpoint(id, settings.dohEndpoint)
            val rebuilt = restartIfRunning(endpoint = endpoint)
            notice = when {
                provider.kind == org.tuxai.shield.data.DnsProviderKind.CUSTOM && rebuilt ->
                    "已切到自建：隧道已按当前「DoH 端点」重建，要改地址去设置页"
                provider.kind == org.tuxai.shield.data.DnsProviderKind.CUSTOM ->
                    "已切到自建：先在设置页填好「DoH 端点」，再开防护"
                rebuilt -> "已切到「${provider.title}」，隧道已重建（网络闪断一下）"
                else -> "已切到「${provider.title}」，开防护后生效"
            }
        }
    }

    /** 只测某一个托管服务器，不动当前选择。 */
    fun probeProvider(id: String) {
        val provider = DnsProviders.byId(id)
        val endpoint = if (provider.kind == org.tuxai.shield.data.DnsProviderKind.CUSTOM) {
            settings.dohEndpoint
        } else {
            provider.endpoint
        }
        testEndpoint(endpoint, providerId = id, persist = id == settings.dnsProvider)
    }

    /** 一次性测速：persist=true 时把结果写进「最近测速」，设置页和首页读它。 */
    private fun testEndpoint(endpoint: String, providerId: String, persist: Boolean) {
        if (testingDoh) return
        if (!endpoint.startsWith("https://", ignoreCase = true)) {
            val failed = DohTestResult(false, "端点必须是 https:// 地址")
            if (persist) dohTestResult = failed
            providerProbes = providerProbes + (providerId to failed)
            return
        }
        testingDoh = true
        if (persist) dohTestResult = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val query = DnsWire.buildQuery(
                    name = "example.com",
                    type = DnsWire.TYPE_A,
                    id = (System.currentTimeMillis() and 0xFFFF).toInt(),
                )
                when (val outcome = DohClient.queryForLatency(endpoint, query)) {
                    is DohOutcome.Ok -> {
                        val valid = DnsWire.isValidResponse(query, outcome.body)
                        if (persist) {
                            app.prefs.setLastDohResult(valid, if (valid) outcome.elapsedMs else null,
                                if (valid) null else "响应不是合法 DNS 应答")
                        }
                        if (valid) {
                            DohTestResult(true, "端点可用，往返 ${outcome.elapsedMs}ms")
                        } else {
                            DohTestResult(false, "响应无效：不是合法 DNS 应答")
                        }
                    }

                    is DohOutcome.Failed -> {
                        if (persist) app.prefs.setLastDohResult(false, null, outcome.reason)
                        DohTestResult(false, "测速失败：${outcome.reason}")
                    }
                }
            }
            providerProbes = providerProbes + (providerId to result)
            if (persist) dohTestResult = result
            testingDoh = false
        }
    }
}
