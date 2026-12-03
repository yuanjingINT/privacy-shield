package org.tuxai.shield.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.ui.unit.dp
import org.tuxai.shield.ShieldViewModel
import org.tuxai.shield.data.Feedback
import org.tuxai.shield.data.ProtectionTier

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: ShieldViewModel,
    onBack: () -> Unit,
    onOpenAdb: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenBlocklist: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAppWhitelist: () -> Unit,
) {
    val settings = viewModel.settings
    val info = viewModel.blocklistInfo

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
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
            item { SectionTitle("防护等级") }
            items(ProtectionTier.entries) { tier ->
                TierCard(tier = tier, selected = settings.tier == tier, onClick = { viewModel.selectTier(tier) })
            }

            item { SectionTitle("加密 DNS 端点（中级 / 最终）") }
            item {
                EndpointEditor(
                    value = settings.dohEndpoint,
                    label = "DoH 端点",
                    onSave = viewModel::saveDohEndpoint,
                )
            }

            item { SectionTitle("拦截名单") }
            item {
                Text(
                    "本机累计拦截 ${settings.blockedTotal} 次（只有计数，不含域名；关掉防护时结算，异常退出可能少记）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                Text(
                    text = "共 ${info.totalCount} 条：拦截 ${info.blockCount} · 官方放行 ${info.allowCount} · ${info.source} · ${formatTime(info.updatedAtMillis)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                EndpointEditor(
                    value = settings.blocklistUrl,
                    label = "名单地址",
                    onSave = viewModel::saveBlocklistUrl,
                )
            }
            item {
                SettingsRow(
                    title = "查看名单与理由",
                    subtitle = "按厂商分组，每条写明为什么拦",
                    onClick = onOpenBlocklist,
                )
            }
            item {
                Button(onClick = viewModel::refreshBlocklist, enabled = !viewModel.refreshing) {
                    if (viewModel.refreshing) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(8.dp))
                    }
                    Text("立即更新名单")
                }
            }

            item { SectionTitle("连接自检") }
            item {
                Button(onClick = viewModel::testDohEndpoint, enabled = !viewModel.testingDoh) {
                    if (viewModel.testingDoh) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(8.dp))
                    }
                    Text("测试 DoH 端点")
                }
            }
            item {
                val doh = viewModel.settings
                if (doh.dohCheckedAt > 0L) {
                    val text = if (doh.lastDohOk == true) {
                        "最近测速：${doh.lastDohMs ?: 0} ms（${formatTime(doh.dohCheckedAt)}）"
                    } else {
                        "最近测速失败：${doh.dohError.ifBlank { "未知原因" }}（${formatTime(doh.dohCheckedAt)}）"
                    }
                    Text(
                        text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (doh.lastDohOk == true) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
            }
            item {
                viewModel.dohTestResult?.let { result ->
                    Text(
                        text = result.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (result.ok) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
            }

            item { SectionTitle("必要 App 白名单") }
            item {
                SettingsRow(
                    title = "被排除的 App（${settings.excludedPackages.size} 个）",
                    subtitle = "默认空。被排除的 App 不受本防护保护，仍可上报",
                    onClick = onOpenAppWhitelist,
                )
            }

            item { SectionTitle("无线 ADB") }
            item {
                SettingsRow(
                    title = "停用预装组件",
                    subtitle = "Phase 3 · 配对步骤与不可逆操作",
                    onClick = onOpenAdb,
                )
            }

            item { SectionTitle("版本与更新") }
            item {
                SettingsRow(
                    title = "检查更新（当前 v${appVersion()}）",
                    subtitle = if (viewModel.checkingUpdate) "检查中…" else "最多 24 小时自动查一次；安装由系统确认",
                    onClick = { viewModel.checkForUpdate(force = true) },
                )
            }
            item { SectionTitle("反馈") }
            item { FeedbackRow(viewModel) }

            item { SectionTitle("其他") }
            item {
                SettingsRow(
                    title = "诊断与上报",
                    subtitle = "自愿开启、默认关闭；发送前先看内容",
                    onClick = onOpenDiagnostics,
                )
            }
            item {
                SettingsRow(
                    title = "隐私协议",
                    subtitle = "采集什么、kr22 看到什么、保留多久",
                    onClick = onOpenPrivacy,
                )
            }
            item {
                Text(
                    text = "版本 ${appVersion()} · MIT 开源 · org.tuxai.shield",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
    }

}

@Composable
private fun FeedbackRow(viewModel: ShieldViewModel) {
    val context = LocalContext.current
    val settings = viewModel.settings
    val info = viewModel.blocklistInfo
    val tierName = stringResource(settings.tier.titleRes)
    val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "未知机型" }
    val version = appVersion()
    val android = "Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）"
    val listVersion = info.versionLabel.ifBlank { "内置" }

    fun compose(): Pair<String, String> =
        Feedback.subject(version, model) to
            Feedback.body(version, model, android, tierName, listVersion)

    fun copyToClipboard(body: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(
            ClipData.newPlainText("隐私防护反馈", "收件人：${Feedback.EMAIL}\n\n$body"),
        )
        viewModel.showNotice("没找到邮件客户端，已复制反馈内容 → 粘到任意渠道发给 ${Feedback.EMAIL}")
    }

    Column(Modifier.fillMaxWidth()) {
        SettingsRow(
            title = "反馈问题",
            subtitle = "用系统邮件发到 ${Feedback.EMAIL}；正文可删改，不含查询域名与 IP",
            onClick = {
                val (subject, body) = compose()
                val intent = Feedback.intentOrNull(context.packageManager, subject, body)
                val opened = intent != null && runCatching { context.startActivity(intent) }.isSuccess
                if (!opened) copyToClipboard(body)
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { copyToClipboard(compose().second) }) {
                Text("复制反馈内容")
            }
        }
    }
}

@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    return runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "unknown"
}

@Composable
private fun EndpointEditor(value: String, label: String, onSave: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { onSave(text) }) { Text("保存") }
        }
    }
}
