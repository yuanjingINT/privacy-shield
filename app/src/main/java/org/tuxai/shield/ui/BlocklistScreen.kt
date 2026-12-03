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
    val baseGroups = remember(entries) { entries.groupBy { vendorLabel(it.vendor) } }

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
                    "按厂商分组，每条写明它做什么、为什么拦。来源与核对状态在条目里标注；「待核」表示还没核到出处。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            baseGroups.forEach { (vendor, list) ->
                item { SectionTitle("$vendor · ${list.size} 条") }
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
                Text(entry.domain, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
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

private fun vendorLabel(vendor: String?): String = when (vendor?.lowercase()) {
    "xiaomi", "miui", "hyperos" -> "小米"
    "carrier" -> "运营商"
    "baidu" -> "百度"
    null, "" -> "其他"
    else -> vendor
}
