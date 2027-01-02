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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.LogicV2
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.theme.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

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
    var expanded by rememberSaveable { mutableStateOf(false) }
    var dayDialogDate by remember { mutableStateOf<String?>(null) }
    var selectedDate by remember { mutableStateOf(LocalDate.now().toString()) }

    // V2.10.0: distinguish heatmap modes by color — 综合活跃 green / 训练数据 blue / 饮食打卡 amber-orange
    val accentColor = when (mode) {
       "train" -> Color(0xFF3B82F6)
       "diet" -> Color(0xFFB45309)
        else -> palette.accent
    }
    val colors = heatColors(palette, accentColor)

    SectionCard(modifier = modifier, contentPadding = PaddingValues(14.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(if (expanded) "坚持打卡热力图" else "训练热力图", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text("累计活跃 $activeDays 天 · 每天训练、记餐或打卡都会点亮", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) {
                Text(if (expanded) "收起 ▴" else "完整热力图 ▾", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText)
            }
        }

        if (!expanded) {
            // V2.26: home-page heatmap is a real 13-week contribution grid again (quarter view; full year behind the toggle).
            val today = LocalDate.now()
            val weekMonday = remember(today) { today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
            val startMonday = remember(weekMonday) { weekMonday.minusWeeks(12) }
            val compactScores = remember(state.history, state.checkIns, state.nutritionDays) {
                val sets = mutableMapOf<String, Int>()
                val meals = mutableMapOf<String, Int>()
                val cis = mutableMapOf<String, Int>()
                state.history.forEach { s -> sets[s.date] = (sets[s.date] ?: 0) + s.totalSets }
                state.checkIns.forEach { c -> cis[c.date] = (cis[c.date] ?: 0) + 1 }
                state.nutritionDays.values.forEach { d -> meals[d.date] = d.meals.size }
                val res = mutableMapOf<String, Int>()
                (sets.keys + meals.keys + cis.keys).forEach { d ->
                    val v = (sets[d] ?: 0) + (cis[d] ?: 0) * 3 + (if ((meals[d] ?: 0) > 0) (meals[d] ?: 0) * 2 + 2 else 0)
                    if (v > 0) res[d] = v
                }
                res
            }
            val streakDays = remember(state, today) { LogicV2.computeStreak(state, today) }
            val weekActive = remember(state, today, compactScores) {
                (0 until 7).count { i -> val d = weekMonday.plusDays(i.toLong()); !d.isAfter(today) && (compactScores[d.toString()] ?: 0) > 0 }
            }
            val gap = 3.dp
            val weekCount = 13
            Spacer(Modifier.height(4.dp))
            // V2.27: cells stretch to fill the card width (no blank strip on the right), and month labels are measured
            // unbounded so "11月" is never clipped by a single 20dp column.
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
                                        Text("${monthLabel}月", fontSize = 10.sp, color = palette.onSurfaceVariant, maxLines = 1, softWrap = false)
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
                                    if (r == 0 || r == 2 || r == 4) Text(listOf("一", "二", "三", "四", "五", "六", "日")[r], fontSize = 10.sp, color = palette.onSurfaceVariant)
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
                                    val sc = compactScores[ds] ?: 0
                                    val level = when { future || sc == 0 -> 0; sc < 10 -> 1; sc < 25 -> 2; sc < 45 -> 3; else -> 4 }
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
            // V2.26: the old default 7-day strip is fused into the heatmap as a zoomed-in "本周" row — no click/switch needed.
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("本周", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.weight(1f))
                Text("本周 $weekActive / 7 天 · 点格子看当日明细 / 补记", fontSize = 10.5.sp, color = palette.onSurfaceVariant)
            }
            Spacer(Modifier.height(5.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0 until 7) {
                    val d = weekMonday.plusDays(i.toLong())
                    val ds = d.toString()
                    val future = d.isAfter(today)
                    val sc = compactScores[ds] ?: 0
                    val level = when { future || sc == 0 -> 0; sc < 10 -> 1; sc < 25 -> 2; sc < 45 -> 3; else -> 4 }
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
                            modifier = Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(8.dp))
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
                            if (!future && sc > 0) {
                                Text(
                                    when { setsToday > 0 -> "练"; mealsToday > 0 -> "餐"; else -> "卡" },
                                    fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                                    color = if (level >= 3) Color.White else palette.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            if (isToday) "今天" else listOf("一", "二", "三", "四", "五", "六", "日")[i],
                            fontSize = 10.5.sp,
                            fontWeight = if (isToday || isSel) FontWeight.Bold else FontWeight.Normal,
                            color = if (isToday) palette.accentSoftText else palette.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("近 13 周 · 连续 $streakDays 天", fontSize = 10.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("少", fontSize = 10.5.sp, color = palette.onSurfaceVariant)
                    Spacer(Modifier.width(3.dp))
                    colors.forEach { c ->
                        Box(modifier = Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(c))
                        Spacer(Modifier.width(2.dp))
                    }
                    Text("多", fontSize = 10.5.sp, color = palette.onSurfaceVariant)
                }
            }
        } else {
            Spacer(Modifier.height(8.dp))
            SegmentedControl(
                options = listOf("all" to "综合活跃", "train" to "训练数据", "diet" to "饮食打卡"),
                selectedKey = mode, onSelect = { mode = it }
            )
            Spacer(Modifier.height(8.dp))

            // Easy-to-tap last 7 days chips (no need to hit tiny 14dp squares to inspect a date)
            HorizontalChipRow {
                for (i in 0..6) {
                    val d = LocalDate.now().minusDays(i.toLong())
                    val label = when (i) { 0 -> "今天"; 1 -> "昨天"; else -> "${d.monthValue}/${d.dayOfMonth}" }
                    ChoiceChipSimple(label, false, { selectedDate = d.toString(); dayDialogDate = d.toString() })
                }
            }
            Spacer(Modifier.height(6.dp))

            ContributionHeatmapCanvas(state = state, mode = mode, colors = colors, selectedDate = selectedDate, onSelectDate = { ds ->
                selectedDate = ds
                dayDialogDate = ds
            })
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (mode) { "train" -> "按训练组数着色 · 点格子看明细/补记" ; "diet" -> "按记餐顿数着色 · 点格子看明细/补记" ; else -> "训练/记餐/打卡点亮 · 点格子看详情" },
                    fontSize = 11.sp, color = palette.onSurfaceVariant, modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("少", fontSize = 11.sp, color = palette.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    colors.forEach { c ->
                        Box(modifier = Modifier.size(11.dp).padding(1.dp).clip(RoundedCornerShape(2.dp)).background(c))
                        Spacer(Modifier.width(2.dp))
                    }
                    Text("多", fontSize = 11.sp, color = palette.onSurfaceVariant)
                }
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

private fun heatColors(palette: FitPalette, accent: Color): List<Color> {
    val base = accent
    return if (palette.isDark) {
        listOf(palette.surfaceAlt, base.copy(alpha = 0.25f), base.copy(alpha = 0.5f), base.copy(alpha = 0.8f), base)
    } else {
        listOf(palette.surfaceAlt, base.copy(alpha = 0.22f), base.copy(alpha = 0.45f), base.copy(alpha = 0.70f), base)
    }
}

@Composable
fun ContributionHeatmapCanvas(
    state: AppState,
    mode: String = "all",
    colors: List<Color>? = null,
    selectedDate: String? = null,
    onSelectDate: ((String) -> Unit)? = null
) {
    val palette = LocalFitPalette.current
    val today = LocalDate.now()
    val endSunday = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    val startMonday = endSunday.minusWeeks(25).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    val scores = remember(state.history, state.checkIns, state.nutritionDays, mode) {
        val sets = mutableMapOf<String, Int>()
        val meals = mutableMapOf<String, Int>()
        val cis = mutableMapOf<String, Int>()
        val water = mutableMapOf<String, Int>()
        state.history.forEach { s -> sets[s.date] = (sets[s.date] ?: 0) + s.totalSets }
        state.checkIns.forEach { c -> cis[c.date] = (cis[c.date] ?: 0) + 1 }
        state.nutritionDays.values.forEach { d -> meals[d.date] = d.meals.size; water[d.date] = d.waterMl }
        val res = mutableMapOf<String, Int>()
        (sets.keys + meals.keys + cis.keys + water.keys).forEach { d ->
            val v = when (mode) {
               "train" -> sets[d] ?: 0
               "diet" -> (meals[d] ?: 0) * 4
                else -> (sets[d] ?: 0) + (cis[d] ?: 0) * 3 + (if ((meals[d] ?: 0) > 0 || (water[d] ?: 0) > 0) (meals[d] ?: 0) * 2 + 2 else 0)
            }
            if (v > 0) res[d] = v
        }
        res
    }

    val cellColors = colors ?: heatColors(palette, palette.accent)
    val scrollState = rememberScrollState(initial = Int.MAX_VALUE)
    var internalSelected by remember { mutableStateOf(today.toString()) }
    val sel = selectedDate ?: internalSelected

    // Only label real month-start weeks (never fabricate a partial month label at column 0)
    val weeks = remember(startMonday, today) {
        val list = mutableListOf<Pair<LocalDate, Int>>()
        var ws = startMonday
        while (!ws.isAfter(endSunday)) {
            var labelMonth = 0
            for (i in 0 until 7) {
                val day = ws.plusDays(i.toLong())
                if (!day.isAfter(today) && day.dayOfMonth == 1) { labelMonth = day.monthValue; break }
            }
            list.add(Pair(ws, labelMonth))
            ws = ws.plusWeeks(1)
        }
        list
    }

    Row(modifier = Modifier.fillMaxWidth()) {
        // Weekday labels strictly 18.dp pitch to match grid cells (no cumulative drift)
        Column(modifier = Modifier.width(20.dp).padding(top = 20.dp)) {
            for (r in 0 until 7) {
                Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                    if (r == 0 || r == 2 || r == 4) {
                        Text(listOf("一", "二", "三", "四", "五", "六", "日")[r], fontSize = 11.sp, color = palette.onSurfaceVariant)
                    }
                }
            }
        }
        Spacer(Modifier.width(2.dp))

        Row(modifier = Modifier.weight(1f).horizontalScroll(scrollState)) {
            weeks.forEach { (ws, labelMonth) ->
                // Fixed 18.dp width prevents wide month text ("10月"/"12月") from stretching a week column
                Column(modifier = Modifier.width(18.dp)) {
                    Box(modifier = Modifier.height(20.dp).wrapContentSize(align = Alignment.TopStart, unbounded = true), contentAlignment = Alignment.CenterStart) {
                        if (labelMonth > 0) {
                            Text("${labelMonth}月", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.onSurfaceVariant, maxLines = 1, softWrap = false)
                        }
                    }
                    for (r in 0 until 7) {
                        val date = ws.plusDays(r.toLong())
                        val ds = date.toString()
                        val future = date.isAfter(today)
                        val sc = scores[ds] ?: 0
                        val level = when {
                            future || sc == 0 -> 0
                            mode == "diet" -> when { sc < 4 -> 1; sc < 8 -> 2; sc < 16 -> 3; else -> 4 }
                            mode == "train" -> when { sc <= 4 -> 1; sc <= 9 -> 2; sc <= 15 -> 3; else -> 4 }
                            else -> when { sc < 10 -> 1; sc < 25 -> 2; sc < 45 -> 3; else -> 4 }
                        }
                        val isSelected = sel == ds && !future
                        Box(
                            modifier = Modifier.size(18.dp).clip(RoundedCornerShape(3.dp)).clickable(enabled = !future) {
                                internalSelected = ds
                                onSelectDate?.invoke(ds)
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier.size(14.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(if (future) Color.Transparent else cellColors[level])
                                    .then(if (isSelected) Modifier.border(2.dp, if (palette.isDark) Color(0xFFFDE047) else palette.onSurface, RoundedCornerShape(4.dp)) else Modifier)
                            )
                        }
                    }
                }
            }
        }
    }
}
