package org.tuxai.shield.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.tuxai.shield.ShieldViewModel
import org.tuxai.shield.data.FunctionalImpacts
import org.tuxai.shield.data.ProtectionTier
import org.tuxai.shield.vpn.ProtectionState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: ProtectionState,
    activeTier: ProtectionTier,
    blockedCount: Long,
    upstreamProblem: String?,
    viewModel: ShieldViewModel,
    onToggle: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPrivacy: () -> Unit,
) {
    val running = state is ProtectionState.Running
    val busy = state is ProtectionState.Preparing
    val statusText = when (state) {
        ProtectionState.Off -> "防护未开启"
        ProtectionState.Preparing -> "正在启动…"
        is ProtectionState.Running -> stringResource(state.tier.titleRes) + "运行中"
        is ProtectionState.Failed -> state.message
    }
    val info = viewModel.blocklistInfo

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("隐私防护") },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "设置")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))
            StatusPill(statusText, running)
            if (upstreamProblem != null) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(upstreamProblem, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onOpenSettings) {
                            Text("打开设置做端点自检")
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            BigShieldButton(active = running, busy = busy, onClick = onToggle)
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (running) "本次已拦截 $blockedCount 次查询" else "点一下开启防护",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (running) {
                Text(
                    text = "本次 = 这次开启防护以来，实时计数；关掉防护或 App 被重启会归零" +
                        totalBlockedSuffix(viewModel.settings.blockedTotal),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (running && viewModel.functionalImpacts.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                ImpactCard(viewModel.functionalImpacts)
            }
            Spacer(Modifier.height(28.dp))
            Text(
                text = "防护等级",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ProtectionTier.entries.forEach { tier ->
                    TierCard(
                        tier = tier,
                        selected = activeTier == tier,
                        onClick = { viewModel.selectTier(tier) },
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = "名单共 ${info.totalCount} 条（拦 ${info.blockCount} · 放行 ${info.allowCount}）· ${info.source} · ${formatTime(info.updatedAtMillis)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = onOpenPrivacy) {
                Text("隐私协议 · 采集什么、kr22 看到什么")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun totalBlockedSuffix(total: Long): String =
    if (total > 0L) "（本机累计 $total 次，仅存本机；异常退出可能少记）" else ""

@Composable
private fun ImpactCard(impacts: List<FunctionalImpacts.Group>) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("这档会关掉什么", style = MaterialTheme.typography.titleSmall)
            impacts.forEach { group ->
                if (group.title != null) {
                    Text(group.title, style = MaterialTheme.typography.labelLarge)
                }
                group.items.forEach { impact ->
                    Text("· $impact", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(
                "这些是换取拦截的代价，不是故障。只影响对应功能，开机、安装应用、登录和推送不受影响。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}
