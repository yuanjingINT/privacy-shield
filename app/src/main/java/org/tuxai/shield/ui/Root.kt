package org.tuxai.shield.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.sp
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.tuxai.shield.ShieldViewModel
import org.tuxai.shield.vpn.ProtectionState
import org.tuxai.shield.vpn.VpnState

private enum class Route { Home, Settings, Privacy, Adb, Diagnostics, Blocklist, AppWhitelist, CustomBlocklist, BlockLog, Servers }

@Composable
fun ShieldRoot(viewModel: ShieldViewModel, onToggle: () -> Unit) {
    val state by VpnState.state.collectAsStateWithLifecycle()
    val blocked by VpnState.blocked.collectAsStateWithLifecycle()
    val upstreamProblem by VpnState.upstreamProblem.collectAsStateWithLifecycle()
    var routeName by rememberSaveable { mutableStateOf(Route.Home.name) }
    val route = Route.valueOf(routeName)
    BackHandler(enabled = route != Route.Home) { routeName = Route.Home.name }

    val snackbar = remember { SnackbarHostState() }
    val notice = viewModel.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(notice)
            viewModel.clearNotice()
        }
    }

    Box(Modifier.fillMaxSize()) {
        when (route) {
            Route.Home -> {
                val activeTier = (state as? ProtectionState.Running)?.tier ?: viewModel.settings.tier
                HomeScreen(
                    state = state,
                    activeTier = activeTier,
                    blockedCount = blocked,
                    upstreamProblem = upstreamProblem,
                    viewModel = viewModel,
                    onToggle = onToggle,
                    onOpenSettings = { routeName = Route.Settings.name },
                    onOpenPrivacy = { routeName = Route.Privacy.name },
                )
            }

            Route.Settings -> SettingsScreen(
                viewModel = viewModel,
                onBack = { routeName = Route.Home.name },
                onOpenAdb = { routeName = Route.Adb.name },
                onOpenDiagnostics = { routeName = Route.Diagnostics.name },
                onOpenBlocklist = { routeName = Route.Blocklist.name },
                onOpenAppWhitelist = { routeName = Route.AppWhitelist.name },
                onOpenCustomBlocklist = { routeName = Route.CustomBlocklist.name },
                onOpenBlockLog = { routeName = Route.BlockLog.name },
                onOpenPrivacy = { routeName = Route.Privacy.name },
                onOpenServers = { routeName = Route.Servers.name },
            )

            Route.Privacy -> PrivacyScreen(onBack = { routeName = Route.Home.name })
            Route.Servers -> ServerScreen(
                viewModel = viewModel,
                onBack = { routeName = Route.Home.name },
                onOpenSettings = { routeName = Route.Settings.name },
            )

            Route.Adb -> AdbScreen(onBack = { routeName = Route.Settings.name })
            Route.Diagnostics -> DiagnosticsScreen(
                viewModel = viewModel,
                onBack = { routeName = Route.Settings.name },
            )
            Route.Blocklist -> BlocklistScreen(
                viewModel = viewModel,
                onBack = { routeName = Route.Settings.name },
            )
            Route.AppWhitelist -> AppWhitelistScreen(
                viewModel = viewModel,
                onBack = { routeName = Route.Settings.name },
            )
            Route.CustomBlocklist -> CustomBlocklistScreen(
                viewModel = viewModel,
                onBack = { routeName = Route.Settings.name },
            )
            Route.BlockLog -> BlockLogScreen(
                viewModel = viewModel,
                onBack = { routeName = Route.Settings.name },
            )
        }
        UpdateDialog(viewModel)
        UpdateOfflineDialog(viewModel)
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }
}

/** 清单全源都失败：给磁力兜底，而不是只留一行红字。 */
@Composable
private fun UpdateOfflineDialog(viewModel: ShieldViewModel) {
    if (!viewModel.updateOfflineVisible) return
    val magnet = viewModel.updateOfflineMagnet
    AlertDialog(
        onDismissRequest = viewModel::dismissUpdateOffline,
        title = { Text("更新源都连不上") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "原因：${viewModel.updateOfflineReason}。主源和镜像都试过了，可能被墙或断网。",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (magnet != null) {
                    Text(
                        "本机记着上次清单里的种子链接，可以复制到已装的 BT 客户端下载，下完手动安装（sha256 校验照旧）。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        magnet.take(90) + "…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "本机还没有可用种子信息：得先成功检查一次更新，之后被墙时才有磁力兜底。可以稍后重试，或去 GitHub 发布页手动下载。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            if (magnet != null) {
                TextButton(onClick = viewModel::copyOfflineMagnet) { Text("复制磁力链接") }
            } else {
                TextButton(onClick = viewModel::dismissUpdateOffline) { Text("知道了") }
            }
        },
        dismissButton = {
            if (magnet != null) {
                TextButton(onClick = viewModel::dismissUpdateOffline) { Text("关闭") }
            }
        },
    )
}

@Composable
private fun UpdateDialog(viewModel: ShieldViewModel) {
    val manifest = viewModel.availableUpdate
    if (manifest == null || !viewModel.updateDialogVisible) return
    val failure = viewModel.updateError
    val downloading = viewModel.downloadingUpdate
    AlertDialog(
        onDismissRequest = { if (!downloading) viewModel.dismissUpdateDialog() },
        title = { Text("发现新版本 v${manifest.versionName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "大小 ${"%.1f".format(manifest.apkSize / 1048576f)} MB · " +
                        "发布 ${manifest.publishedAt ?: "未知"} · sha256 ${manifest.apkSha256.take(12)}…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val lines = if (manifest.changes.isNotEmpty()) {
                    manifest.changes.take(3)
                } else {
                    listOfNotNull(manifest.summary)
                }
                lines.forEach { line -> Text("· $line", style = MaterialTheme.typography.bodySmall) }
                if (viewModel.updateBelowCompatibility) {
                    Text("当前版本低于兼容下限，建议尽快更新", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (downloading) {
                    LinearProgressIndicator(
                        progress = { viewModel.updateProgress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "下载中 ${(viewModel.updateProgress * 100).toInt()}% · 校验通过才会安装，防护不受影响",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (failure != null) {
                    Text(failure, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "也可以复制 magnet 到自己装的 BT 客户端下载",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (!downloading) {
                    Text(
                        "下载后先验清单签名与 APK 的 sha256；安装由系统确认，不能静默装。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            if (failure != null) {
                TextButton(onClick = viewModel::copyUpdateMagnet) { Text("用种子下载") }
            } else {
                TextButton(
                    onClick = viewModel::downloadAndInstallUpdate,
                    enabled = !downloading,
                ) { Text(if (downloading) "下载中…" else "立即更新") }
            }
        },
        dismissButton = {
            TextButton(
                onClick = viewModel::dismissUpdateDialog,
                enabled = !downloading,
            ) { Text(if (failure != null) "关闭" else "以后再说") }
        },
    )
}
