package org.tuxai.shield.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.tuxai.shield.ShieldViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppWhitelistScreen(viewModel: ShieldViewModel, onBack: () -> Unit) {
    val excluded = viewModel.settings.excludedPackages
    val apps = viewModel.installedApps
    LaunchedEffect(Unit) { viewModel.loadInstalledApps() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("必要 App 白名单") },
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
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("被排除的 App 不受本防护保护", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "勾选后，该 App 的 DNS 查询不再经过本应用：它仍会按系统原始 DNS 解析，" +
                                "仍然可以上报数据，名单也拦不住它。这是「不误伤」的代价，不是隐私增强。",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "默认留空。只有当某个 App 因为防护确实无法正常工作（登录、推送、更新失败）时，才把它排除。",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "已排除 ${excluded.size} 个 App",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (excluded.isNotEmpty()) {
                        TextButton(onClick = viewModel::clearExcludedApps) { Text("全部恢复防护") }
                    }
                }
            }

            if (apps == null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(" 正在读取已安装应用…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else if (apps.isEmpty()) {
                item {
                    Text(
                        "没有可显示的桌面应用。本机可能没有启动器图标，或系统限制了应用可见性；" +
                            "本应用不申请「读取全部应用」权限，所以这不是错误。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(apps, key = { it.packageName }) { app ->
                    AppRow(
                        label = app.label,
                        packageName = app.packageName,
                        checked = app.packageName in excluded,
                        onCheckedChange = { viewModel.setAppExcluded(app.packageName, it) },
                    )
                }
            }

            item {
                Text(
                    "读取范围：只有带启动图标的桌面应用，仅在本页展示，不落盘、不上传；" +
                        "真正保存的只有你勾选的包名（本机）。改动会重建防护隧道，网络会闪断一下。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun AppRow(
    label: String,
    packageName: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (checked) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                Text(
                    packageName,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
