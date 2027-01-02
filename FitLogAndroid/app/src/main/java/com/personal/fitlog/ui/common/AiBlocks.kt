package com.personal.fitlog.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.core.ai.ProactiveInsight
import com.personal.fitlog.model.AiBlock
import com.personal.fitlog.ui.theme.LocalFitPalette

/**
 * V2.15.0 (G2.2 AI-2): host renderer for AI blocks + proactive local insight cards.
 * - Every card shows the source/model label and evidence lines.
 * - Proactive cards are collapsible and dismissible; max 1 per page is enforced by ProactiveInsightEngine.
 * - plan_diff / meal_draft are preview-only blocks (never write data by themselves).
 */
@Composable
fun AiProactiveInsightCard(
    insight: ProactiveInsight,
    onAction: (ProactiveInsight) -> Unit,
    modifier: Modifier = Modifier
) {
    var collapsed by rememberSaveable(insight.id) { mutableStateOf(true) } // V2.26: evidence folded by default; title + tag first
    var dismissed by rememberSaveable(insight.id) { mutableStateOf(false) }
    if (dismissed) return
    AiInsightBlockCard(
        block = insight.toAiBlock(),
        collapsed = collapsed,
        onToggleCollapse = { collapsed = !collapsed },
        onDismiss = { dismissed = true },
        onAction = { onAction(insight) },
        modifier = modifier
    )
}

@Composable
fun AiBlockView(
    block: AiBlock,
    onAction: (AiBlock) -> Unit = {},
    modifier: Modifier = Modifier
) {
    when (block.type) {
        AiBlock.TYPE_INSIGHT_CARD -> AiInsightBlockCard(
            block = block, collapsed = false, onToggleCollapse = null, onDismiss = null,
            onAction = { onAction(block) }, modifier = modifier
        )
        AiBlock.TYPE_EVIDENCE -> AiEvidenceBlock(block, modifier)
        AiBlock.TYPE_PLAN_DIFF, AiBlock.TYPE_MEAL_DRAFT -> AiPreviewBlock(block, modifier)
        else -> Unit
    }
}

@Composable
private fun AiInsightBlockCard(
    block: AiBlock,
    collapsed: Boolean,
    onToggleCollapse: (() -> Unit)?,
    onDismiss: (() -> Unit)?,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFitPalette.current
    Surface(color = palette.accentSoft, shape = RoundedCornerShape(16.dp), modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TagPill(block.modelLabel.ifBlank { "本地规则 · 离线可用" }.take(20), bg = palette.surface, fg = palette.accentSoftText)
                Spacer(Modifier.weight(1f))
                if (onToggleCollapse != null) {
                    TextButton(onClick = onToggleCollapse, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp), modifier = Modifier.height(36.dp)) {
                        Text(if (collapsed) "展开" else "收起", fontSize = 11.5.sp, color = palette.accentSoftText, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (onDismiss != null) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "关闭本页主动洞察卡", tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Text(block.title, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface, lineHeight = 18.sp)
            if (!collapsed) {
                if (block.body.isNotBlank()) {
                    Text(block.body, fontSize = 11.5.sp, color = palette.onSurface, lineHeight = 17.sp)
                }
                if (block.evidence.isNotEmpty()) {
                    Spacer(Modifier.height(1.dp))
                    Text("依据", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                    block.evidence.take(4).forEach { line ->
                        Text("• $line", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                    }
                }
                if (block.actionLabel.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    TonalButton(
                        onClick = onAction,
                        modifier = Modifier.height(42.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                    ) {
                        Text(block.actionLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun AiEvidenceBlock(block: AiBlock, modifier: Modifier = Modifier) {
    val palette = LocalFitPalette.current
    // V2.32: knowledge-base citations are folded by default (tap header to expand) so AI answers stay easy to scroll.
    var expanded by rememberSaveable(block.id, block.evidence.size) { mutableStateOf(false) }
    Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .clickable(enabled = block.evidence.isNotEmpty()) { expanded = !expanded }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        block.title.ifBlank { "依据" } + (if (block.evidence.isNotEmpty()) " · ${block.evidence.size} 条" else ""),
                        fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText
                    )
                    if (block.modelLabel.isNotBlank()) {
                        Text(block.modelLabel, fontSize = 10.5.sp, color = palette.onSurfaceVariant)
                    }
                }
                if (block.evidence.isNotEmpty()) {
                    Text(
                        if (expanded) "收起 ▴" else "展开 ▾",
                        fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText
                    )
                }
            }
            if (expanded) {
                Spacer(Modifier.height(2.dp))
                block.evidence.forEach { line ->
                    Text("• $line", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun AiPreviewBlock(block: AiBlock, modifier: Modifier = Modifier) {
    val palette = LocalFitPalette.current
    Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TagPill(block.modelLabel.ifBlank { "待确认 · 预览" }, bg = palette.accentSoft, fg = palette.accentSoftText)
                Text(block.title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
            }
            block.evidence.forEach { line -> Text("• $line", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp) }
            if (block.body.isNotBlank()) Text(block.body, fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
        }
    }
}
