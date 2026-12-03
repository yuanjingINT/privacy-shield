package org.tuxai.shield

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tuxai.shield.data.BlocklistRepository
import org.tuxai.shield.data.FunctionalImpacts
import org.tuxai.shield.data.ProtectionTier
import org.tuxai.shield.data.RefreshOutcome
import org.tuxai.shield.data.ShieldPreferences
import org.tuxai.shield.data.ShieldSettings
import org.tuxai.shield.vpn.DnsWire
import org.tuxai.shield.vpn.DohClient
import org.tuxai.shield.vpn.ProtectionState
import org.tuxai.shield.vpn.VpnController
import org.tuxai.shield.vpn.VpnState

data class BlocklistInfo(
    val count: Int = 0,
    val version: Int = 0,
    val updatedAtMillis: Long = 0L,
    val source: String = "",
)

data class DohTestResult(val ok: Boolean, val message: String)

class ShieldViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ShieldApp
    private val prefs: ShieldPreferences = app.prefs
    private val repository: BlocklistRepository = app.repository

    var settings by mutableStateOf(ShieldSettings())
        private set

    var blocklistInfo by mutableStateOf(BlocklistInfo())
        private set

    /** 当前名单会伤及的功能，首页展示。 */
    var functionalImpacts by mutableStateOf<List<String>>(emptyList())
        private set

    var refreshing by mutableStateOf(false)
        private set

    var notice by mutableStateOf<String?>(null)
        private set

    var testingDoh by mutableStateOf(false)
        private set

    var dohTestResult by mutableStateOf<DohTestResult?>(null)
        private set

    init {
        viewModelScope.launch {
            prefs.settings.collect { settings = it }
        }
        publishBlocklistInfo()
        viewModelScope.launch {
            val outcome = runCatching { repository.refreshIfStale() }.getOrNull()
            if (outcome is RefreshOutcome.Updated) publishBlocklistInfo()
        }
    }

    private fun publishBlocklistInfo() {
        val list = repository.current
        blocklistInfo = BlocklistInfo(
            count = list.size,
            version = list.version,
            updatedAtMillis = list.updatedAtMillis,
            source = repository.source.label,
        )
        functionalImpacts = FunctionalImpacts.collect(repository.current)
    }

    fun selectTier(tier: ProtectionTier) {
        viewModelScope.launch {
            prefs.setTier(tier)
            if (VpnState.state.value is ProtectionState.Running) {
                VpnController.start(getApplication(), tier, settings.dohEndpoint)
            }
        }
    }

    fun startProtection() {
        VpnController.start(getApplication(), settings.tier, settings.dohEndpoint)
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
            notice = "DoH 端点已保存，切换档位后生效"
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
                    notice = "名单已更新：${outcome.blocklist.size} 个域名"
                }

                is RefreshOutcome.Failed -> notice = "更新失败：${outcome.reason}"
                RefreshOutcome.Skipped -> notice = "名单已是最新"
            }
            refreshing = false
        }
    }

    fun clearNotice() {
        notice = null
    }

    /** 从手机侧直接打一次 DoH，用户可据此区分「端点坏了」和「本机网络坏了」。 */
    fun testDohEndpoint() {
        if (testingDoh) return
        val endpoint = settings.dohEndpoint
        if (!endpoint.startsWith("https://", ignoreCase = true)) {
            dohTestResult = DohTestResult(false, "端点必须是 https:// 地址")
            return
        }
        testingDoh = true
        dohTestResult = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val query = DnsWire.buildQuery(
                    name = "example.com",
                    type = DnsWire.TYPE_A,
                    id = (System.currentTimeMillis() and 0xFFFF).toInt(),
                )
                val started = System.nanoTime()
                val response = DohClient.query(endpoint, query, 10_000)
                val elapsedMs = (System.nanoTime() - started) / 1_000_000
                when {
                    response == null ->
                        DohTestResult(false, "无法连接或无响应：检查 dns.tuxai.org 解析与证书")

                    !DnsWire.isValidResponse(query, response) ->
                        DohTestResult(false, "响应无效：不是合法 DNS 应答")

                    else -> DohTestResult(true, "端点可用，往返 ${elapsedMs}ms")
                }
            }
            dohTestResult = result
            testingDoh = false
        }
    }
}
