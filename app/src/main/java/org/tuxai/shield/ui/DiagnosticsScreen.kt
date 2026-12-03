package org.tuxai.shield.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.tuxai.shield.ShieldViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(viewModel: ShieldViewModel, onBack: () -> Unit) {
    val settings = viewModel.settings
    var showPreview by remember { mutableStateOf(false) }
    var previewText by remember { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("诊断与上报") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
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
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = colors.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("默认关闭，只看技术错误", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "打开后会发送：App 版本、Android 版本、机型（可关）、当前档位、名单版本、" +
                            "DoH 成功与耗时、错误堆栈（最多 8 KB）、随机匿名 ID。\n" +
                            "绝不发送：查询域名、IP、账号、应用列表或任何内容。服务器落盘前去掉来源 IP，保留 30 天。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("允许发送诊断报告", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (settings.diagnosticsEnabled) "已开启，发送前仍会给你看内容" else "关闭中，本地不记录技术日志",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.diagnosticsEnabled,
                    onCheckedChange = { checked ->
                        if (checked) {
                            previewText = viewModel.previewDiagnostics()
                            showPreview = true
                        } else {
                            viewModel.disableDiagnostics()
                        }
                    },
                )
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("报告里包含机型", style = MaterialTheme.typography.titleMedium)
                    Text("关掉也能定位大部分问题", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Switch(
                    checked = settings.diagnosticsIncludeModel,
                    enabled = settings.diagnosticsEnabled,
                    onCheckedChange = viewModel::setDiagnosticsIncludeModel,
                )
            }

            Text(
                "本地缓冲：${viewModel.diagnosticsBufferSize() / 1024} KB / 256 KB（只存技术事件，关闭开关即清空）",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )

            Button(
                onClick = viewModel::sendDiagnostics,
                enabled = settings.diagnosticsEnabled && !viewModel.diagnosticsSending,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (viewModel.diagnosticsSending) "发送中…" else "立即发送一次")
            }
            TextButton(onClick = viewModel::resetInstallId, modifier = Modifier.fillMaxWidth()) {
                Text("重置匿名 ID")
            }
            viewModel.diagnosticsMessage?.let { message ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (viewModel.diagnosticsMessageIsProblem) colors.error else colors.primary,
                )
            }

            Surface(
                shape = MaterialTheme.shapes.large,
                color = colors.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("众包上报自定义域名（默认关）", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "只上报你自己添加的自定义屏蔽域名，每次最多 100 条、去重。" +
                            "不发时间、不发次数、不发任何没被拦的查询，也不发你的浏览记录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        "每次发送前都会给你看清单，可以逐条取消。服务器按域名聚合，人工核验后才可能进官方名单；" +
                            "关掉开关就停止上报。",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("允许众包上报", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (settings.crowdReportEnabled) "已开启，发送前仍会给你看清单" else "关闭中，不会发送任何域名",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = settings.crowdReportEnabled,
                    onCheckedChange = viewModel::setCrowdReportEnabled,
                )
            }

            Button(
                onClick = viewModel::openCrowdPreview,
                enabled = settings.crowdReportEnabled && !viewModel.crowdSending,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (viewModel.crowdSending) "发送中…" else "立即上报自定义域名")
            }
            viewModel.crowdMessage?.let { message ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }

    if (viewModel.crowdPreviewVisible) {
        AlertDialog(
            onDismissRequest = viewModel::dismissCrowdPreview,
            title = { Text("这次会上报这些域名") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "已选 ${viewModel.crowdSelected.size} / ${viewModel.crowdPreviewDomains.size} 条。" +
                            "只发送勾选的域名，外加 App 版本等校验字段；不带时间戳、次数或查询记录。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row {
                        TextButton(onClick = { viewModel.setAllCrowdSelected(true) }) { Text("全选") }
                        TextButton(onClick = { viewModel.setAllCrowdSelected(false) }) { Text("全不选") }
                    }
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(viewModel.crowdPreviewDomains) { domain ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = domain in viewModel.crowdSelected,
                                    onCheckedChange = { viewModel.toggleCrowdDomain(domain) },
                                )
                                Text(
                                    domain,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                    viewModel.crowdMessage?.let { message ->
                        Text(message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::sendCrowdReport,
                    enabled = !viewModel.crowdSending && viewModel.crowdSelected.isNotEmpty(),
                ) { Text(if (viewModel.crowdSending) "发送中…" else "发送这 ${viewModel.crowdSelected.size} 条") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissCrowdPreview, enabled = !viewModel.crowdSending) {
                    Text("关闭")
                }
            },
        )
    }

    if (showPreview) {
        AlertDialog(
            onDismissRequest = { showPreview = false },
            title = { Text("这次会发送这些") },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        previewText,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showPreview = false
                    viewModel.enableDiagnostics(sendNow = true)
                }) { Text("同意并开启") }
            },
            dismissButton = {
                TextButton(onClick = { showPreview = false }) { Text("取消") }
            },
        )
    }
}
