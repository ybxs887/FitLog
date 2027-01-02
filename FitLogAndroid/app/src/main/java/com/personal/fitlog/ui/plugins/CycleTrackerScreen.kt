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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Lock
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
import kotlin.math.roundToInt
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
    var periodEnd by rememberSaveable { mutableStateOf(saved.periodEndDate) }
    var ongoing by rememberSaveable { mutableStateOf(saved.isOngoing) }
    var flow by rememberSaveable { mutableStateOf(saved.flow) }
    var symptoms by remember { mutableStateOf(saved.symptoms) }
    var tempText by rememberSaveable { mutableStateOf(saved.temperatureC?.let { com.personal.fitlog.core.Engine.formatNum(it, 1) } ?: "") }
    var medication by rememberSaveable { mutableStateOf(saved.medication) }
    var notes by rememberSaveable { mutableStateOf(saved.notes) }
    var moreOpen by rememberSaveable { mutableStateOf(saved.symptoms.isNotEmpty() || saved.temperatureC != null || saved.medication.isNotBlank() || saved.notes.isNotBlank()) }
    var showCalcInfo by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val savedClean = remember(saved) { CycleTrackerEngine.sanitize(saved) }
    val localData = remember(lastStart, cycleLen, periodLen, share, history, periodEnd, ongoing, flow, symptoms, tempText, medication, notes, saved.periodLogs) {
        CycleTrackerEngine.sanitize(
            CycleTrackerData(
                lastPeriodStart = lastStart, periodLengthDays = periodLen, cycleLengthDays = cycleLen,
                sharePhaseWithAi = share, history = history, periodEndDate = periodEnd, isOngoing = ongoing,
                flow = flow, symptoms = symptoms, temperatureC = tempText.trim().toDoubleOrNull(),
                medication = medication, notes = notes, periodLogs = saved.periodLogs
            )
        )
    }
    val summary = remember(localData, today.toString()) { CycleTrackerEngine.summarize(localData, today) }
    val dirty = localData != savedClean
    // Unsaved edits: confirm before discarding (manual date picker / cycle length changes are easy to lose).
    BackHandler(enabled = dirty) { showLeaveConfirm = true }

    // V2.25: single save path used by both the fixed bottom bar and the unsaved-leave dialog; also archives per-period log.
    fun persistCurrent(): Boolean {
        val dateOk = CycleTrackerEngine.parseDate(localData.lastPeriodStart)?.let { !it.isAfter(today) } == true
        if (localData.lastPeriodStart.isNotBlank() && !dateOk) { err = "经期开始日不能晚于今天，请检查日期格式 YYYY-MM-DD"; return false }
        val baseClean = CycleTrackerEngine.sanitize(localData)
        val curLog = com.personal.fitlog.model.CyclePeriodLog(
            startDate = baseClean.lastPeriodStart, endDate = baseClean.periodEndDate, flow = baseClean.flow,
            symptoms = baseClean.symptoms, temperatureC = baseClean.temperatureC,
            medication = baseClean.medication, notes = baseClean.notes
        )
        val clean = CycleTrackerEngine.sanitize(baseClean.copy(periodLogs = listOf(curLog) + baseClean.periodLogs.filterNot { it.startDate == baseClean.lastPeriodStart }))
        repo.update { it.copy(cycleTracker = clean) }
        lastStart = clean.lastPeriodStart; history = clean.history
        periodEnd = clean.periodEndDate; ongoing = clean.isOngoing; flow = clean.flow
        symptoms = clean.symptoms; tempText = clean.temperatureC?.let { com.personal.fitlog.core.Engine.formatNum(it, 1) } ?: ""
        medication = clean.medication; notes = clean.notes; err = ""
        return true
    }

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
                Text("仅本机 · 周期 / 排卵 / 易孕期均为估算，不用于避孕或诊断", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Surface(color = palette.accentSoft, shape = RoundedCornerShape(99.dp), modifier = Modifier.padding(end = 10.dp)) {
                Text("本机私密", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "cycle_hero") {
                CycleHeroCard(
                    summary = summary,
                    progress = ringProgress,
                    phaseColor = phaseColor,
                    pulse = pulse,
                    palette = palette,
                    adviceText = summary?.let { CycleTrackerEngine.phaseAdvice(it, localData) } ?: "",
                    onShowCalc = { showCalcInfo = true },
                    onSetToday = {
                        val s = today.toString()
                        lastStart = s
                        err = ""
                        history = (listOf(s) + history).distinct().take(24)
                    }
                )
            }
            item(key = "cycle_stats") {
                val intervals = remember(localData) { CycleTrackerEngine.cycleIntervals(localData) }
                val avgCycle = if (intervals.isNotEmpty()) intervals.average().roundToInt() else localData.cycleLengthDays
                val avgPeriod = summary?.effectivePeriodLengthDays ?: localData.periodLengthDays
                val regularity = when {
                    summary == null -> "—"
                    summary.isIrregular -> "偏不规律"
                    summary.confidence == "high" -> "规律"
                    intervals.size >= 2 -> "波动 ${summary.cycleVariabilityDays} 天"
                    else -> "记录不足 3 周期"
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CycleStatTile("平均周期", "${avgCycle}天", "共 ${intervals.size} 个间隔", Modifier.weight(1f))
                    CycleStatTile("经期长度", "${avgPeriod}天", if (localData.isOngoing) "经期中（已持续）" else "本次记录", Modifier.weight(1f))
                    CycleStatTile("周期记录", "${localData.history.size}次", "规律性 · $regularity", Modifier.weight(1f))
                }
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
                        Text("经期结束日（选填）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SoftTextField(value = periodEnd, onValueChange = { periodEnd = it.take(10); if (it.isNotBlank()) ongoing = false; err = "" }, label = { Text("YYYY-MM-DD（选填）") }, singleLine = true, modifier = Modifier.weight(1f))
                            TonalButton(
                                onClick = { ongoing = !ongoing; if (ongoing) periodEnd = ""; err = "" },
                                containerColor = if (ongoing) palette.buttonBg else palette.surfaceAlt,
                                contentColor = if (ongoing) palette.buttonText else palette.onSurfaceVariant,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp), modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text(if (ongoing) "经期中 ✓" else "仍在经期中", fontSize = 12.sp) }
                        }
                        Text("不填结束日也可以；选「仍在经期中」会按已持续天数计算。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                        Text("经量", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                        HorizontalChipRow {
                            listOf("点滴", "少", "中", "多", "量大").forEach { f -> ChoiceChipSimple(f, flow == f, { flow = if (flow == f) "" else f }) }
                        }
                        Text("平均周期长度", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                        HorizontalChipRow {
                            listOf(21, 24, 26, 28, 30, 32, 35).forEach { n -> ChoiceChipSimple("${n}天", cycleLen == n, { cycleLen = n }) }
                        }
                        Text("有 2 个以上历史周期时，会优先按你的平均周期与最短~最长范围预测；以上为无历史时的参考设置。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                        Text("经期持续天数", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                        HorizontalChipRow {
                            listOf(3, 4, 5, 6, 7, 8).forEach { n -> ChoiceChipSimple("${n}天", periodLen == n, { periodLen = n }) }
                        }
                        Text(
                            if (moreOpen) "收起更多记录（症状 / 体温 / 用药 / 备注）▴" else "更多记录（选填：症状 / 体温 / 用药 / 备注）▾",
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { moreOpen = !moreOpen }.padding(vertical = 6.dp)
                        )
                        if (moreOpen) {
                            Text("经期症状（可多选，仅本机）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                            HorizontalChipRow {
                                listOf("痛经", "腰酸", "头痛", "乏力", "腹胀", "腹泻", "便秘").forEach { s ->
                                    val on = s in symptoms
                                    ChoiceChipSimple(s, on, { symptoms = if (on) symptoms - s else symptoms + s })
                                }
                            }
                            Text("经前 / 情绪与其他", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                            HorizontalChipRow {
                                listOf("乳房胀痛", "胸胀", "食欲变化", "失眠", "情绪波动", "情绪低落").forEach { s ->
                                    val on = s in symptoms
                                    ChoiceChipSimple(s, on, { symptoms = if (on) symptoms - s else symptoms + s })
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SoftTextField(value = tempText, onValueChange = { v -> tempText = v.filter { it.isDigit() || it == '.' }.take(4) }, label = { Text("基础体温 °C（选填）") }, singleLine = true, modifier = Modifier.weight(1f))
                                SoftTextField(value = medication, onValueChange = { medication = it.take(80) }, label = { Text("用药 / 止痛药（选填）") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Text("基础体温参考测法：晨醒后未活动时舌下测量，尽量每天固定时间；单次体温不能判断排卵或黄体功能，仅供趋势参考。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                            SoftTextField(value = notes, onValueChange = { notes = it.take(160) }, label = { Text("备注（选填，如 痛经明显 / 量多）") }, modifier = Modifier.fillMaxWidth(), minLines = 1, maxLines = 3)
                            Text("以上记录只保存在本机，不会发送给 AI 或第三方插件。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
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
                        Surface(color = palette.accentSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.padding(end = 10.dp)) { Icon(Icons.Default.Lock, contentDescription = null, tint = palette.accentSoftText, modifier = Modifier.padding(8.dp).size(18.dp)) }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("允许 AI 参考周期阶段", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                            Text(
                                if (share) "已开启：仅发送周期第几天 / 阶段 / 平均周期长度，不含原始日期、历史与备注。"
                                else "默认关闭。开启后 AI 才能参考阶段，仅用聚合信息，不发送原始日期、历史与备注。",
                                fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp
                            )
                        }
                        Switch(checked = share, onCheckedChange = { share = it })
                    }
                }
            }
            item(key = "cycle_history_title") {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("历史经期开始日", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Text(" ${localData.history.size}/24", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text("只保存在本机", fontSize = 11.5.sp, color = palette.accentSoftText, fontWeight = FontWeight.SemiBold)
                }
            }
            if (localData.history.isEmpty()) {
                item(key = "cycle_history_empty") { EmptyBoxHint("还没有历史记录；保存最近一次经期开始日后会自动记入历史。") }
            } else {
                items(localData.history.size, key = { i -> "cycle_h_${localData.history[i]}_$i" }) { i ->
                    val d = localData.history[i]
                    val isLast = d == localData.lastPeriodStart
                    val log = localData.periodLogs.firstOrNull { it.startDate == d }
                    SectionCard(contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(99.dp)).background(phaseColor))
                            Text(d, fontSize = 13.sp, fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium, color = palette.onSurface, modifier = Modifier.weight(1f).padding(start = 9.dp))
                            if (isLast) TagPill("最近一次", bg = palette.accentSoft, fg = palette.accentSoftText)
                            TextButton(onClick = {
                                // load this archived period into the editor for review/edit
                                lastStart = d
                                periodEnd = log?.endDate.orEmpty()
                                ongoing = isLast && localData.isOngoing
                                flow = log?.flow.orEmpty(); symptoms = log?.symptoms ?: emptyList()
                                tempText = log?.temperatureC?.let { com.personal.fitlog.core.Engine.formatNum(it, 1) } ?: ""
                                medication = log?.medication.orEmpty(); notes = log?.notes.orEmpty()
                                moreOpen = true; err = ""
                            }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("编辑", fontSize = 11.5.sp, color = palette.accentSoftText) }
                            TextButton(onClick = {
                                history = history.filterNot { it == d }
                                if (lastStart == d) lastStart = history.firstOrNull().orEmpty()
                            }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("移除", fontSize = 11.5.sp, color = FitRed) }
                        }
                        if (log != null) {
                            val sd = CycleTrackerEngine.parseDate(log.startDate); val ed = CycleTrackerEngine.parseDate(log.endDate)
                            val len = if (sd != null && ed != null && !ed.isBefore(sd)) java.time.temporal.ChronoUnit.DAYS.between(sd, ed).toInt() + 1 else 0
                            val parts = buildList {
                                if (len > 0) add("经期 $len 天")
                                if (log.flow.isNotBlank()) add("经量${log.flow}")
                                if (log.symptoms.isNotEmpty()) add(log.symptoms.joinToString("、"))
                                if (log.temperatureC != null) add("体温 ${com.personal.fitlog.core.Engine.formatNum(log.temperatureC, 1)}°C")
                                if (log.medication.isNotBlank()) add("用药：${log.medication.take(12)}")
                                if (log.notes.isNotBlank()) add(log.notes.take(20))
                            }
                            if (parts.isNotEmpty()) Text(parts.joinToString(" · "), fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp, modifier = Modifier.padding(start = 17.dp, top = 2.dp))
                        }
                    }
                }
            }
            item(key = "cycle_privacy") {
                Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("隐私与安全", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        Text("• 数据只保存在本机，由 FitLog 统一管控，第三方插件无法读取；AI 共享默认关闭，开启后也只发送周期天数/阶段/平均周期长度。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                        Text("• 周期与排卵期均为估算，不用于诊断、避孕或医疗决策；异常出血、停经、经期过长或持续疼痛请及时就医。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                        Text("• 避孕请使用可靠的医学避孕方式（如避孕套、短效避孕药、宫内节育器等），不要依赖日历推算；本插件不提供紧急避孕或用药建议。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                    }
                }
            }
        }

        // V2.25: fixed bottom save bar — always reachable, never clipped by the system navigation bar.
        val dateOk = CycleTrackerEngine.parseDate(localData.lastPeriodStart)?.let { !it.isAfter(today) } == true
        val canSaveNow = localData.lastPeriodStart.isBlank() || dateOk
        Surface(color = palette.surface, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!canSaveNow || err.isNotBlank()) Text(
                    if (!canSaveNow) "经期开始日不能晚于今天，请检查日期格式 YYYY-MM-DD" else err,
                    fontSize = 11.5.sp, color = FitRed
                )
                PrimaryButton(
                    onClick = { if (persistCurrent()) toast("已保存周期记录到本机（仅本地保存）") },
                    enabled = canSaveNow && dirty,
                    modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp)
                ) { Text(if (dirty) "保存周期记录（仅本机）" else "已保存 · 数据仅在本机", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }

    if (showCalcInfo) {
        AlertDialog(
            onDismissRequest = { showCalcInfo = false },
            title = { Text("预测是怎么算的？", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("1. 周期长度：相邻两次经期开始日之间的天数；平均周期 = 最近有效间隔的平均值，预测范围 = 历史最短~最长间隔。", fontSize = 12.sp, lineHeight = 18.sp)
                    Text("2. 下次来潮：本次开始日 + 平均周期，并给出范围（例如 1/15 ~ 1/19）。", fontSize = 12.sp, lineHeight = 18.sp)
                    Text("3. 数据不足：少于 2 个间隔只给粗略范围（±3~4 天）；记录满 3 个周期后置信度才会提高。", fontSize = 12.sp, lineHeight = 18.sp)
                    Text("4. 周期不规律：相邻周期差 ≥ 9 天，或间隔 < 21 天 / > 45 天时，会提示偏不规律并建议咨询妇科医生。", fontSize = 12.sp, lineHeight = 18.sp)
                    Text("5. 排卵日与易孕期：按「下次经期 − 14 天」估算，个体差异大；日历法不能用于避孕或诊断。", fontSize = 12.sp, lineHeight = 18.sp)
                    Text("6. 隐私：所有经期记录（含经量、症状、体温、用药、备注）只保存在本机；AI 共享默认关闭，开启后只发送周期天数/阶段/平均周期长度。", fontSize = 12.sp, lineHeight = 18.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showCalcInfo = false }) { Text("知道了", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) } }
        )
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
                    if (!persistCurrent()) { showLeaveConfirm = false; return@PrimaryButton }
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
    adviceText: String,
    onShowCalc: () -> Unit,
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
                        Text("", fontSize = 34.sp)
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
                        Surface(color = phaseColor.copy(alpha = 0.16f), shape = RoundedCornerShape(50), modifier = Modifier.padding(end = 10.dp)) {
                            Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                                Box(modifier = Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(phaseColor))
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("阶段小建议", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = phaseColor)
                            Text(adviceText.ifBlank { cyclePhaseTip(summary.phase) }, fontSize = 11.5.sp, color = onCard, lineHeight = 16.5.sp)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                val predText = if (summary.nextPeriodEarliest == summary.nextPeriodLatest) summary.nextPeriodDate else "${summary.nextPeriodEarliest} ~ ${summary.nextPeriodLatest}"
                val confText = when {
                    summary.isIrregular -> "周期偏不规律，仅供参考"
                    summary.confidence == "high" -> "基于 ${summary.cyclesUsed} 个周期"
                    summary.confidence == "medium" -> "基于 ${summary.cyclesUsed} 个周期，继续记录更准"
                    summary.cyclesUsed == 0 -> "记录不足 3 个周期，仅粗略参考"
                    else -> "记录不足 3 个周期，预测较粗略"
                }
                Text("预计下次经期：$predText（$confText）", fontSize = 11.5.sp, color = sub, textAlign = TextAlign.Center, lineHeight = 16.sp)
                Text(
                   "预测怎么算 ›", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = phaseColor,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onShowCalc() }.padding(horizontal = 8.dp, vertical = 6.dp)
                )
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
    // 易孕期（估算）：排卵日前 5 天 ~ 排卵日（6 天窗口），仅作生理科普，不用于避孕
    val fertStart = (ovDay - 5).coerceAtLeast(periodEnd).coerceAtMost(cycleLen)
    val fertEnd = ovDay.coerceAtLeast(fertStart).coerceAtMost(cycleLen)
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
                Text("周期时间轴 · 阶段与易孕期（估算）", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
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
                if (fertStart > periodEnd) seg(periodEnd, fertStart, colFollicular)
                seg(fertStart, ovStart, colOvulation.copy(alpha = 0.38f))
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
                    Triple("易孕期", colOvulation, summary.phase.contains("排卵")),
                    Triple("黄体期", colLuteal, summary.phase.contains("黄体"))
                ).forEach { (label, color, active) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.size(7.dp).clip(RoundedCornerShape(99.dp)).background(color))
                        Text(label, fontSize = 11.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, color = if (active) palette.onSurface else palette.onSurfaceVariant)
                    }
                }
            }
            val nextStart = CycleTrackerEngine.parseDate(summary.nextPeriodDate)
            val ovDate = nextStart?.minusDays(14)
            val fertBegin = ovDate?.minusDays(5)
            fun md(d: java.time.LocalDate?): String = if (d == null) "—" else "${d.monthValue}月${d.dayOfMonth}日"
            Text(
                "排卵日（估算）约 ${md(ovDate)} · 易孕期（估算）${md(fertBegin)} ~ ${md(ovDate)}（日历法不能用于避孕，仅为生理科普）",
                fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp
            )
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
    phase.contains("月经") -> ""
    phase.contains("排卵") -> "⚡"
    phase.contains("卵泡") -> ""
    else -> ""
}

private fun cyclePhaseTip(phase: String): String = when {
    phase.contains("月经") -> "经期以轻量活动、拉伸和充足睡眠为主，训练强度听身体的感受。"
    phase.contains("排卵") -> "状态通常不错，可安排力量或强度课，记得充分热身与补水。"
    phase.contains("卵泡") -> "精力逐步回升，适合渐进超负荷，可以适当提高一点训练量。"
    else -> "黄体期注意休息与补水，训练量可适度收敛，保证睡眠质量。"
}

@Composable
private fun CycleStatTile(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    val palette = LocalFitPalette.current
    Surface(modifier = modifier, color = palette.surface, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, palette.outline.copy(alpha = 0.75f))) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1)
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface, maxLines = 1)
            Text(sub, fontSize = 10.5.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
