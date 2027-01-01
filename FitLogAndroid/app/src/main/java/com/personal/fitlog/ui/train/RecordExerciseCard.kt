package com.personal.fitlog.ui.train

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.core.Engine
import com.personal.fitlog.model.ExerciseRecord
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.ui.common.TagPill
import com.personal.fitlog.ui.theme.LocalFitPalette

/**
 * 训练历史 / 日期详情中的单个动作富卡片：
 * 左侧动作缩略图（真实图片或 Canvas 示意图），中间动作名 + 组次摘要 chips（可展开每组/RIR），右侧该动作容量小计。
 * 点击卡片可打开动作详情（有动作库映射时），点「每组明细」在卡片内展开。
 */
@Composable
fun RecordExerciseCard(
    record: ExerciseRecord,
    lib: LibraryExercise?,
    modifier: Modifier = Modifier,
    onOpenDetail: (() -> Unit)? = null,
    prLabel: String? = null
) {
    val palette = LocalFitPalette.current
    var expanded by remember(record.name) { mutableStateOf(false) }
    val mt = Engine.metricTypeOf(record)
    val working = record.sets.filter { !it.warmup }
    val summarySets = if (working.isNotEmpty()) working else record.sets
    val warmupCount = record.sets.count { it.warmup }
    val isCardio = mt == "cardio_dist_time"
    val isDurationMetric = mt == "duration_sec" || mt == "stretch" || record.isDuration
    val volumeKg = if (isCardio || isDurationMetric) 0.0 else summarySets.sumOf { it.kg * it.reps }

    fun setSummaryText(s: com.personal.fitlog.model.SetRecord): String = when (mt) {
        "cardio_dist_time" -> buildString {
            append("${Engine.formatNum(s.minutes, 1)}分")
            if (s.distanceKm > 0.0) append("/${Engine.formatNum(s.distanceKm, 2)}km")
        }
        "duration_sec", "stretch" -> "${s.reps}秒"
        "assist_reps" -> "辅${Engine.formatKg(s.kg)}kg×${s.reps}"
        "bodyweight_reps" -> if (s.kg > 0.0) "+${Engine.formatKg(s.kg)}kg×${s.reps}" else "${s.reps}次"
        else -> if (record.isDuration) "${s.reps}秒" else if (s.kg > 0.0) "${Engine.formatKg(s.kg)}kg×${s.reps}" else "${s.reps}次"
    }

    val grouped = linkedMapOf<String, Int>()
    summarySets.forEach { s ->
        val key = setSummaryText(s)
        grouped[key] = (grouped[key] ?: 0) + 1
    }
    val summaryChips = grouped.map { (k, c) -> if (c <= 1) k else "$k × ${c}组" }

    Surface(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
            if (lib != null && onOpenDetail != null) onOpenDetail() else expanded = !expanded
        },
        color = palette.surfaceAlt,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))) {
                    if (lib != null) {
                        LibraryThumb(lib, Modifier.fillMaxSize())
                    } else {
                        ExerciseCoverArt(null, Modifier.fillMaxSize())
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        record.name, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val cat = lib?.category?.takeIf { it.isNotBlank() }
                        if (cat != null) TagPill(cat, bg = palette.surface, fg = palette.onSurfaceVariant)
                        if (prLabel != null) {
                            TagPill(
                                prLabel,
                                bg = if (palette.isDark) androidx.compose.ui.graphics.Color(0xFF451A03) else androidx.compose.ui.graphics.Color(0xFFFEF3C7),
                                fg = if (palette.isDark) androidx.compose.ui.graphics.Color(0xFFFCD34D) else androidx.compose.ui.graphics.Color(0xFFB45309)
                            )
                        }
                        if (warmupCount > 0) TagPill("热身 $warmupCount 组", bg = palette.surface, fg = palette.onSurfaceVariant)
                        if (lib != null && onOpenDetail != null) {
                            Text("动作详情 ›", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText, maxLines = 1, softWrap = false)
                        }
                    }
                }
                if (volumeKg > 0.0) {
                    Spacer(Modifier.width(6.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${Engine.formatNum(volumeKg, 0)} kg", fontSize = 13.sp, fontWeight = FontWeight.Black, color = palette.accentSoftText)
                        Text("容量", fontSize = 9.5.sp, color = palette.onSurfaceVariant)
                    }
                }
            }

            Spacer(Modifier.height(7.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // 左侧组次 chips 可横向滚动并占用剩余宽度，右侧「每组明细」固定不换行，
                // 避免多个组型 + 「+N 组型」把右侧文字挤成竖排（V2.3.5 真机反馈）。
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (summaryChips.isEmpty()) {
                        Text("暂无已完成组", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, softWrap = false)
                    } else {
                        summaryChips.take(2).forEach { chip ->
                            Surface(color = palette.surface, shape = RoundedCornerShape(8.dp)) {
                                Text(
                                    chip, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), maxLines = 1, softWrap = false
                                )
                            }
                        }
                        if (summaryChips.size > 2) {
                            Text("+${summaryChips.size - 2} 组型", fontSize = 10.5.sp, color = palette.onSurfaceVariant, maxLines = 1, softWrap = false)
                        }
                    }
                }
                Text(
                    if (expanded) "收起组次 ▴" else "每组明细 ▾",
                    fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText,
                    maxLines = 1, softWrap = false,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { expanded = !expanded }.padding(horizontal = 4.dp, vertical = 3.dp)
                )
            }

            if (expanded) {
                Spacer(Modifier.height(6.dp))
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.surface),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    var workNo = 0
                    record.sets.forEach { s ->
                        val label = if (s.warmup) "热身" else "第${++workNo}组"
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, fontSize = 10.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.width(46.dp))
                            Text(
                                Engine.formatRecordSet(mt, record.isDuration, s) + if (s.warmup) "（热身）" else "",
                                fontSize = 11.5.sp, fontWeight = FontWeight.Medium,
                                color = if (s.warmup) palette.onSurfaceVariant else palette.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
