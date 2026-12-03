package org.tuxai.shield.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.tuxai.shield.adb.AdbEntry
import org.tuxai.shield.adb.AdbGroup
import org.tuxai.shield.adb.AdbTargets
import org.tuxai.shield.adb.DeviceProfile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdbScreen(onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val profile = remember { DeviceProfile.read() }
    val groups = remember { AdbTargets.load(context) }

    val regionKey = profile.regionKey
    val applicable = remember(groups, regionKey) {
        groups.filter { group -> group.region == "all" || (regionKey != null && group.region == regionKey) }
    }
    val safe = remember(applicable) {
        applicable.filter { it.verified }.flatMap { group -> group.entries.filter { it.safeForUnknown } }
    }
    // 版本未知或区域未知时只展示通用安全子集，待核分组不出现
    val pending = remember(applicable, profile.versionKnown, regionKey) {
        if (profile.versionKnown && regionKey != null) applicable.filter { !it.verified } else emptyList()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("无线 ADB 停用组件") },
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!profile.isXiaomiBrand) {
                InfoCard(
                    title = "本页仅适用于小米、Redmi、POCO 设备",
                    body = "检测到 ${profile.manufacturer} ${profile.model}。其它品牌没有这些预装组件，页面不显示任何包名或停用命令。",
                )
                return@Column
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.errorContainer,
                contentColor = colors.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("先读这段", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "停用只对当前用户生效，可用命令恢复；但可能影响 DM 注册、查找手机、AI 反诈；" +
                            "系统 OTA 升级会全部恢复；已上报的数据无法撤回。只停上报类组件，不提供一键全停。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            Text(
                "${profile.manufacturer} ${profile.model} · Android ${profile.androidRelease} · " +
                    "${profile.versionLabel} · ${profile.regionLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )

            Text("App 内配对（Phase 3，尚未实现）", style = MaterialTheme.typography.titleSmall)
            Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                Text("输入配对码并停用（下个版本）")
            }

            if (!profile.versionKnown) {
                InfoCard(
                    title = "版本未识别",
                    body = "未读到 MIUI / HyperOS 版本属性，只显示通用安全子集；其余分组等你确认版本后再说。",
                )
            }
            if (regionKey == "global") {
                InfoCard(
                    title = "国际版组件包名与国内版不同",
                    body = "国际版名单尚未核对，本页不展示对应分组，避免拿国内包名停错组件。",
                )
            }

            Text("通用安全子集", style = MaterialTheme.typography.titleSmall)
            Text(
                "未知机型、未核对版本只显示这一组。先按「开发者选项 → 无线调试」配对，再在电脑上逐条执行：",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            CommandBlock(safe.map { it.packageName })
            if (safe.isNotEmpty()) {
                Text("恢复：", style = MaterialTheme.typography.labelMedium)
                CommandBlock(safe.map { it.packageName }, template = "adb shell cmd package install-existing %s")
            }
            safe.forEach { entry -> TargetCard(entry.risk, entry.label, entry.packageName) }

            if (pending.isNotEmpty()) {
                Text("待核分组（不提供命令）", style = MaterialTheme.typography.titleSmall)
                Text(
                    "以下组件的作用已确认，但按机型/版本的影响面没核过，App 不生成停用命令；需要自行确认后再操作。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                pending.forEach { group -> PendingGroupCard(group) }
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun PendingGroupCard(group: AdbGroup) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(group.label, style = MaterialTheme.typography.titleSmall)
            Text(group.appliesTo, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            group.entries.forEach { entry ->
                Text(
                    "· ${entry.packageName} — ${entry.label}（${entry.verified}）",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun CommandBlock(packages: List<String>, template: String = "adb shell pm uninstall --user 0 %s") {
    if (packages.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    SelectionContainer {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("adb connect <手机IP>:5555", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            packages.forEach { pkg ->
                Text(template.format(pkg), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun TargetCard(risk: String, label: String, packageName: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(packageName, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            Text(risk, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}
