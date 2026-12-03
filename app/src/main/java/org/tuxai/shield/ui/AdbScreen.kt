package org.tuxai.shield.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.tuxai.shield.data.ProtectionTier
import org.tuxai.shield.R

private data class AdbTarget(val packageName: String, val label: String, val risk: String)

private val targets = listOf(
    AdbTarget("com.mobiletools.systemhelper", "联通 DM 组件", "可能影响联通卡 DM 注册"),
    AdbTarget("com.miui.dmregservice", "移动 DM 组件", "可能影响移动卡 DM 注册"),
    AdbTarget("com.xiaomi.registration", "小米设备注册", "可能影响查找手机、激活"),
    AdbTarget("com.miui.misightservice", "系统遥测", "日志类组件，影响最小"),
    AdbTarget("com.miui.guardprovider", "AI 通话反诈", "会关闭 AI 反诈提醒，建议保留"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdbScreen(onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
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
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.errorContainer,
                contentColor = colors.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("先读这段", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "这一档会停用系统预装组件，不是删文件：只对当前用户生效，可用命令恢复。" +
                            "但停用后部分功能（DM 注册、查找手机、AI 反诈）可能异常；" +
                            "系统 OTA 升级会全部恢复，需要重做；之前已上报的数据无法撤回。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            Text("App 内配对（Phase 3，尚未实现）", style = MaterialTheme.typography.titleSmall)
            Button(
                onClick = {},
                enabled = false,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("输入配对码并停用（下个版本）")
            }

            Text("现在可用的做法：开发者选项 → 无线调试 → 用配对码配对，在电脑上执行：",
                style = MaterialTheme.typography.bodyMedium)

            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("adb connect <手机IP>:5555", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    targets.forEach { target ->
                        Text(
                            "adb shell pm uninstall --user 0 ${target.packageName}",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            Text("恢复（逐条执行）：", style = MaterialTheme.typography.titleSmall)
            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    targets.forEach { target ->
                        Text(
                            "adb shell cmd package install-existing ${target.packageName}",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            Text("会被停用的组件", style = MaterialTheme.typography.titleSmall)
            targets.forEach { target ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row {
                            Text(target.label, style = MaterialTheme.typography.titleSmall)
                        }
                        Text(target.packageName, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        Text(target.risk, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }

            Text(
                "第三档不提供「全部停用」一键按钮：guardprovider 影响反诈提醒，默认不勾选。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}
