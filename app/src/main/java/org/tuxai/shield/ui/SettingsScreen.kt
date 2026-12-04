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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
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
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.tuxai.shield.ShieldViewModel
import org.tuxai.shield.data.Feedback
import org.tuxai.shield.data.ImeCheck
import org.tuxai.shield.data.DnsProviders
import org.tuxai.shield.data.ProtectionTier
import org.tuxai.shield.data.StrictMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: ShieldViewModel,
    onBack: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenAdb: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenBlocklist: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAppWhitelist: () -> Unit,
    onOpenCustomBlocklist: () -> Unit,
    onOpenBlockLog: () -> Unit,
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

            item { SectionTitle("解析来源（中级 / 终极）") }
            item {
                SettingsRow(
                    title = "托管服务器",
                    subtitle = "当前：${DnsProviders.byId(settings.dnsProvider).title} · 我们的服务器 / 公共 DNS 兜底 / 自建",
                    onClick = onOpenServers,
                )
            }
            item {
                EndpointEditor(
                    value = settings.dohEndpoint,
                    label = "自建 DoH 端点",
                    onSave = viewModel::saveDohEndpoint,
                )
            }
            item {
                Text(
                    "这个地址只在「托管服务器 → 自建」被选中时生效。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item { SectionTitle("严格模式（实验性）") }
            item { StrictModeCard(viewModel) }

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
                SettingsRow(
                    title = "自定义屏蔽（${settings.customDomains.size} 条）",
                    subtitle = "只在本机生效、不上传；内置放行优先，最多 500 条",
                    onClick = onOpenCustomBlocklist,
                )
            }
            item {
                SettingsRow(
                    title = "拦截日志（最近 ${viewModel.blockEvents.size} 条）",
                    subtitle = "只记被拦的域名；内存 200 条，重启清空，不上传、不导出",
                    onClick = onOpenBlockLog,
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

            item { SectionTitle("输入法检查") }
            item { ImeCheckCard(viewModel) }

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
                    subtitle = "采集什么、服务器看到什么、保留多久",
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
private fun StrictModeCard(viewModel: ShieldViewModel) {
    val enabled = viewModel.settings.strictMode
    var showDialog by remember { mutableStateOf(false) }
    SettingsSwitchRow(
        title = "拦掉 App 自带的 HTTPDNS",
        subtitle = if (enabled) {
            "已开启：B 站、美团、YY、阿里系的 App 内 DNS 被拦，强制回落到系统 DNS，我们的名单才拦得住。代价：个别 App 首屏可能变慢或报错"
        } else {
            "默认关闭。App 用自己的 DNS 解析时，本应用的名单拦不到；打开后强制回落，但个别 App 可能变慢或报错"
        },
        checked = enabled,
        onCheckedChange = { want ->
            if (want) showDialog = true else viewModel.setStrictMode(false)
        },
    )
    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("打开严格模式？") },
            text = {
                Text(
                    "会拦掉这 ${StrictMode.domains.size} 个 App 自带的 DNS 端点：\n" +
                        StrictMode.domains.joinToString("\n") + "\n\n" +
                        "为什么有效：这些 App 平时绕开系统 DNS 自己解析，我们的名单就拦不到；拦掉端点后它会回落到系统 DNS。\n\n" +
                        "代价：没有回落逻辑的 App 可能首屏变慢，极少数可能报错。微信支付与系统服务不受影响（微信、Apple 的 DNS 端点不在拦截范围内）。\n\n" +
                        "随时可以在设置里再关掉。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDialog = false
                    viewModel.setStrictMode(true)
                }) { Text("打开") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun ImeCheckCard(viewModel: ShieldViewModel) {
    val context = LocalContext.current
    val current = remember {
        runCatching { ImeCheck.read(context) }.getOrNull()
    }
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (current?.riskyVendor != null) colors.errorContainer.copy(alpha = 0.55f) else colors.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (current == null) {
                Text("读不到当前输入法，可能被系统限制。", style = MaterialTheme.typography.bodySmall)
                return@Column
            }
            Text(
                "当前输入法：${current.riskyVendor ?: current.packageName}",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                current.packageName,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            if (current.riskyVendor != null) {
                Text(
                    "怎么办，按有效顺序：① 优先选「离线 / 基础 / 单机模式」的输入法（实测零流量的有讯飞基础输入、微信输入法单机模式）；" +
                        "② 其次到系统设置里关掉这个输入法的联网权限（关掉后本地打字正常，只是云输入、词库同步、语音消失）；" +
                        "③ 最后才是靠本应用拦域名。",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "为什么把拦域名放最后：拦不全。输入法可以直连 IP 或走自己的 DoH；实测即使标称「不联网」的基础模式，" +
                        "搜狗、豆包仍会连自家服务器，搜狗完整模式 2 分钟能发出几十万字节。装上本应用不等于安全，这一步要你自己动手。",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }) { Text("输入法设置") }
                    TextButton(onClick = {
                        runCatching {
                            val uri = Uri.fromParts("package", current.packageName, null)
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }) { Text("该应用设置（关联网）") }
                }
            } else {
                Text("没命中已知会联网的输入法；本页只提示，不修改任何设置。", style = MaterialTheme.typography.bodySmall)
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
            ClipData.newPlainText("式遏反馈", "收件人：${Feedback.EMAIL}\n\n$body"),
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
