package com.personal.fitlog.ui.plugins

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.PrecheckEngine
import com.personal.fitlog.core.PrecheckResult
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.PrecheckLog
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import java.time.LocalDate

/**
 * V2.25: dedicated, host-rendered 练前状态自检 (official plugin sdui_precheck).
 * Replaces the old generic SDUI page (3 disconnected chips + unrelated add-plan button) with a real readiness check:
 * 3 required quick answers + optional discomfort/menstrual status → transparent 0-10 score, 4 action levels,
 * concrete training advice, local-only daily log + history. Conservative by design; not a medical diagnosis.
 */
@Composable
fun PreWorkoutCheckScreen(
    state: AppState,
    app: FitApplication,
    onBack: () -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    val today = remember { LocalDate.now() }
    val todayStr = today.toString()
    var sleepSel by rememberSaveable { mutableStateOf(-1) }
    var soreSel by rememberSaveable { mutableStateOf(-1) }
    var energySel by rememberSaveable { mutableStateOf(-1) }
    var discomfortSel by rememberSaveable { mutableStateOf(0) }
    var menstrualSel by rememberSaveable { mutableStateOf(0) }
    val cycleEnabled = remember(state.installedPlugins) { state.installedPlugins.any { it.id == "cycle_tracker" && it.enabled } }
    val todaySaved = remember(state.precheckLogs) { state.precheckLogs.firstOrNull { it.date == todayStr } }
    // V2.31.1 fix: chips are ordered best-first (index 0 = ≥7h / 无 / 充足) but PrecheckEngine expects 0 = worst, 2 = best.
    val sleepScore = PrecheckEngine.fromUiChoice(sleepSel)
    val soreScore = PrecheckEngine.fromUiChoice(soreSel)
    val energyScore = PrecheckEngine.fromUiChoice(energySel)
    val result: PrecheckResult? = remember(sleepSel, soreSel, energySel, discomfortSel, menstrualSel) {
        if (sleepSel < 0 || soreSel < 0 || energySel < 0) null
        else PrecheckEngine.evaluate(sleepScore, soreScore, energyScore, discomfortSel, if (cycleEnabled) menstrualSel else 0)
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface) }
            Column(modifier = Modifier.weight(1f)) {
                Text("练前状态自检", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text("约 20 秒 · 根据睡眠 / 酸痛 / 精力 / 经期给今天一个可执行建议", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1)
            }
            Surface(color = palette.accentSoft, shape = RoundedCornerShape(99.dp), modifier = Modifier.padding(end = 10.dp)) {
                Text("仅本机", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // result hero (shown once the 3 required questions are answered)
            item(key = "precheck_result") {
                val r = result
                if (r == null) {
                    SectionCard(contentPadding = PaddingValues(14.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("今天适合怎么练？", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                            Text("回答下面 3 个必答问题（可选补充不适与经期状态），会得到 0~10 分状态评分与具体训练建议；结果只保存在本机。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                        }
                    }
                } else {
                    val accent = levelColor(r.level)
                    val soft = accent.copy(alpha = if (palette.isDark) 0.20f else 0.10f)
                    Surface(color = soft, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(color = accent, shape = RoundedCornerShape(14.dp), modifier = Modifier.size(64.dp)) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                        Text("${r.score}", fontSize = 24.sp, fontWeight = FontWeight.Black, color = Color.White, lineHeight = 26.sp)
                                        Text("/ 10", fontSize = 11.sp, color = Color.White.copy(alpha = 0.9f))
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(r.title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface, lineHeight = 21.sp)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        when (r.level) {
                                            PrecheckEngine.LEVEL_GOOD -> "状态评分 · 良好"
                                            PrecheckEngine.LEVEL_MODERATE -> "状态评分 · 一般（建议降量）"
                                            PrecheckEngine.LEVEL_LOW -> "状态评分 · 较差（优先恢复）"
                                            else -> "状态评分 · 暂停训练"
                                        },
                                        fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = accent
                                    )
                                }
                            }
                            Text(r.summary, fontSize = 12.5.sp, color = palette.onSurface, lineHeight = 19.sp)
                            Text("今天怎么做", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                            r.advice.forEach { line ->
                                Row(verticalAlignment = Alignment.Top) {
                                    Box(modifier = Modifier.padding(top = 6.dp).size(5.dp).clip(RoundedCornerShape(99.dp)).background(accent))
                                    Spacer(Modifier.width(8.dp))
                                    Text(line, fontSize = 12.sp, color = palette.onSurface, lineHeight = 18.sp)
                                }
                            }
                        }
                    }
                }
            }

            item(key = "precheck_questions") {
                SectionCard(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("快速自检", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        QuestionRow("1. 昨晚睡眠", listOf("≥7小时", "5~7小时", "<5小时"), sleepSel, { sleepSel = it })
                        QuestionRow("2. 肌肉酸痛", listOf("无", "轻微", "明显"), soreSel, { soreSel = it })
                        QuestionRow("3. 今天精力", listOf("充足", "一般", "很差"), energySel, { energySel = it })
                        HorizontalDivider(color = palette.outline.copy(alpha = 0.6f))
                        Text("今天有这些不适吗？", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                        HorizontalChipRow {
                            listOf("无不适", "轻微鼻塞/疲劳", "发热/胸闷/头晕/锐痛").forEachIndexed { idx, label ->
                                ChoiceChipSimple(label, discomfortSel == idx, { discomfortSel = idx })
                            }
                        }
                        if (discomfortSel == 2) {
                            Text("发热、胸闷/胸痛、晕厥、明显麻木无力或关节锐痛时请停止训练并及时就医。", fontSize = 11.5.sp, color = LevelStop, lineHeight = 16.sp)
                        }
                        if (cycleEnabled) {
                            Text("经期状态（选填，来自你的周期记录）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                            HorizontalChipRow {
                                listOf("非经期/无影响", "经期轻微不适", "痛经明显或量多").forEachIndexed { idx, label ->
                                    ChoiceChipSimple(label, menstrualSel == idx, { menstrualSel = idx })
                                }
                            }
                        }
                    }
                }
            }

            if (state.precheckLogs.isNotEmpty()) {
                item(key = "precheck_history") {
                    SectionCard(contentPadding = PaddingValues(14.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("最近自检", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
                                Text("仅本机 · 最多 30 条", fontSize = 11.sp, color = palette.onSurfaceVariant)
                            }
                            state.precheckLogs.take(7).forEach { log ->
                                RecentPrecheckRow(log, palette)
                            }
                        }
                    }
                }
            }

            item(key = "precheck_privacy") {
                Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("说明与边界", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        Text("· 自检只基于你今天的感受给出一般训练建议，不替代医生诊断；评分是透明的规则计算，不是 AI 猜测。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                        Text("· 结果只保存在本机，不会上传、不会自动修改你的课表；是否降量由你决定。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                        Text("· 胸痛/胸闷、晕厥、明显麻木无力、关节锐痛或持续发热请立即停止训练并及时就医。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                    }
                }
            }
        }

        // fixed bottom save bar (never hidden behind the navigation bar)
        val canSave = result != null
        val alreadySame = todaySaved != null && result != null && sleepScore == todaySaved.sleep && soreScore == todaySaved.soreness &&
            energyScore == todaySaved.energy && discomfortSel == todaySaved.discomfort && menstrualSel == todaySaved.menstrual
        Surface(color = palette.surface, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (todaySaved != null) {
                    Text("今天已保存过一次自检（${todaySaved.score} 分）；修改答案后可重新保存覆盖。", fontSize = 11.sp, color = palette.onSurfaceVariant)
                }
                PrimaryButton(
                    onClick = {
                        val r = result ?: return@PrimaryButton
                        val log = PrecheckLog(
                            date = todayStr, sleep = sleepScore, soreness = soreScore, energy = energyScore,
                            discomfort = discomfortSel, menstrual = if (cycleEnabled) menstrualSel else 0,
                            score = r.score, level = r.level, savedAtMs = System.currentTimeMillis()
                        )
                        repo.update { st -> st.copy(precheckLogs = (listOf(log) + st.precheckLogs.filterNot { it.date == todayStr }).take(30)) }
                        toast("已保存今日自检（仅本机）")
                    },
                    enabled = canSave && !alreadySame,
                    modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp)
                ) { Text(if (alreadySame) "今日自检已保存" else "保存今日自检（仅本机）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun QuestionRow(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val palette = LocalFitPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
        HorizontalChipRow {
            options.forEachIndexed { idx, label -> ChoiceChipSimple(label, selected == idx, { onSelect(idx) }) }
        }
    }
}

@Composable
private fun RecentPrecheckRow(log: PrecheckLog, palette: FitPalette) {
    val accent = levelColor(log.level)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(99.dp)).background(accent))
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(log.date, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = palette.onSurface)
            Text(
                buildString {
                    append("睡眠 ").append(listOf("<5h", "5~7h", "≥7h")[log.sleep.coerceIn(0, 2)])
                    append(" · 酸痛 ").append(listOf("明显", "轻微", "无")[log.soreness.coerceIn(0, 2)])
                    append(" · 精力 ").append(listOf("很差", "一般", "充足")[log.energy.coerceIn(0, 2)])
                    if (log.discomfort == 1) append(" · 轻微不适")
                    if (log.discomfort == 2) append(" · 不适需就医")
                    if (log.menstrual > 0) append(if (log.menstrual == 1) " · 经期轻微不适" else " · 经期明显不适")
                },
                fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp
            )
        }
        Text("${log.score} 分", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent)
    }
}

private val LevelGood = Color(0xFF047857)
private val LevelModerate = Color(0xFFB45309)
private val LevelLow = Color(0xFFC2410C)
private val LevelStop = Color(0xFFB91C1C)

private fun levelColor(level: String): Color = when (level) {
    PrecheckEngine.LEVEL_GOOD -> LevelGood
    PrecheckEngine.LEVEL_MODERATE -> LevelModerate
    PrecheckEngine.LEVEL_LOW -> LevelLow
    else -> LevelStop
}
