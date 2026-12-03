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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.tuxai.shield.ShieldViewModel
import org.tuxai.shield.data.BlocklistEntry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlocklistScreen(viewModel: ShieldViewModel, onBack: () -> Unit) {
    val entries = viewModel.blocklistEntries
    val allowEntries = viewModel.allowlistEntries
    // 输入法云上传单列一组：它和普通遥测的代价不一样（只剩本地打字），混在厂商组里会被忽略。
    val baseGroups = remember(entries) { entries.groupBy { groupLabel(it) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("拦截名单与理由") },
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
                Text(
                    "当前名单：拦截 ${entries.size} 条 · 官方放行 ${allowEntries.size} 条（共 ${entries.size + allowEntries.size} 条）。" +
                        "按厂商分组，每条写明它做什么、为什么拦；「待核」表示还没核到出处。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (allowEntries.isNotEmpty()) {
                item { SectionTitle("官方放行 · ${allowEntries.size} 条") }
                item {
                    Text(
                        "放行优先于拦截：这些域名一定不会被答成 0.0.0.0，因为拦了会坏掉系统更新、账号、推送、支付或装应用。" +
                            "每条都写明为什么必须放过，绝不写宽泛父域（放过 xiaomi.com 等于放过所有上报）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(allowEntries, key = { "allow:" + it.domain }) { entry -> AllowRow(entry) }
            }
            baseGroups.forEach { (vendor, list) ->
                item { SectionTitle("$vendor · ${list.size} 条") }
                if (vendor == "输入法云上传") {
                    item {
                        Text(
                            "拦域名不等于拦全部：输入法可以直连 IP 或走自己的 DoH。最彻底的是在系统设置里关掉该输入法的联网权限（本地打字不受影响）。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(list, key = { it.domain }) { entry -> EntryRow(entry) }
            }
        }
    }
}

@Composable
private fun EntryRow(entry: BlocklistEntry) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(displayDomain(entry), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                Text(entry.category, style = MaterialTheme.typography.labelSmall, color = colors.primary)
            }
            val why = entry.harm ?: entry.impact ?: entry.note
            if (!why.isNullOrBlank()) {
                Text(why, style = MaterialTheme.typography.bodySmall)
            }
            val source = entry.source
            val verified = entry.verified
            val meta = buildString {
                if (!source.isNullOrBlank()) append("来源：").append(source)
                if (!verified.isNullOrBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(if (verified == "待核") "待核" else "已核对 $verified")
                }
            }
            if (meta.isNotEmpty()) {
                Text(meta, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AllowRow(entry: BlocklistEntry) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.secondaryContainer.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    entry.label ?: entry.domain,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSecondaryContainer,
                )
                Text("放行", style = MaterialTheme.typography.labelSmall, color = colors.primary)
            }
            Text(
                displayDomain(entry),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
            val why = entry.note ?: entry.harm
            if (!why.isNullOrBlank()) {
                Text("为什么必须放行：$why", style = MaterialTheme.typography.bodySmall)
            }
            val meta = buildString {
                if (!entry.source.isNullOrBlank()) append("来源：").append(entry.source)
                if (!entry.verified.isNullOrBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(if (entry.verified == "待核") "待核" else "已核对 ${entry.verified}")
                }
            }
            if (meta.isNotEmpty()) {
                Text(meta, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

/** 名单里后缀条目以「.」开头，展示时去掉点，补一句「含子域」讲清匹配范围。 */
private fun displayDomain(entry: BlocklistEntry): String {
    val suffix = entry.domain.startsWith(".")
    val domain = entry.domain.removePrefix(".")
    return if (suffix) "$domain（含子域）" else domain
}

private fun groupLabel(entry: BlocklistEntry): String {
    val category = entry.category.lowercase()
    return if (category.startsWith("ime-cloud")) "输入法云上传" else vendorLabel(entry.vendor)
}

private fun vendorLabel(vendor: String?): String = when (vendor?.lowercase()) {
    "xiaomi", "miui", "hyperos" -> "小米"
    "carrier" -> "运营商"
    "baidu" -> "百度"
    "sogou" -> "搜狗"
    "iflytek" -> "讯飞"
    "gboard", "google" -> "Google"
    "tencent" -> "腾讯"
    "meta" -> "Meta"
    "x" -> "X"
    null, "" -> "其他"
    else -> vendor
}
