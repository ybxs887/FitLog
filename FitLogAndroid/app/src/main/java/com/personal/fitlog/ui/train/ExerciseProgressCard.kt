package com.personal.fitlog.ui.train

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.TrainingInsights
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.model.WorkoutSession
import com.personal.fitlog.ui.common.ChoiceChipSimple
import com.personal.fitlog.ui.common.HorizontalChipRow
import com.personal.fitlog.ui.common.SectionCard
import com.personal.fitlog.ui.common.TagPill
import com.personal.fitlog.ui.theme.LocalFitPalette
import kotlin.math.abs

/**
 * Per-exercise personal progress chart (inspired by openGym Lifts & 训记 动作图表页签).
 * 100% real data from local history — never draws demo/fake points.
 */
@Composable
fun ExerciseProgressCard(
    history: List<WorkoutSession>,
    lib: LibraryExercise,
    modifier: Modifier = Modifier
) {
    val palette = LocalFitPalette.current
    val allSeries = remember(history, lib.id, lib.name) {
        TrainingInsights.exerciseProgressSeries(history, lib.id, lib.name, "ALL")
    }
    var range by remember(lib.id) { mutableStateOf(if (allSeries.size >= 2) "3M" else "ALL") }
    val points = remember(history, lib.id, lib.name, range) {
        TrainingInsights.exerciseProgressSeries(history, lib.id, lib.name, range)
    }
    val hasWeight = remember(allSeries) { allSeries.any { it.topKg > 0.0 } }
    var metric by remember(lib.id) { mutableStateOf(if (hasWeight) "e1rm" else "reps") }
    val effectiveMetric = when {
        metric == "e1rm" && !points.any { it.bestE1rm > 0.0 } && hasWeight -> "weight"
        else -> metric
    }

    val rirInsight = remember(history, lib.id, lib.name) {
        TrainingInsights.sameWeightRirInsight(history, lib.id, lib.name)
    }

    SectionCard(modifier = modifier, contentPadding = PaddingValues(13.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("我的进步曲线", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                Text("基于你归档的正式组实时计算 · 不含演示数据", fontSize = 10.5.sp, color = palette.onSurfaceVariant)
            }
            if (allSeries.isNotEmpty()) {
                TagPill("已练 ${allSeries.size} 次", bg = palette.accentSoft, fg = palette.accentSoftText)
            }
        }

        Spacer(Modifier.height(8.dp))
        HorizontalChipRow {
            listOf("1M" to "近1月", "3M" to "近3月", "1Y" to "近1年", "ALL" to "全部").forEach { (k, label) ->
                ChoiceChipSimple(label, range == k, { range = k })
            }
        }
        if (points.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            HorizontalChipRow {
                val opts = buildList {
                    if (hasWeight) {
                        add("e1rm" to "估算1RM")
                        add("weight" to "最大重量")
                        add("volume" to "单次容量")
                    } else {
                        add("reps" to (if (lib.isDuration) "最长秒数" else "最多次数"))
                    }
                    if (hasWeight && !lib.isDuration) add("reps" to "最多次数")
                }
                opts.forEach { (k, label) ->
                    ChoiceChipSimple(label, effectiveMetric == k, { metric = k })
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (points.isEmpty()) {
            Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (allSeries.isEmpty()) "你还没有归档过「${lib.name}」的正式组。在训练中勾选正式组并点完成归档后，这里会自动画出你的力量与 1RM 曲线。"
                    else "所选时间范围内暂无记录，可切换到「全部」查看历史 ${allSeries.size} 次训练曲线。",
                    fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp, modifier = Modifier.padding(12.dp)
                )
            }
            return@SectionCard
        }

        val values: List<Double> = points.map { p ->
            when (effectiveMetric) {
                "e1rm" -> p.bestE1rm
                "weight" -> p.topKg
                "volume" -> p.volumeKg
                else -> if (lib.isDuration) p.topReps.toDouble() else p.maxReps.toDouble()
            }
        }
        val unitLabel = when (effectiveMetric) {
            "e1rm" -> "估算1RM(kg)"
            "weight" -> "最大重量(kg)"
            "volume" -> "单次容量(kg)"
            else -> if (lib.isDuration) "秒" else "次"
        }

        LiftLineChart(
            values = values,
            dateLabels = points.map { it.dateLabel },
            rirList = points.map { it.avgRir },
            lineColor = palette.accent,
            fillColor = palette.accent.copy(alpha = 0.18f),
            gridColor = palette.outline.copy(alpha = 0.35f),
            labelColor = palette.onSurfaceVariant,
            pointColor = palette.surface
        )

        Text("当前指标：$unitLabel", fontSize = 10.5.sp, color = palette.accentSoftText, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        val bestIdx = values.indices.maxByOrNull { values[it] } ?: 0
        val firstV = values.first()
        val lastV = values.last()
        val deltaPct = if (firstV > 0.0) ((lastV - firstV) / firstV * 100.0) else null
        val unitSuffix = when (effectiveMetric) {
            "e1rm", "weight", "volume" -> "kg"
            else -> if (lib.isDuration) "s" else "次"
        }
        fun fmtShort(v: Double): String = (if (effectiveMetric == "volume" || v % 1.0 == 0.0) v.toInt().toString() else Engine.formatNum(v, 1)) + unitSuffix
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniStatBox(label = "区间最佳", value = fmtShort(values[bestIdx]), modifier = Modifier.weight(1f))
            MiniStatBox(label = "首日→最新", value = "${fmtShort(firstV)}→${fmtShort(lastV)}", modifier = Modifier.weight(1f))
            MiniStatBox(
                label = "首末变化",
                value = if (deltaPct != null && abs(deltaPct) >= 0.05) (if (deltaPct > 0) "+" else "") + Engine.formatNum(deltaPct, 1) + "%" else "—",
                valueColor = if (deltaPct != null && deltaPct > 0.05) palette.accentSoftText else palette.onSurface,
                modifier = Modifier.weight(1f)
            )
        }

        val lastRir = points.lastOrNull()?.avgRir
        if (lastRir != null) {
            Text(
                "最近一次平均 RIR ${Engine.formatNum(lastRir, 1)}" + (if (lastRir <= 1.0) "（接近力竭）" else if (lastRir >= 4) "（余力充足，可适当进阶）" else "（余力适中）"),
                fontSize = 11.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)
            )
        }
        if (rirInsight != null) {
            Spacer(Modifier.height(8.dp))
            Surface(color = palette.accentSoft.copy(alpha = 0.7f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Text(rirInsight, fontSize = 11.5.sp, lineHeight = 17.sp, color = palette.accentSoftText, fontWeight = FontWeight.Medium, modifier = Modifier.padding(10.dp))
            }
        }
        Text("读图提示：实心点越饱满代表当时余力越小（越接近力竭），空心点表示未记 RIR。RIR = 这组做完还能标准再做几次（0=力竭，5=5+）。", fontSize = 10.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp), lineHeight = 14.sp)
    }
}

@Composable
private fun MiniStatBox(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color? = null) {
    val palette = LocalFitPalette.current
    Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            Text(label, fontSize = 9.5.sp, color = palette.onSurfaceVariant, maxLines = 1)
            Spacer(Modifier.height(3.dp))
            Text(value, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = valueColor ?: palette.onSurface, maxLines = 1)
        }
    }
}

@Composable
private fun LiftLineChart(
    values: List<Double>,
    dateLabels: List<String>,
    rirList: List<Double?>,
    lineColor: Color,
    fillColor: Color,
    gridColor: Color,
    labelColor: Color,
    pointColor: Color
) {
    val textMeasurer = rememberTextMeasurer()
    val style = remember(labelColor) { TextStyle(fontSize = 9.5.sp, color = labelColor) }
    val rirStyle = remember(labelColor) { TextStyle(fontSize = 8.5.sp, color = labelColor) }

    Canvas(modifier = Modifier.fillMaxWidth().height(176.dp)) {
        val leftPad = 38.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 16.dp.toPx()
        val bottomPad = 26.dp.toPx()
        val w = size.width - leftPad - rightPad
        val h = size.height - topPad - bottomPad
        if (w <= 0 || h <= 0) return@Canvas

        val rawMin = values.minOrNull() ?: 0.0
        val rawMax = values.maxOrNull() ?: 1.0
        // Give a clean baseline so small improvements are visible without exaggerating 0
        val minV: Double
        val maxV: Double
        if (abs(rawMax - rawMin) < 1e-6) {
            minV = (rawMin * 0.92).coerceAtLeast(0.0)
            maxV = rawMax * 1.08 + 1.0
        } else {
            val pad = (rawMax - rawMin) * 0.18
            minV = (rawMin - pad).coerceAtLeast(0.0)
            maxV = rawMax + pad
        }
        val span = (maxV - minV).coerceAtLeast(1e-6)

        fun xAt(i: Int): Float = if (values.size <= 1) leftPad + w / 2f else leftPad + w * (i.toFloat() / (values.size - 1))
        fun yAt(v: Double): Float = (topPad + h - (h * ((v - minV) / span)).toFloat()).toFloat().coerceIn(topPad, topPad + h)

        // Horizontal grid lines + Y labels (min / mid / max)
        for (i in 0..2) {
            val v = minV + span * (i / 2.0)
            val y = yAt(v)
            drawLine(color = gridColor, start = Offset(leftPad, y), end = Offset(leftPad + w, y), strokeWidth = 1.dp.toPx())
            val lbl = if (v >= 100) Engine.formatNum(v, 0) else Engine.formatNum(v, 1)
            val tr = textMeasurer.measure(AnnotatedString(lbl), style)
            drawText(textLayoutResult = tr, topLeft = Offset((leftPad - 6.dp.toPx() - tr.size.width).coerceAtLeast(0f), y - tr.size.height / 2f))
        }

        if (values.size >= 2) {
            val path = Path()
            values.forEachIndexed { i, v ->
                val x = xAt(i); val y = yAt(v)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val fillPath = Path().apply {
                addPath(path)
                lineTo(xAt(values.lastIndex), topPad + h)
                lineTo(xAt(0), topPad + h)
                close()
            }
            drawPath(fillPath, brush = Brush.verticalGradient(listOf(fillColor, Color.Transparent), startY = topPad, endY = topPad + h))
            drawPath(path, color = lineColor, style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round))
        }

        // Data points + best-point highlight ring + RIR mini labels
        val bestIdx = values.indices.maxByOrNull { values[it] } ?: 0
        values.forEachIndexed { i, v ->
            val x = xAt(i); val y = yAt(v)
            if (i == bestIdx) {
                drawCircle(color = lineColor.copy(alpha = 0.20f), radius = 10.dp.toPx(), center = Offset(x, y))
            }
            val rir = rirList.getOrNull(i)
            if (rir != null) {
                // Fuller dot = less left in the tank (lower RIR), matching openGym Lifts visual encoding
                val rPx = (5.8 - rir.coerceIn(0.0, 5.0) * 0.65).dp.toPx()
                drawCircle(color = lineColor, radius = rPx, center = Offset(x, y))
            } else {
                drawCircle(color = lineColor, radius = 4.2.dp.toPx(), center = Offset(x, y))
                drawCircle(color = pointColor, radius = 2.4.dp.toPx(), center = Offset(x, y))
            }

            if (rir != null) {
                val rt = textMeasurer.measure(AnnotatedString("RIR${Engine.formatNum(rir, if (rir % 1.0 == 0.0) 0 else 1)}"), rirStyle)
                drawText(textLayoutResult = rt, topLeft = Offset((x - rt.size.width / 2f).coerceIn(leftPad - 18.dp.toPx(), leftPad + w - rt.size.width), topPad + h + 12.dp.toPx()))
            }
        }

        // X labels: first / middle / last dates (skip overlaps)
        if (dateLabels.isNotEmpty()) {
            val rawIndices = if (dateLabels.size == 1) listOf(0) else if (dateLabels.size == 2) listOf(0, dateLabels.lastIndex) else listOf(0, dateLabels.size / 2, dateLabels.lastIndex)
            val indices = rawIndices.distinct().filterIndexed { pos, idx -> pos == 0 || dateLabels[idx] != dateLabels[rawIndices[pos - 1]] }
            for (i in indices) {
                val tr = textMeasurer.measure(AnnotatedString(dateLabels[i]), style)
                val cx = xAt(i)
                val tx = (cx - tr.size.width / 2f).coerceIn(0f, size.width - tr.size.width)
                val ty = if (rirList.getOrNull(i) != null) size.height - 11.dp.toPx() else topPad + h + 8.dp.toPx()
                drawText(textLayoutResult = tr, topLeft = Offset(tx, ty.coerceAtMost(size.height - tr.size.height)))
            }
        }
    }
}
