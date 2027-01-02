package com.personal.fitlog.ui.plugins

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.CycleTrackerEngine
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.CycleTrackerData
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import java.time.LocalDate

/**
 * V2.15.0 (G4.2): first official Tier-1 plugin screen — cycle_tracker.
 * Host-controlled sensitive data: local only, opt-in aggregate AI context, never readable by third-party plugins.
 */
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
    val today = LocalDate.now()
    val localData = remember(lastStart, cycleLen, periodLen, share, history) {
        CycleTrackerEngine.sanitize(CycleTrackerData(lastStart, periodLen, cycleLen, share, history))
    }
    val summary = remember(localData, today.toString()) { CycleTrackerEngine.summarize(localData, today) }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface) }
            Column(modifier = Modifier.weight(1f)) {
                Text("经期与周期记录", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text("官方插件 cycle_tracker · 数据由宿主 App 本地管控", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "cycle_privacy") {
                Surface(color = palette.accentSoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("隐私与安全边界", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                        Text("• 周期数据只保存在本机 AppState，由 FitLog 宿主统一管控；第三方插件无法读取。\n• 默认不向 AI 提供。开启共享后最多只发送「周期第几天 / 阶段 / 平均周期长度」聚合信息，不发送原始日期、历史或备注。\n• 仅作训练强度与恢复参考，不用于诊断、避孕或医疗决策；异常出血、停经或持续疼痛请就医。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    }
                }
            }
            item(key = "cycle_input") {
                SectionCard(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("最近一次经期开始日", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SoftTextField(value = lastStart, onValueChange = { lastStart = it.take(10); err = "" }, label = { Text("YYYY-MM-DD") }, singleLine = true, modifier = Modifier.weight(1f))
                            TonalButton(onClick = { lastStart = today.toString(); err = ""; history = (listOf(today.toString()) + history).distinct().take(24) }, modifier = Modifier.height(44.dp)) {
                                Text("设为今天", fontSize = 12.sp)
                            }
                        }
                        Text("平均周期长度", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                        HorizontalChipRow {
                            listOf(21, 24, 26, 28, 30, 32, 35).forEach { n -> ChoiceChipSimple("${n}天", cycleLen == n, { cycleLen = n }) }
                        }
                        Text("经期持续天数", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                        HorizontalChipRow {
                            listOf(3, 4, 5, 6, 7, 8).forEach { n -> ChoiceChipSimple("${n}天", periodLen == n, { periodLen = n }) }
                        }
                        if (err.isNotBlank()) Text(err, fontSize = 11.5.sp, color = FitRed)
                    }
                }
            }
            item(key = "cycle_summary") {
                SectionCard(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("当前周期估算", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        if (summary == null) {
                            Text("填写有效的最近一次经期开始日（不能晚于今天）后显示周期第几天与阶段估算。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Surface(color = palette.accentSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("周期第几天", fontSize = 10.5.sp, color = palette.accentSoftText)
                                        Text("第 ${summary.cycleDay} 天", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                                    }
                                }
                                Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("估算阶段", fontSize = 10.5.sp, color = palette.onSurfaceVariant)
                                        Text(summary.phase, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                                    }
                                }
                            }
                            Text("预计下次经期：${summary.nextPeriodDate}（按 ${summary.cycleLengthDays} 天周期估算）", fontSize = 11.5.sp, color = palette.onSurface, lineHeight = 17.sp)
                            Text(summary.note, fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                        }
                    }
                }
            }
            item(key = "cycle_ai_share") {
                SectionCard(contentPadding = PaddingValues(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("允许 AI 参考周期阶段（可选，默认关闭）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                            Text("开启后仅向 AI 上下文发送周期第几天/阶段/平均周期长度，用于温和调整训练强度与恢复建议；不发送原始日期、历史与备注。AI 只能在你主动发消息时随摘要发送。", fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                        }
                        Switch(checked = share, onCheckedChange = { share = it })
                    }
                }
            }
            item(key = "cycle_history_title") {
                Text("历史经期开始日（${localData.history.size}/24）", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.padding(horizontal = 2.dp))
            }
            if (localData.history.isEmpty()) {
                item(key = "cycle_history_empty") { EmptyBoxHint("还没有历史记录；保存最近一次经期开始日后会自动记入历史。") }
            } else {
                items(localData.history.size, key = { i -> "cycle_h_${localData.history[i]}_$i" }) { i ->
                    val d = localData.history[i]
                    SectionCard(contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = palette.onSurface, modifier = Modifier.weight(1f))
                            if (d == localData.lastPeriodStart) TagPill("最近一次", bg = palette.accentSoft, fg = palette.accentSoftText)
                            TextButton(onClick = {
                                history = history.filterNot { it == d }
                                if (lastStart == d) lastStart = history.firstOrNull().orEmpty()
                            }) { Text("移除", fontSize = 11.5.sp, color = FitRed) }
                        }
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
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}
