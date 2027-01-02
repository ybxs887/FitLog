package com.personal.fitlog.ui.plugins

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.CycleSummary
import com.personal.fitlog.core.CycleTrackerEngine
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.CycleTrackerData
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.cos
import kotlin.math.sin

/**
 * V2.18.0: official Tier-1 plugin cycle_tracker screen — modern animated cycle ring, phase timeline,
 * forecast, local history and opt-in aggregate AI sharing.
 * Host-controlled sensitive data: local only, never readable by third-party plugins.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CycleTrackerScreen(
    state: AppState,
    app: FitApplication,
    onBack: () -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    val saved = state.cycleTracker
    var lastStart by rememberSaveable { mutableStateOf(saved.lastPeriodStart) }
    var cycleLen by rememberSaveable { mutableIntStateOf(saved.cycleLengthDays.coerceIn(21, 45)) }
    var periodLen by rememberSaveable { mutableIntStateOf(saved.periodLengthDays.coerceIn(2, 10)) }
    var share by rememberSaveable { mutableStateOf(saved.sharePhaseWithAi) }
    var history by remember { mutableStateOf(saved.history) }
    var err by remember { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val savedClean = remember(saved) { CycleTrackerEngine.sanitize(saved) }
    val localData = remember(lastStart, cycleLen, periodLen, share, history) {
        CycleTrackerEngine.sanitize(CycleTrackerData(lastStart, periodLen, cycleLen, share, history))
    }
    val summary = remember(localData, today.toString()) { CycleTrackerEngine.summarize(localData, today) }
    val dirty = localData != savedClean
    // Unsaved edits: confirm before discarding (manual date picker / cycle length changes are easy to lose).
    BackHandler(enabled = dirty) { showLeaveConfirm = true }

    // Animations: ring progress, phase color crossfade, marker pulse
    val ringTarget = summary?.let { (it.cycleDay.toFloat() / it.cycleLengthDays.coerceAtLeast(1)).coerceIn(0f, 1f) } ?: 0f
    val ringProgress by animateFloatAsState(targetValue = ringTarget, animationSpec = tween(950, easing = FastOutSlowInEasing), label = "cycleRingProgress")
    val phaseColor by animateColorAsState(targetValue = cyclePhaseColor(summary?.phase), animationSpec = tween(520), label = "cyclePhaseColor")
    val pulse by rememberInfiniteTransition(label = "cyclePulse").animateFloat(
        initialValue = 0.58f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1150, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "cyclePulseAlpha"
    )
    val shareBg by animateColorAsState(targetValue = if (share) palette.accentSoft else palette.surface, animationSpec = tween(300), label = "cycleShareBg")

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { if (dirty) showLeaveConfirm = true else onBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface) }
            Column(modifier = Modifier.weight(1f)) {
                Text("经期与周期", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text("官方插件 · 本机私密 · 阶段估算仅供参考", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Surface(color = palette.accentSoft, shape = RoundedCornerShape(99.dp), modifier = Modifier.padding(end = 10.dp)) {
                Text("仅本机", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "cycle_hero") {
                CycleHeroCard(
                    summary = summary,
                    progress = ringProgress,
                    phaseColor = phaseColor,
                    pulse = pulse,
                    palette = palette,
                    onSetToday = {
                        val s = today.toString()
                        lastStart = s
                        err = ""
                        history = (listOf(s) + history).distinct().take(24)
                    }
                )
            }
            if (summary != null) {
                item(key = "cycle_timeline") {
                    CycleTimelineCard(summary = summary, progress = ringProgress, phaseColor = phaseColor, pulse = pulse, palette = palette)
                }
                item(key = "cycle_basis") {
                    val warnBg = if (summary.isIrregular) Color(0xFFFFF4E5) else palette.surfaceAlt
                    val warnFg = if (summary.isIrregular) Color(0xFF8A3B00) else palette.onSurfaceVariant
                    Surface(color = warnBg, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                when {
                                    summary.isIrregular -> "预测依据 · 周期偏不规律（仅参考）"
                                    summary.predictedFromHistory -> "预测依据 · 按你的历史周期计算"
                                    else -> "预测依据 · 按设置周期估算"
                                },
                                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (summary.isIrregular) warnFg else palette.onSurface
                            )
                            Text(summary.note, fontSize = 11.5.sp, color = warnFg, lineHeight = 17.sp)
                        }
                    }
                }
            }
            item(key = "cycle_input") {
                SectionCard(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("记录与调整", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        Text("最近一次经期开始日", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SoftTextField(value = lastStart, onValueChange = { lastStart = it.take(10); err = "" }, label = { Text("YYYY-MM-DD") }, singleLine = true, modifier = Modifier.weight(1f))
                            TonalButton(onClick = {
                                val s = today.toString()
                                lastStart = s; err = ""
                                history = (listOf(s) + history).distinct().take(24)
                            }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp), modifier = Modifier.heightIn(min = 48.dp)) { Text("今天", fontSize = 12.sp) }
                            TonalButton(onClick = { showDatePicker = true }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp), modifier = Modifier.heightIn(min = 48.dp)) { Text("选日期", fontSize = 12.sp) }
                        }
                        Text("平均周期长度", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                        HorizontalChipRow {
                            listOf(21, 24, 26, 28, 30, 32, 35).forEach { n -> ChoiceChipSimple("${n}天", cycleLen == n, { cycleLen = n }) }
                        }
                        Text("经期持续天数", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                        HorizontalChipRow {
                            listOf(3, 4, 5, 6, 7, 8).forEach { n -> ChoiceChipSimple("${n}天", periodLen == n, { periodLen = n }) }
                        }
                        if (err.isNotBlank()) Text(err, fontSize = 11.5.sp, color = FitRed)
                    }
                }
            }
            item(key = "cycle_ai_share") {
                Surface(
                    color = shareBg,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, if (share) palette.accent.copy(alpha = 0.45f) else palette.outline.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("✨", fontSize = 20.sp, modifier = Modifier.padding(end = 10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("允许 AI 参考周期阶段", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                            Text(
                                if (share) "已开启：仅发送周期第几天 / 阶段 / 平均周期长度，不含原始日期、历史与备注。"
                                else "默认关闭。开启后 AI 才能参考阶段，仅用聚合信息，不发送原始日期、历史与备注。",
                                fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp
                            )
                        }
                        Switch(checked = share, onCheckedChange = { share = it })
                    }
                }
            }
            item(key = "cycle_history_title") {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("历史经期开始日", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Text("  ${localData.history.size}/24", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text("只保存在本机", fontSize = 10.5.sp, color = palette.accentSoftText, fontWeight = FontWeight.SemiBold)
                }
            }
            if (localData.history.isEmpty()) {
                item(key = "cycle_history_empty") { EmptyBoxHint("还没有历史记录；保存最近一次经期开始日后会自动记入历史。") }
            } else {
                items(localData.history.size, key = { i -> "cycle_h_${localData.history[i]}_$i" }) { i ->
                    val d = localData.history[i]
                    val isLast = d == localData.lastPeriodStart
                    SectionCard(contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(99.dp)).background(phaseColor))
                            Text(d, fontSize = 12.5.sp, fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium, color = palette.onSurface, modifier = Modifier.weight(1f).padding(start = 9.dp))
                            if (isLast) TagPill("最近一次", bg = palette.accentSoft, fg = palette.accentSoftText)
                            TextButton(onClick = {
                                history = history.filterNot { it == d }
                                if (lastStart == d) lastStart = history.firstOrNull().orEmpty()
                            }) { Text("移除", fontSize = 11.5.sp, color = FitRed) }
                        }
                    }
                }
            }
            item(key = "cycle_privacy") {
                Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("🔒 隐私与安全", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        Text("• 数据只保存在本机，由 FitLog 统一管控，第三方插件无法读取；AI 共享默认关闭，开启后也只发送周期天数/阶段/平均周期长度。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                        Text("• 周期与排卵期均为估算，不用于诊断、避孕或医疗决策；异常出血、停经、经期过长或持续疼痛请及时就医。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                        Text("• 避孕请使用可靠的医学避孕方式（如避孕套、短效避孕药、宫内节育器等），不要依赖日历推算；本插件不提供紧急避孕或用药建议。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                    }
                }
            }
            item(key = "cycle_save") {
                val dateOk = CycleTrackerEngine.parseDate(localData.lastPeriodStart)?.let { !it.isAfter(today) } == true
                val canSave = localData.lastPeriodStart.isBlank() || dateOk
                if (!canSave) Text("经期开始日不能晚于今天，请检查日期格式 YYYY-MM-DD。", fontSize = 11.5.sp, color = FitRed)
                PrimaryButton(
                    onClick = {
                        if (!canSave) { err = "日期无效"; return@PrimaryButton }
                        val clean = CycleTrackerEngine.sanitize(localData)
                        repo.update { it.copy(cycleTracker = clean) }
                        lastStart = clean.lastPeriodStart
                        history = clean.history
                        toast("已保存周期记录到本机（仅本地保存）")
                    },
                    enabled = canSave,
                    modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp)
                ) { Text("保存周期记录（仅本机）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showDatePicker) {
        val todayUtcEnd = today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val initMillis = CycleTrackerEngine.parseDate(lastStart)?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
            ?.coerceAtMost(today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            ?: today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val dpState = rememberDatePickerState(
            initialSelectedDateMillis = initMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis < todayUtcEnd
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dpState.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        if (!d.isAfter(today)) { lastStart = d.toString(); err = "" }
                    }
                    showDatePicker = false
                }) { Text("确定", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("取消", fontSize = 13.sp) } }
        ) {
            DatePicker(
                state = dpState,
                title = { Text("选择最近一次经期开始日", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 12.dp)) },
                showModeToggle = false
            )
        }
    }

    if (showLeaveConfirm) {
        val canSaveNow = CycleTrackerEngine.parseDate(localData.lastPeriodStart)?.let { !it.isAfter(today) } == true
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            title = { Text("还有未保存的修改", fontWeight = FontWeight.Bold) },
            text = { Text("你修改了经期开始日、周期长度或 AI 共享设置；直接返回会丢弃这些修改。", fontSize = 12.5.sp, lineHeight = 18.sp) },
            confirmButton = {
                PrimaryButton(onClick = {
                    if (!canSaveNow) { showLeaveConfirm = false; err = "日期无效，请先修正"; return@PrimaryButton }
                    val clean = CycleTrackerEngine.sanitize(localData)
                    repo.update { it.copy(cycleTracker = clean) }
                    lastStart = clean.lastPeriodStart
                    history = clean.history
                    showLeaveConfirm = false
                    toast("已保存周期记录到本机（仅本地保存）")
                    onBack()
                }, shape = RoundedCornerShape(12.dp)) { Text("保存并返回", fontSize = 12.5.sp) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showLeaveConfirm = false }) { Text("继续编辑", fontSize = 12.5.sp) }
                    TextButton(onClick = { showLeaveConfirm = false; onBack() }) { Text("放弃修改", fontSize = 12.5.sp, color = FitRed) }
                }
            }
        )
    }
}

@Composable
private fun CycleHeroCard(
    summary: CycleSummary?,
    progress: Float,
    phaseColor: Color,
    pulse: Float,
    palette: FitPalette,
    onSetToday: () -> Unit
) {
    val light = !palette.isDark
    val bg = if (light) Brush.linearGradient(listOf(Color(0xFFFFE4EC), Color(0xFFFFF4EA)))
    else Brush.linearGradient(listOf(Color(0xFF3B2233), Color(0xFF2A2030)))
    val onCard = if (light) Color(0xFF38222D) else Color(0xFFF8F1F6)
    val sub = if (light) Color(0xFF8A6676) else Color(0xFFC9B5C4)
    Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(bg).padding(16.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("周期环", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = onCard)
                    Text(
                        if (summary != null) "周期第 ${summary.cycleDay} 天 / 共 ${summary.cycleLengthDays} 天"
                        else "记录开始日后自动生成周期环",
                        fontSize = 11.sp, color = sub
                    )
                }
                Surface(color = phaseColor.copy(alpha = 0.16f), shape = RoundedCornerShape(99.dp)) {
                    Text(
                        summary?.phase ?: "未记录",
                        fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = phaseColor,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Box(modifier = Modifier.size(206.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 15.dp.toPx()
                    val inset = stroke / 2f + 4.dp.toPx()
                    val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                    val topLeft = Offset(inset, inset)
                    val track = if (light) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.10f)
                    drawArc(color = track, startAngle = -90f, sweepAngle = 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(width = stroke, cap = StrokeCap.Round))
                    // subtle inner guide ring
                    val innerInset = inset + stroke * 1.75f
                    drawArc(
                        color = phaseColor.copy(alpha = 0.12f), startAngle = -90f, sweepAngle = 360f, useCenter = false,
                        topLeft = Offset(innerInset, innerInset),
                        size = Size(size.width - innerInset * 2f, size.height - innerInset * 2f),
                        style = Stroke(width = stroke * 0.28f, cap = StrokeCap.Round)
                    )
                    val p = progress.coerceIn(0f, 1f)
                    if (summary != null && p > 0f) {
                        drawArc(color = phaseColor, startAngle = -90f, sweepAngle = 360f * p, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(width = stroke, cap = StrokeCap.Round))
                    }
                    if (summary != null) {
                        val radius = arcSize.width / 2f
                        val angle = Math.toRadians((-90.0 + 360.0 * p).toDouble())
                        val c = Offset(size.width / 2f + radius * cos(angle).toFloat(), size.height / 2f + radius * sin(angle).toFloat())
                        drawCircle(color = phaseColor.copy(alpha = 0.26f * pulse), radius = 17.dp.toPx() * pulse, center = c)
                        drawCircle(color = Color.White, radius = 8.5.dp.toPx(), center = c)
                        drawCircle(color = phaseColor, radius = 4.8.dp.toPx(), center = c)
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (summary != null) {
                        Text("周期第", fontSize = 11.sp, color = sub, fontWeight = FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${summary.cycleDay}", fontSize = 50.sp, lineHeight = 52.sp, fontWeight = FontWeight.Black, color = phaseColor)
                            Text(" 天", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = onCard, modifier = Modifier.padding(bottom = 8.dp))
                        }
                        val daysLeft = (summary.cycleLengthDays - summary.cycleDay + 1).coerceAtLeast(1)
                        Text("预计 $daysLeft 天后下次经期", fontSize = 11.sp, color = sub)
                    } else {
                        Text("🌸", fontSize = 34.sp)
                        Text("还没有周期记录", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = onCard)
                        Text("填写开始日，自动估算阶段", fontSize = 11.sp, color = sub)
                        Spacer(Modifier.height(8.dp))
                        TonalButton(onClick = onSetToday) { Text("今天开始", fontSize = 12.sp) }
                    }
                }
            }
            if (summary != null) {
                Surface(color = Color.White.copy(alpha = if (light) 0.74f else 0.10f), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(cyclePhaseEmoji(summary.phase), fontSize = 20.sp, modifier = Modifier.padding(end = 10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("阶段小建议", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = phaseColor)
                            Text(cyclePhaseTip(summary.phase), fontSize = 11.5.sp, color = onCard, lineHeight = 16.5.sp)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                val basis = when {
                    summary.isIrregular -> "按历史平均 ${summary.cycleLengthDays} 天估算，波动约 ${summary.cycleVariabilityDays} 天 · 仅供参考"
                    summary.predictedFromHistory -> "按近 ${summary.cyclesUsed} 个周期平均 ${summary.cycleLengthDays} 天估算"
                    else -> "按设置 ${summary.cycleLengthDays} 天估算 · 记录更多周期后更准"
                }
                Text("预计下次经期：${summary.nextPeriodDate}（$basis）", fontSize = 11.sp, color = sub, textAlign = TextAlign.Center, lineHeight = 15.sp)
            }
        }
    }
}

@Composable
private fun CycleTimelineCard(summary: CycleSummary, progress: Float, phaseColor: Color, pulse: Float, palette: FitPalette) {
    val cycleLen = summary.cycleLengthDays.coerceAtLeast(1)
    val periodEnd = summary.periodLengthDays.coerceIn(1, cycleLen)
    val ovDay = (cycleLen - 14).coerceIn(8, cycleLen - 6)
    val ovStart = (ovDay - 1).coerceAtLeast(periodEnd).coerceAtMost(cycleLen)
    val ovEnd = (ovDay + 1).coerceAtLeast(ovStart).coerceAtMost(cycleLen)
    val marker by animateFloatAsState(
        targetValue = ((summary.cycleDay - 1).toFloat() / (cycleLen - 1).coerceAtLeast(1)).coerceIn(0f, 1f),
        animationSpec = tween(850, easing = FastOutSlowInEasing), label = "cycleTimelineMarker"
    )
    val colPeriod = Color(0xFFBE123C)
    val colFollicular = Color(0xFF047857)
    val colOvulation = Color(0xFFB45309)
    val colLuteal = Color(0xFF6D28D9)
    SectionCard(contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("周期阶段时间轴", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
                Text("今天 · 第 ${summary.cycleDay} 天", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = phaseColor)
            }
            Canvas(modifier = Modifier.fillMaxWidth().height(30.dp)) {
                val w = size.width; val h = 11.dp.toPx(); val y = (size.height - h) / 2f
                val gap = 2.dp.toPx(); val radius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                fun x(day: Int) = w * (day.toFloat() / cycleLen.toFloat()).coerceIn(0f, 1f)
                fun seg(from: Int, to: Int, color: Color) {
                    val left = x(from); val right = x(to)
                    if (right - left > 1f) drawRoundRect(color = color, topLeft = Offset(left + (if (from > 0) gap else 0f), y), size = Size((right - left - gap).coerceAtLeast(1f), h), cornerRadius = radius)
                }
                seg(0, periodEnd, colPeriod)
                seg(periodEnd, ovStart, colFollicular)
                seg(ovStart, ovEnd, colOvulation)
                seg(ovEnd, cycleLen, colLuteal)
                val mx = (w * marker).coerceIn(6.dp.toPx(), w - 6.dp.toPx())
                drawCircle(color = phaseColor.copy(alpha = 0.30f * pulse), radius = 10.dp.toPx() * pulse, center = Offset(mx, size.height / 2f))
                drawCircle(color = Color.White, radius = 6.dp.toPx(), center = Offset(mx, size.height / 2f))
                drawCircle(color = phaseColor, radius = 3.5.dp.toPx(), center = Offset(mx, size.height / 2f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(
                    Triple("月经期", colPeriod, summary.phase.contains("月经")),
                    Triple("卵泡期", colFollicular, summary.phase.contains("卵泡")),
                    Triple("排卵期", colOvulation, summary.phase.contains("排卵")),
                    Triple("黄体期", colLuteal, summary.phase.contains("黄体"))
                ).forEach { (label, color, active) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(7.dp).clip(RoundedCornerShape(99.dp)).background(color))
                        Text(label, fontSize = 10.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, color = if (active) palette.onSurface else palette.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun cyclePhaseColor(phase: String?): Color = when {
    phase == null -> Color(0xFFBE185D)
    phase.contains("月经") -> Color(0xFFBE123C)
    phase.contains("排卵") -> Color(0xFFB45309)
    phase.contains("卵泡") -> Color(0xFF047857)
    else -> Color(0xFF6D28D9)
}

private fun cyclePhaseEmoji(phase: String): String = when {
    phase.contains("月经") -> "🌸"
    phase.contains("排卵") -> "⚡"
    phase.contains("卵泡") -> "🌱"
    else -> "🌙"
}

private fun cyclePhaseTip(phase: String): String = when {
    phase.contains("月经") -> "经期以轻量活动、拉伸和充足睡眠为主，训练强度听身体的感受。"
    phase.contains("排卵") -> "状态通常不错，可安排力量或强度课，记得充分热身与补水。"
    phase.contains("卵泡") -> "精力逐步回升，适合渐进超负荷，可以适当提高一点训练量。"
    else -> "黄体期注意休息与补水，训练量可适度收敛，保证睡眠质量。"
}
