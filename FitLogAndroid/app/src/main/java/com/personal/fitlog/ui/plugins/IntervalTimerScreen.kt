package com.personal.fitlog.ui.plugins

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.core.IntervalConfig
import com.personal.fitlog.core.IntervalPhase
import com.personal.fitlog.core.IntervalTimerEngine
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.delay

/** V2.15.0 (G4.2): official Tier-1 interval_timer screen (HIIT / circuit work-rest rounds). Pure local, no network. */
@Composable
fun IntervalTimerScreen(onBack: () -> Unit) {
    val palette = LocalFitPalette.current
    val haptic = LocalHapticFeedback.current
    var workSec by rememberSaveable { mutableIntStateOf(40) }
    var restSec by rememberSaveable { mutableIntStateOf(20) }
    var rounds by rememberSaveable { mutableIntStateOf(8) }
    var prepSec by rememberSaveable { mutableIntStateOf(10) }
    var running by rememberSaveable { mutableStateOf(false) }
    var accumulatedMs by rememberSaveable { mutableLongStateOf(0L) }
    var startAtMs by remember { mutableLongStateOf(0L) }
    var tickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val config = remember(workSec, restSec, rounds, prepSec) { IntervalTimerEngine.sanitize(IntervalConfig(workSec, restSec, rounds, prepSec)) }
    val totalSec = remember(config) { IntervalTimerEngine.totalSec(config) }
    val elapsedSec = ((accumulatedMs + if (running) (tickMs - startAtMs).coerceAtLeast(0L) else 0L) / 1000L).toInt().coerceIn(0, totalSec)
    val snap = remember(config, elapsedSec) { IntervalTimerEngine.snapshot(config, elapsedSec) }
    var lastBeepKey by remember { mutableStateOf("") }

    LaunchedEffect(running) {
        if (running) {
            if (startAtMs == 0L) startAtMs = System.currentTimeMillis()
            while (running) {
                tickMs = System.currentTimeMillis()
                val cur = IntervalTimerEngine.snapshot(config, ((accumulatedMs + tickMs - startAtMs).coerceAtLeast(0L) / 1000L).toInt().coerceIn(0, totalSec))
                val key = "${cur.phase}_${cur.round}"
                if (key != lastBeepKey) {
                    lastBeepKey = key
                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                }
                if (cur.phase == IntervalPhase.DONE) {
                    accumulatedMs = totalSec * 1000L
                    running = false
                    startAtMs = 0L
                    break
                }
                delay(200)
            }
        }
    }

    fun pause() {
        if (running) {
            accumulatedMs = (accumulatedMs + (System.currentTimeMillis() - startAtMs).coerceAtLeast(0L)).coerceAtMost(totalSec * 1000L)
            running = false
            startAtMs = 0L
        }
    }

    fun reset() {
        running = false
        accumulatedMs = 0L
        startAtMs = 0L
        lastBeepKey = ""
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface) }
            Column(modifier = Modifier.weight(1f)) {
                Text("间歇计时器", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text("官方插件 interval_timer · HIIT / 循环训练 · 仅本机运行", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "timer_hero") {
                val phaseColor = when (snap.phase) {
                    IntervalPhase.WORK -> palette.buttonBg
                    IntervalPhase.REST -> Color(0xFF0EA5E9)
                    IntervalPhase.DONE -> Color(0xFF059669)
                    else -> palette.surfaceAlt
                }
                val phaseTextColor = if (snap.phase == IntervalPhase.PREP) palette.onSurface else if (snap.phase == IntervalPhase.WORK) palette.buttonText else Color.White
                Surface(color = phaseColor, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(IntervalTimerEngine.phaseLabel(snap.phase) + if (snap.round > 0) " · 第 ${snap.round}/${snap.totalRounds} 轮" else " · 准备开始", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = phaseTextColor.copy(alpha = 0.85f))
                        val rem = snap.remainingSec
                        Text(String.format(java.util.Locale.US, "%02d:%02d", rem / 60, rem % 60), fontSize = 54.sp, fontWeight = FontWeight.Black, color = phaseTextColor)
                        Text("总进度 ${elapsedSec / 60}:${"%02d".format(elapsedSec % 60)} / ${totalSec / 60}:${"%02d".format(totalSec % 60)}", fontSize = 11.sp, color = phaseTextColor.copy(alpha = 0.78f))
                        RoundedProgressBar(pct = snap.progress, color = if (snap.phase == IntervalPhase.WORK) Color(0xFFA3E635) else Color.White.copy(alpha = 0.85f), height = 8.dp)
                        Text(
                            when (snap.phase) {
                                IntervalPhase.PREP -> "准备：活动关节，调整站位与器械"
                                IntervalPhase.WORK -> "训练：动作质量优先，保持呼吸"
                                IntervalPhase.REST -> "休息：慢呼吸，准备下一轮"
                                IntervalPhase.DONE -> "完成全部 ${snap.totalRounds} 轮，记得补水与拉伸"
                            },
                            fontSize = 11.5.sp, color = phaseTextColor.copy(alpha = 0.88f), textAlign = TextAlign.Center
                        )
                    }
                }
            }
            item(key = "timer_controls") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!running) {
                        PrimaryButton(
                            onClick = {
                                if (snap.phase == IntervalPhase.DONE) reset()
                                running = true
                            },
                            modifier = Modifier.weight(1.4f).height(48.dp), shape = RoundedCornerShape(12.dp)
                        ) { Text(if (snap.phase == IntervalPhase.DONE) "再来一次" else if (accumulatedMs > 0L) "继续" else "开始", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    } else {
                        TonalButton(onClick = { pause() }, modifier = Modifier.weight(1.4f).height(48.dp)) { Text("暂停", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface) }
                    }
                    TonalButton(onClick = { reset() }, enabled = accumulatedMs > 0L || running, modifier = Modifier.weight(0.8f).height(48.dp)) { Text("重置", fontSize = 13.sp) }
                }
            }
            item(key = "timer_config") {
                SectionCard(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("训练参数${if (running) "（运行中不可改，暂停后可调整）" else ""}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        Text("训练时长（秒/轮）", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                        HorizontalChipRow {
                            listOf(20, 30, 40, 45, 60, 90).forEach { n -> ChoiceChipSimple("${n}s", workSec == n && !running, { if (!running) workSec = n }) }
                        }
                        Text("休息时长（秒）", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                        HorizontalChipRow {
                            listOf(0, 10, 15, 20, 30, 45).forEach { n -> ChoiceChipSimple("${n}s", restSec == n && !running, { if (!running) restSec = n }) }
                        }
                        Text("轮数", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                        HorizontalChipRow {
                            listOf(4, 6, 8, 10, 12, 16).forEach { n -> ChoiceChipSimple("${n}轮", rounds == n && !running, { if (!running) rounds = n }) }
                        }
                        Text("开始前准备（秒）", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                        HorizontalChipRow {
                            listOf(0, 5, 10, 15).forEach { n -> ChoiceChipSimple("${n}s", prepSec == n && !running, { if (!running) prepSec = n }) }
                        }
                        Text("提示：间歇训练强度高，新手每周 1~2 次即可；高血压、心血管病、关节伤病或久坐多年者先咨询医生，从低冲击动作（快走/椭圆/单车）开始。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                    }
                }
            }
            item(key = "timer_footer") {
                Text("计时仅在本页面运行（离开页面会停止），不读取或修改训练/饮食数据；如需后台休息倒计时可使用训练页的休息计时。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp, modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp))
            }
        }
    }
}
