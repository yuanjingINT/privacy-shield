package org.tuxai.shield.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.tuxai.shield.DohTestResult
import org.tuxai.shield.ShieldViewModel
import org.tuxai.shield.data.DnsProvider
import org.tuxai.shield.data.DnsProviderKind
import org.tuxai.shield.data.DnsProviders
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 「托管服务器」：解析走谁。
 *
 * 三组：我们的服务器（默认）、公共加密 DNS（兜底）、自建（复用设置页的端点字段）。
 * 选中即切换：正在防护时会重建隧道，网络闪断一下；公共 DNS 的隐私代价必须写在同一张卡片里，
 * 不让人误以为它们和我们的服务器是等价选项。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerScreen(
    viewModel: ShieldViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val settings = viewModel.settings
    val selectedId = settings.dnsProvider
    val probes = viewModel.providerProbes

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("托管服务器") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "中级 / 终极防护会把整机 DNS 交给这里选的服务器解析。三组不是等价的：我们的服务器带签名名单兜底、按你的大致地区解析；公共 DNS 只适合在我们的服务器连不上时顶一下。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item { SectionTitle("我们的服务器") }
            item {
                ProviderCard(
                    provider = DnsProviders.OURS,
                    selected = selectedId == DnsProviders.OURS.id,
                    probe = probes[DnsProviders.OURS.id],
                    savedProbe = savedProbeText(viewModel),
                    onClick = { viewModel.selectDnsProvider(DnsProviders.OURS.id) },
                    onProbe = { viewModel.probeProvider(DnsProviders.OURS.id) },
                )
            }

            item { SectionTitle("公共加密 DNS（只作兜底）") }
            items(DnsProviders.PUBLIC) { provider ->
                ProviderCard(
                    provider = provider,
                    selected = selectedId == provider.id,
                    probe = probes[provider.id],
                    savedProbe = null,
                    onClick = { viewModel.selectDnsProvider(provider.id) },
                    onProbe = { viewModel.probeProvider(provider.id) },
                )
            }

            item { SectionTitle("自建") }
            item {
                ProviderCard(
                    provider = DnsProviders.CUSTOM,
                    selected = selectedId == DnsProviders.CUSTOM.id,
                    probe = probes[DnsProviders.CUSTOM.id],
                    savedProbe = null,
                    onClick = { viewModel.selectDnsProvider(DnsProviders.CUSTOM.id) },
                    onProbe = { viewModel.probeProvider(DnsProviders.CUSTOM.id) },
                )
            }
            item {
                Text(
                    "自建的地址不在这里填：用设置页那个「自建 DoH 端点」字段，保存后如果当前选的是自建，隧道会按新地址重建。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                TextButton(onClick = onOpenSettings) { Text("去设置填自建端点 →") }
            }

            item {
                Text(
                    "换到公共 DNS 或自建后，本机的拦截名单照样生效（拦掉的域名不会发出去），但服务器侧那份大名单不再参与——115 个域名族和 Hagezi 约 17 万条兜底都失效，拦截能力退回到 App 内置的这一份。名单签名热更新与按地区解析也会换成对方的行为。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 我们的服务器：显示最近一次测速（跨重启保留），没测过就提示。 */
private fun savedProbeText(viewModel: ShieldViewModel): String {
    val settings = viewModel.settings
    if (settings.dohCheckedAt <= 0L) return "还没测过速"
    val stamp = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
        .format(Date(settings.dohCheckedAt))
    return when {
        settings.lastDohOk == true && settings.lastDohMs != null -> "上次测速 ${settings.lastDohMs} ms（$stamp）"
        settings.lastDohOk == false && settings.dohError.isNotBlank() -> "上次失败：${settings.dohError}（$stamp）"
        else -> "上次测速结果未知（$stamp）"
    }
}

@Composable
private fun ProviderCard(
    provider: DnsProvider,
    selected: Boolean,
    probe: DohTestResult?,
    savedProbe: String?,
    onClick: () -> Unit,
    onProbe: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected, onClick = onClick)
                Column(Modifier.weight(1f)) {
                    Text(provider.title, style = MaterialTheme.typography.titleMedium)
                    if (provider.endpoint.isNotBlank()) {
                        Text(
                            provider.endpoint,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(onClick = onProbe) { Text("测速") }
            }
            Text(
                provider.summary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 40.dp, top = 2.dp),
            )
            val probeText = probeText(probe, savedProbe)
            if (probeText != null) {
                Text(
                    probeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 40.dp, top = 4.dp),
                )
            }
            if (provider.kind == DnsProviderKind.PUBLIC) {
                Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 40.dp, top = 8.dp),
                ) {
                    Text(
                        "隐私代价：${provider.privacyNote}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            } else if (provider.kind == DnsProviderKind.OURS) {
                Text(
                    provider.privacyNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 40.dp, top = 8.dp),
                )
            }
        }
    }
}

private fun probeText(probe: DohTestResult?, savedProbe: String?): String? = when {
    probe != null -> probe.message
    savedProbe != null -> savedProbe
    else -> null
}
