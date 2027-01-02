package com.personal.fitlog.ui.common

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.LogicV2
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.theme.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * V2.29: one unified heatmap card on the home page.
 *
 * Merged from the former "训练热力图" (13-week compact grid + fused this-week strip) and the separate expanded
 * "坚持打卡热力图" (full-year canvas + today/yesterday chips). There is now a single card:
 *  - mode switcher (综合活跃 / 训练数据 / 饮食打卡) drives BOTH the grid and the this-week strip colors;
 *  - 13 weeks fills the card width by default; "看近 26 周" expands the grid in place (horizontally scrollable, starts at
 *    the latest week) instead of swapping to a second, different-looking heatmap;
 *  - the old today/yesterday quick chips are gone because the fused "本周" row already covers the last 7 days;
 *  - tapping any cell opens that day's details / backfill dialog.
 */
@Composable
fun GitHubContributionCard(
    state: AppState,
    modifier: Modifier = Modifier,
    app: FitApplication? = null,
    toast: (String) -> Unit = {}
) {
    val palette = LocalFitPalette.current
    val activeDays = remember(state.history, state.checkIns, state.nutritionDays) { LogicV2.activeDates(state).size }
    var mode by rememberSaveable { mutableStateOf("all") }
    var rangeWeeks by rememberSaveable { mutableStateOf(13) } // 13 | 26
    var dayDialogDate by remember { mutableStateOf<String?>(null) }
    var selectedDate by remember { mutableStateOf(LocalDate.now().toString()) }

    val today = LocalDate.now()
    val weekMonday = remember(today) { today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
    val streakDays = remember(state, today) { LogicV2.computeStreak(state, today) }

    val accentColor = when (mode) {
        "train" -> Color(0xFF3B82F6)
        "diet" -> Color(0xFFB45309)
        else -> palette.accent
    }
    val colors = heatColors(palette, accentColor)
    val scores = remember(state.history, state.checkIns, state.nutritionDays, mode) { buildHeatScores(state, mode) }
    val weekActive = remember(weekMonday, today, scores, mode) {
        (0 until 7).count { i ->
            val d = weekMonday.plusDays(i.toLong())
            !d.isAfter(today) && (scores[d.toString()] ?: 0) > 0
        }
    }

    SectionCard(modifier = modifier, contentPadding = PaddingValues(14.dp)) {
        // Header
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("训练热力图", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text(
                    "累计活跃 $activeDays 天 · 连续 $streakDays 天",
                    fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                if (rangeWeeks == 13) "看近 26 周 ▾" else "收回到 13 周 ▴",
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .clickable { rangeWeeks = if (rangeWeeks == 13) 26 else 13 }
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        SegmentedControl(
            options = listOf("all" to "综合活跃", "train" to "训练数据", "diet" to "饮食打卡"),
            selectedKey = mode, onSelect = { mode = it }
        )
        Spacer(Modifier.height(10.dp))

        if (rangeWeeks == 13) {
            // 13 weeks: stretch cells across the full card width, month labels measured unbounded (never clipped).
            val gap = 3.dp
            val weekCount = 13
            val startMonday = remember(weekMonday) { weekMonday.minusWeeks(12) }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cell = ((maxWidth - 20.dp - gap * (weekCount - 1)) / weekCount).coerceIn(14.dp, 30.dp)
                Column {
                    Row(modifier = Modifier.padding(bottom = 2.dp)) {
                        Spacer(Modifier.width(20.dp))
                        for (w in 0 until weekCount) {
                            val ws = startMonday.plusWeeks(w.toLong())
                            val monthLabel = (0 until 7).firstNotNullOfOrNull { i ->
                                val d = ws.plusDays(i.toLong())
                                if (!d.isAfter(today) && d.dayOfMonth == 1) d.monthValue else null
                            }
                            Box(modifier = Modifier.width(cell)) {
                                if (monthLabel != null) {
                                    Box(modifier = Modifier.wrapContentSize(align = Alignment.TopStart, unbounded = true)) {
                                        Text("${monthLabel}月", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                            if (w < weekCount - 1) Spacer(Modifier.width(gap))
                        }
                    }
                    Row {
                        Column(modifier = Modifier.width(20.dp)) {
                            for (r in 0 until 7) {
                                Box(modifier = Modifier.height(cell + gap), contentAlignment = Alignment.CenterStart) {
                                    if (r == 0 || r == 2 || r == 4) Text(listOf("一", "二", "三", "四", "五", "六", "日")[r], fontSize = 11.sp, color = palette.onSurfaceVariant)
                                }
                            }
                        }
                        for (w in 0 until weekCount) {
                            val ws = startMonday.plusWeeks(w.toLong())
                            Column(modifier = Modifier.width(cell)) {
                                for (r in 0 until 7) {
                                    val date = ws.plusDays(r.toLong())
                                    val ds = date.toString()
                                    val future = date.isAfter(today)
                                    val sc = scores[ds] ?: 0
                                    val level = if (future) 0 else heatLevel(sc, mode)
                                    val isSel = selectedDate == ds && !future
                                    val isToday = ds == today.toString()
                                    Box(
                                        modifier = Modifier.padding(bottom = gap).size(cell).clip(RoundedCornerShape(5.dp))
                                            .background(if (future) Color.Transparent else colors[level])
                                            .then(
                                                when {
                                                    isSel -> Modifier.border(1.5.dp, palette.onSurface, RoundedCornerShape(5.dp))
                                                    isToday -> Modifier.border(1.5.dp, palette.accent, RoundedCornerShape(5.dp))
                                                    else -> Modifier
                                                }
                                            )
                                            .clickable(enabled = !future) { selectedDate = ds; dayDialogDate = ds }
                                    )
                                }
                            }
                            if (w < weekCount - 1) Spacer(Modifier.width(gap))
                        }
                    }
                }
            }
        } else {
            // 26 weeks in the SAME card: horizontally scrollable grid starting at the latest week (no second heatmap style).
            val pitch = 19.dp
            val cell = 16.dp
            val startMonday = remember(weekMonday) { weekMonday.minusWeeks(25) }
            val scrollState = rememberScrollState(initial = Int.MAX_VALUE)
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.width(20.dp).padding(top = 18.dp)) {
                    for (r in 0 until 7) {
                        Box(modifier = Modifier.height(pitch), contentAlignment = Alignment.CenterStart) {
                            if (r == 0 || r == 2 || r == 4) Text(listOf("一", "二", "三", "四", "五", "六", "日")[r], fontSize = 11.sp, color = palette.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.width(4.dp))
                Row(modifier = Modifier.weight(1f).horizontalScroll(scrollState)) {
                    for (w in 0 until 26) {
                        val ws = startMonday.plusWeeks(w.toLong())
                        val monthLabel = (0 until 7).firstNotNullOfOrNull { i ->
                            val d = ws.plusDays(i.toLong())
                            if (!d.isAfter(today) && d.dayOfMonth == 1) d.monthValue else null
                        }
                        Column(modifier = Modifier.width(pitch)) {
                            Box(modifier = Modifier.height(18.dp)) {
                                if (monthLabel != null) {
                                    Box(modifier = Modifier.wrapContentSize(align = Alignment.TopStart, unbounded = true)) {
                                        Text("${monthLabel}月", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                            for (r in 0 until 7) {
                                val date = ws.plusDays(r.toLong())
                                val ds = date.toString()
                                val future = date.isAfter(today)
                                val sc = scores[ds] ?: 0
                                val level = if (future) 0 else heatLevel(sc, mode)
                                val isSel = selectedDate == ds && !future
                                val isToday = ds == today.toString()
                                Box(modifier = Modifier.height(pitch), contentAlignment = Alignment.CenterStart) {
                                    Box(
                                        modifier = Modifier.size(cell).clip(RoundedCornerShape(4.dp))
                                            .background(if (future) Color.Transparent else colors[level])
                                            .then(
                                                when {
                                                    isSel -> Modifier.border(1.5.dp, palette.onSurface, RoundedCornerShape(4.dp))
                                                    isToday -> Modifier.border(1.5.dp, palette.accent, RoundedCornerShape(4.dp))
                                                    else -> Modifier
                                                }
                                            )
                                            .clickable(enabled = !future) { selectedDate = ds; dayDialogDate = ds }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Fused "本周" 7-day strip (replaces the old default 7-day card and the expanded day chips)
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("本周", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.weight(1f))
            Text("本周 $weekActive / 7 天 · 点格子看当日明细 / 补记", fontSize = 11.sp, color = palette.onSurfaceVariant)
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0 until 7) {
                val d = weekMonday.plusDays(i.toLong())
                val ds = d.toString()
                val future = d.isAfter(today)
                val sc = scores[ds] ?: 0
                val level = if (future) 0 else heatLevel(sc, mode)
                val isToday = ds == today.toString()
                val isSel = selectedDate == ds && !future
                val setsToday = remember(ds, state.history) { state.history.filter { it.date == ds }.sumOf { it.totalSets } }
                val mealsToday = state.nutritionDays[ds]?.meals?.size ?: 0
                Column(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !future) { selectedDate = ds; dayDialogDate = ds }.padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (future) palette.surfaceAlt.copy(alpha = 0.45f) else colors[level])
                            .then(
                                when {
                                    isSel -> Modifier.border(1.5.dp, palette.onSurface, RoundedCornerShape(8.dp))
                                    isToday -> Modifier.border(1.5.dp, palette.accent, RoundedCornerShape(8.dp))
                                    else -> Modifier
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val hasAny = setsToday > 0 || mealsToday > 0 || state.checkIns.any { it.date == ds }
                        if (!future && hasAny && mode == "all") {
                            Text(
                                when { setsToday > 0 -> "练"; mealsToday > 0 -> "餐"; else -> "卡" },
                                fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                color = if (level >= 3) Color.White else palette.onSurface
                            )
                        } else if (!future && sc > 0 && mode == "train") {
                            Text("$setsToday", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (level >= 3) Color.White else palette.onSurface)
                        } else if (!future && sc > 0 && mode == "diet") {
                            Text("$mealsToday", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (level >= 3) Color.White else palette.onSurface)
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (isToday) "今天" else listOf("一", "二", "三", "四", "五", "六", "日")[i],
                        fontSize = 11.sp,
                        fontWeight = if (isToday || isSel) FontWeight.Bold else FontWeight.Normal,
                        color = if (isToday) palette.accentSoftText else palette.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (mode) {
                    "train" -> "近 ${rangeWeeks} 周 · 按每日训练组数着色"
                    "diet" -> "近 ${rangeWeeks} 周 · 按每日记餐顿数着色"
                    else -> "近 ${rangeWeeks} 周 · 训练 / 记餐 / 打卡点亮"
                },
                fontSize = 11.sp, color = palette.onSurfaceVariant, modifier = Modifier.weight(1f)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("少", fontSize = 11.sp, color = palette.onSurfaceVariant)
                Spacer(Modifier.width(3.dp))
                colors.forEach { c ->
                    Box(modifier = Modifier.size(11.dp).clip(RoundedCornerShape(2.dp)).background(c))
                    Spacer(Modifier.width(2.dp))
                }
                Text("多", fontSize = 11.sp, color = palette.onSurfaceVariant)
            }
        }

        Spacer(Modifier.height(8.dp))
        val summaryText = remember(state.history, state.nutritionDays, state.checkIns, selectedDate) {
            buildString {
                val sList = state.history.filter { it.date == selectedDate }
                val meals = state.nutritionDays[selectedDate]?.meals ?: emptyList()
                val cis = state.checkIns.filter { it.date == selectedDate }
                if (sList.isEmpty() && meals.isEmpty() && cis.isEmpty()) append("这天还没有训练、记餐或打卡记录")
                else {
                    val parts = mutableListOf<String>()
                    if (sList.isNotEmpty()) parts.add("训练 ${sList.size} 次·${sList.sumOf { it.totalSets }}组（${sList.first().planName.take(8)}）")
                    if (meals.isNotEmpty()) parts.add("记餐 ${meals.size} 条·${meals.sumOf { it.kcal }.toInt()}kcal")
                    if (cis.isNotEmpty()) parts.add("汇报 ${cis.size} 条")
                    append(parts.joinToString(" · "))
                }
            }
        }
        Surface(
            color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { dayDialogDate = selectedDate }
        ) {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(summaryText, fontSize = 11.5.sp, color = palette.onSurface, modifier = Modifier.weight(1f), lineHeight = 16.sp, maxLines = 2)
                Text("查看/修改 ›", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
            }
        }
    }

    val ctx = androidx.compose.ui.platform.LocalContext.current
    val resolvedApp = app ?: (ctx.applicationContext as? FitApplication)
    if (dayDialogDate != null && resolvedApp != null) {
        DayDetailDialog(
            dateStr = dayDialogDate!!, state = state, app = resolvedApp,
            onDismiss = { dayDialogDate = null }, toast = toast
        )
    }
}

/** Scores shared by the grid and the this-week strip for a given mode. */
private fun buildHeatScores(state: AppState, mode: String): Map<String, Int> {
    val sets = mutableMapOf<String, Int>()
    val meals = mutableMapOf<String, Int>()
    val cis = mutableMapOf<String, Int>()
    state.history.forEach { s -> sets[s.date] = (sets[s.date] ?: 0) + s.totalSets }
    state.checkIns.forEach { c -> cis[c.date] = (cis[c.date] ?: 0) + 1 }
    state.nutritionDays.values.forEach { d -> meals[d.date] = d.meals.size }
    val res = mutableMapOf<String, Int>()
    (sets.keys + meals.keys + cis.keys).forEach { d ->
        val v = when (mode) {
            "train" -> sets[d] ?: 0
            "diet" -> (meals[d] ?: 0) * 4
            else -> (sets[d] ?: 0) + (cis[d] ?: 0) * 3 + (if ((meals[d] ?: 0) > 0) (meals[d] ?: 0) * 2 + 2 else 0)
        }
        if (v > 0) res[d] = v
    }
    return res
}

private fun heatLevel(score: Int, mode: String): Int = when {
    score <= 0 -> 0
    mode == "diet" -> when { score < 4 -> 1; score < 8 -> 2; score < 16 -> 3; else -> 4 }
    mode == "train" -> when { score <= 4 -> 1; score <= 9 -> 2; score <= 15 -> 3; else -> 4 }
    else -> when { score < 10 -> 1; score < 25 -> 2; score < 45 -> 3; else -> 4 }
}

private fun heatColors(palette: FitPalette, accent: Color): List<Color> {
    val base = accent
    return if (palette.isDark) {
        listOf(palette.surfaceAlt, base.copy(alpha = 0.25f), base.copy(alpha = 0.5f), base.copy(alpha = 0.8f), base)
    } else {
        listOf(palette.surfaceAlt, base.copy(alpha = 0.22f), base.copy(alpha = 0.45f), base.copy(alpha = 0.70f), base)
    }
}
