package com.personal.fitlog.ui.plugins

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.core.plugin.PluginCardsEngine
import com.personal.fitlog.ui.common.RoundedProgressBar
import com.personal.fitlog.ui.common.SectionCard
import com.personal.fitlog.ui.common.TagPill
import com.personal.fitlog.ui.theme.LocalFitPalette

/** V2.15.0 (G4.2): host-rendered read-only home cards contributed by enabled official home_card plugins. */
@Composable
fun PluginHomeCardsSection(cards: List<PluginCardsEngine.RenderedCard>) {
    if (cards.isEmpty()) return
    val palette = LocalFitPalette.current
    SectionCard(contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("今日速览 · 插件卡片", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
                TagPill("本地只读", bg = palette.accentSoft, fg = palette.accentSoftText)
            }
            cards.forEachIndexed { idx, card ->
                if (idx > 0) HorizontalDivider(color = palette.outline.copy(alpha = 0.35f))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(card.spec.title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (card.spec.subtitle.isNotBlank()) {
                                Text(card.spec.subtitle, fontSize = 10.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Text(card.value.valueText, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = palette.accentSoftText, maxLines = 1)
                    }
                    card.value.progress?.let { p ->
                        RoundedProgressBar(pct = p.coerceIn(0f, 1f), color = palette.accent, height = 6.dp)
                    }
                    Text(card.value.detail, fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                }
            }
            Text("由已安装插件「${cards.map { it.pluginName }.distinct().joinToString("、")}」提供 · 只读聚合本机数据，不联网、不进入 AI 上下文", fontSize = 9.5.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp)
        }
    }
}

/** V2.15.0 (G4.2): host-rendered read-only weekly report blocks contributed by enabled official report_block plugins. */
@Composable
fun PluginReportBlocksSection(blocks: List<PluginCardsEngine.RenderedCard>) {
    if (blocks.isEmpty()) return
    val palette = LocalFitPalette.current
    SectionCard(contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("近 7 天复盘 · 插件聚合", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
                TagPill("只读", bg = palette.accentSoft, fg = palette.accentSoftText)
            }
            blocks.forEachIndexed { idx, b ->
                if (idx > 0) HorizontalDivider(color = palette.outline.copy(alpha = 0.35f))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(b.spec.title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(b.value.valueText, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.accentSoftText, maxLines = 1)
                    }
                    if (b.value.progress != null) {
                        RoundedProgressBar(pct = b.value.progress.coerceIn(0f, 1f), color = palette.accent, height = 6.dp)
                    }
                    Text(b.value.detail, fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                }
            }
            Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                Text("由已安装插件「${blocks.map { it.pluginName }.distinct().joinToString("、")}」提供 · 仅读取本机近 7 天聚合，不上传、不进入 AI 上下文；无数据块自动隐藏", fontSize = 9.5.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
            }
        }
    }
}
