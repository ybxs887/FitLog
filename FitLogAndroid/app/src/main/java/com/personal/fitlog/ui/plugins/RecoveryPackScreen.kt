package com.personal.fitlog.ui.plugins

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.personal.fitlog.core.RecoveryPackEngine
import com.personal.fitlog.model.PluginPackage
import com.personal.fitlog.model.RecoveryFlow
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.delay

/** V2.15.0 (G4.2): official Tier-1 recovery_pack screen — guided stretch/mobility flows with per-step timer and red-flag safety notes. */
@Composable
fun RecoveryPackScreen(
    plugin: PluginPackage,
    onBack: () -> Unit
) {
    val palette = LocalFitPalette.current
    val haptic = LocalHapticFeedback.current
    val flows = plugin.recoveryFlows
    var query by rememberSaveable { mutableStateOf("") }
    var targetFilter by rememberSaveable { mutableStateOf("全部") }
    var activeFlowId by rememberSaveable { mutableStateOf<String?>(null) }
    var running by rememberSaveable { mutableStateOf(false) }
    var accumulatedMs by rememberSaveable { mutableLongStateOf(0L) }
    var startAtMs by remember { mutableLongStateOf(0L) }
    var tickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastStepKey by remember { mutableStateOf("") }
    var finishedNotified by remember { mutableStateOf(false) }
    val activeFlow = activeFlowId?.let { id -> flows.firstOrNull { it.id == id } }
    val shown = remember(flows, query, targetFilter) { RecoveryPackEngine.filter(flows, query, targetFilter) }

    fun resetRunner() {
        running = false
        accumulatedMs = 0L
        startAtMs = 0L
        tickMs = System.currentTimeMillis()
        lastStepKey = ""
        finishedNotified = false
    }

    fun pauseRunner() {
        if (running) {
            accumulatedMs = (accumulatedMs + (System.currentTimeMillis() - startAtMs).coerceAtLeast(0L)).coerceAtMost(RecoveryPackEngine.totalSec(activeFlow ?: RecoveryFlow()) * 1000L)
            running = false
            startAtMs = 0L
        }
    }

    fun jumpToStep(flow: RecoveryFlow, idx: Int) {
        val wasRunning = running
        pauseRunner()
        val clamped = idx.coerceIn(0, flow.steps.lastIndex.coerceAtLeast(0))
        val startSec = flow.steps.take(clamped).sumOf { RecoveryPackEngine.stepDuration(it) }
        accumulatedMs = startSec * 1000L
        tickMs = System.currentTimeMillis()
        lastStepKey = ""
        finishedNotified = false
        if (wasRunning) {
            running = true
            startAtMs = System.currentTimeMillis()
        }
    }

    val totalSec = activeFlow?.let { RecoveryPackEngine.totalSec(it) } ?: 0
    val elapsedSec = ((accumulatedMs + if (running) (tickMs - startAtMs).coerceAtLeast(0L) else 0L) / 1000L).toInt().coerceIn(0, totalSec)
    val snap = activeFlow?.let { RecoveryPackEngine.snapshot(it, elapsedSec) }
    val currentStep = if (activeFlow != null && snap != null) activeFlow.steps.getOrNull(snap.stepIndex) else null

    LaunchedEffect(running, activeFlowId) {
        if (running && activeFlow != null) {
            if (startAtMs == 0L) startAtMs = System.currentTimeMillis()
            while (running) {
                tickMs = System.currentTimeMillis()
                val e = ((accumulatedMs + (tickMs - startAtMs).coerceAtLeast(0L)) / 1000L).toInt().coerceIn(0, totalSec)
                val s = RecoveryPackEngine.snapshot(activeFlow, e)
                val key = "${s.stepIndex}_${s.done}"
                if (key != lastStepKey) {
                    lastStepKey = key
                    runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                }
                if (s.done) {
                    accumulatedMs = totalSec * 1000L
                    running = false
                    startAtMs = 0L
                    finishedNotified = true
                    break
                }
                delay(200)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                if (activeFlowId != null) { resetRunner(); activeFlowId = null } else onBack()
            }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface) }
            Column(modifier = Modifier.weight(1f)) {
                Text(if (activeFlow != null) activeFlow.title else "拉伸与放松流程", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("官方插件 recovery_pack · 逐步引导计时 · 仅本机不联网", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (activeFlow != null && snap != null && currentStep != null) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "recovery_runner_hero") {
                    val done = snap.done
                    val heroColor = if (done) Color(0xFF059669) else palette.buttonBg
                    val heroText = if (done) Color.White else palette.buttonText
                    Surface(color = heroColor, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (done) "全部完成" else "步骤 ${snap.stepIndex + 1} / ${snap.totalSteps}" + (if (currentStep.side.isNotBlank()) " · ${currentStep.side}" else ""),
                                fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = heroText.copy(alpha = 0.85f)
                            )
                            Text(currentStep.exercise, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = heroText, textAlign = TextAlign.Center)
                            val rem = snap.remainingSec
                            Text(String.format(java.util.Locale.US, "%02d:%02d", rem / 60, rem % 60), fontSize = 50.sp, fontWeight = FontWeight.Black, color = heroText)
                            if (currentStep.cue.isNotBlank()) {
                                Text(currentStep.cue, fontSize = 12.sp, color = heroText.copy(alpha = 0.9f), textAlign = TextAlign.Center, lineHeight = 17.sp)
                            }
                            RoundedProgressBar(pct = snap.progress, color = if (done) Color.White else Color(0xFFA3E635), height = 8.dp)
                            Text("总进度 ${snap.elapsedSec / 60}:${"%02d".format(snap.elapsedSec % 60)} / ${snap.totalSec / 60}:${"%02d".format(snap.totalSec % 60)}" + (if (done) " · 已完成「${activeFlow.title}」" else ""), fontSize = 10.5.sp, color = heroText.copy(alpha = 0.78f))
                        }
                    }
                }
                item(key = "recovery_runner_controls") {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!running) {
                            PrimaryButton(
                                onClick = { if (snap.done) resetRunner() else running = true },
                                modifier = Modifier.weight(1.4f).height(48.dp), shape = RoundedCornerShape(12.dp)
                            ) { Text(if (snap.done) "重新开始" else if (accumulatedMs > 0L) "继续" else "开始", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                        } else {
                            TonalButton(onClick = { pauseRunner() }, modifier = Modifier.weight(1.4f).height(48.dp)) { Text("暂停", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface) }
                        }
                        TonalButton(onClick = { resetRunner() }, enabled = accumulatedMs > 0L || running, modifier = Modifier.weight(0.8f).height(48.dp)) { Text("重置", fontSize = 13.sp) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TonalButton(onClick = { jumpToStep(activeFlow, snap.stepIndex - 1) }, enabled = snap.stepIndex > 0 || snap.done, modifier = Modifier.weight(1f).height(42.dp)) { Text("上一步", fontSize = 12.5.sp) }
                        TonalButton(onClick = { jumpToStep(activeFlow, if (snap.done) snap.stepIndex else snap.stepIndex + 1) }, enabled = !snap.done || snap.stepIndex > 0, modifier = Modifier.weight(1f).height(42.dp)) { Text("下一步", fontSize = 12.5.sp) }
                        TonalButton(onClick = { resetRunner(); activeFlowId = null }, modifier = Modifier.weight(1f).height(42.dp)) { Text("返回列表", fontSize = 12.5.sp) }
                    }
                }
                item(key = "recovery_runner_steps") {
                    SectionCard(contentPadding = PaddingValues(13.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("流程步骤（约 ${RecoveryPackEngine.estimatedMinutes(activeFlow)} 分钟）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                            activeFlow.steps.forEachIndexed { i, s ->
                                val isCur = i == snap.stepIndex && !snap.done
                                Surface(
                                    color = if (isCur) palette.accentSoft else palette.surfaceAlt,
                                    shape = RoundedCornerShape(9.dp),
                                    modifier = Modifier.fillMaxWidth().clickable { jumpToStep(activeFlow, i) }
                                ) {
                                    Row(modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("${i + 1}. ${s.exercise}" + (if (s.side.isNotBlank()) "（${s.side}）" else ""), fontSize = 12.sp, fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal, color = if (isCur) palette.accentSoftText else palette.onSurface, modifier = Modifier.weight(1f))
                                        Text("${RecoveryPackEngine.stepDuration(s)} 秒", fontSize = 11.sp, color = palette.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
                if (activeFlow.redFlags.isNotEmpty()) {
                    item(key = "recovery_runner_redflags") {
                        Surface(color = FitRed.copy(alpha = 0.09f), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("安全提示（出现以下情况请停止并就医）", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = FitRed)
                                activeFlow.redFlags.forEach { f -> Text("• $f", fontSize = 11.sp, color = palette.onSurface, lineHeight = 16.sp) }
                                if (activeFlow.note.isNotBlank()) Text("备注：${activeFlow.note}", fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                                Text("本流程仅作健身放松引导，不替代医疗诊断或康复治疗。", fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "recovery_safety_banner") {
                    Surface(color = FitRed.copy(alpha = 0.08f), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "安全提示：本插件只提供拉伸/放松引导，不替代医疗诊断或康复治疗。出现胸痛、胸闷、头晕、晕厥、明显心悸、放射性麻木/无力、单侧小腿肿痛或关节锐痛请立即停止并就医；伤病、术后、孕期或慢性病人群先咨询医生/康复师。每个流程下方都有具体红旗提示。",
                            fontSize = 11.sp, color = palette.onSurface, lineHeight = 16.sp, modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                if (flows.isEmpty()) {
                    item(key = "recovery_empty") { EmptyBoxHint("该恢复包没有可用流程。") }
                } else {
                    item(key = "recovery_filters") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SoftTextField(
                                value = query, onValueChange = { query = it.take(30) },
                                placeholder = { Text("搜索流程或动作（如：肩颈、下背、睡前、小腿）", fontSize = 12.sp) },
                                singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()
                            )
                            HorizontalChipRow {
                                RecoveryPackEngine.TARGET_FILTERS.forEach { t -> ChoiceChipSimple(t, targetFilter == t, { targetFilter = t }) }
                            }
                            Text("共 ${shown.size} / ${flows.size} 套流程", fontSize = 11.sp, color = palette.onSurfaceVariant)
                        }
                    }
                    if (shown.isEmpty()) {
                        item(key = "recovery_no_match") { EmptyBoxHint("没有找到匹配的流程，试试清空搜索词或切换场景。") }
                    } else {
                        items(shown, key = { it.id }) { f ->
                            SectionCard(contentPadding = PaddingValues(14.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(f.title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
                                        TagPill(f.target, bg = palette.accentSoft, fg = palette.accentSoftText)
                                    }
                                    Text(RecoveryPackEngine.summaryLine(f), fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText)
                                    Text(f.steps.joinToString(" → ") { it.exercise }.take(160), fontSize = 10.5.sp, color = palette.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
                                    if (f.redFlags.isNotEmpty()) {
                                        Text("安全提示：${f.redFlags.first()}", fontSize = 10.sp, color = FitRed.copy(alpha = 0.85f), lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    PrimaryButton(
                                        onClick = { activeFlowId = f.id; resetRunner() },
                                        modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(12.dp)
                                    ) { Text("开始流程（约 ${RecoveryPackEngine.estimatedMinutes(f)} 分钟）", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                                }
                            }
                        }
                    }
                }
                item(key = "recovery_footer") {
                    Text("流程仅在本页面运行（离开页面会停止）；不读写训练/健康数据、不联网、不进入 AI 上下文。", fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp, modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp))
                }
            }
        }
    }
}
