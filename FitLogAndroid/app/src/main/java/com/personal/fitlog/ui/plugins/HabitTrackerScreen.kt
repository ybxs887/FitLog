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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.HabitTrackerEngine
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.HabitItem
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import java.time.LocalDate

/** V2.15.0 (G4.2): official Tier-1 habit_tracker screen — local-only daily habits (water/caffeine/supplements/stretch). */
@Composable
fun HabitTrackerScreen(
    state: AppState,
    app: FitApplication,
    onBack: () -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    val data = state.habitTracker
    val today = LocalDate.now()
    val todayStr = today.toString()
    var name by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf("次") }
    var target by rememberSaveable { mutableIntStateOf(1) }
    var deleteTarget by remember { mutableStateOf<HabitItem?>(null) }

    deleteTarget?.let { h ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除习惯「${h.name}」？", fontWeight = FontWeight.Bold) },
            text = { Text("会同时删除该习惯的历史打卡记录（只影响本机习惯数据，不影响训练/饮食记录）。", fontSize = 13.sp, lineHeight = 19.sp) },
            confirmButton = { Button(onClick = { repo.update { it.copy(habitTracker = HabitTrackerEngine.removeHabit(it.habitTracker, h.id)) }; deleteTarget = null; toast("已删除习惯") }) { Text("删除") } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface) }
            Column(modifier = Modifier.weight(1f)) {
                Text("习惯打卡", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text("官方插件 habit_tracker · 仅本机保存 · 不联网", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "habit_intro") {
                Surface(color = palette.accentSoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("记录饮水、咖啡因上限、补剂、拉伸等每日小习惯；点“＋”累加当天次数，点进度可看最近 7 天达标天数。建议不重复记录已经在饮食/训练页记过的内容。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp, modifier = Modifier.padding(12.dp))
                }
            }
            item(key = "habit_add") {
                SectionCard(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("添加习惯", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            SoftTextField(value = name, onValueChange = { name = it.take(24) }, label = { Text("习惯名（如：喝水）") }, singleLine = true, modifier = Modifier.weight(1.35f))
                            SoftTextField(value = unit, onValueChange = { unit = it.take(8) }, label = { Text("单位") }, singleLine = true, modifier = Modifier.weight(0.65f))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("每日目标", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                            listOf(1, 2, 3, 5, 8, 10).forEach { n -> ChoiceChipSimple("$n", target == n, { target = n }) }
                        }
                        HorizontalChipRow {
                            HabitTrackerEngine.SUGGESTIONS.forEach { s ->
                                TonalButton(
                                    onClick = {
                                        if (data.habits.size >= HabitTrackerEngine.MAX_HABITS) { toast("最多 20 个习惯，请先删除不用的"); return@TonalButton }
                                        val before = data.habits.size
                                        repo.update { it.copy(habitTracker = HabitTrackerEngine.addHabit(it.habitTracker, s.name, s.unit, s.target)) }
                                        toast(if (state.habitTracker.habits.size == before && repo.state.value.habitTracker.habits.size == before) "已有同名习惯或已达上限" else "已添加习惯「${s.name}」")
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                                ) { Text("${s.name} ${s.target}${s.unit}", fontSize = 11.sp, color = palette.accentSoftText) }
                            }
                        }
                        PrimaryButton(
                            onClick = {
                                val clean = name.trim()
                                if (clean.isBlank()) { toast("请填写习惯名称"); return@PrimaryButton }
                                if (data.habits.size >= HabitTrackerEngine.MAX_HABITS) { toast("最多 20 个习惯"); return@PrimaryButton }
                                if (data.habits.any { it.name.equals(clean, ignoreCase = true) }) { toast("已有同名习惯"); return@PrimaryButton }
                                repo.update { it.copy(habitTracker = HabitTrackerEngine.addHabit(it.habitTracker, clean, unit, target)) }
                                name = ""; unit = "次"; target = 1
                                toast("已添加习惯「$clean」")
                            },
                            enabled = name.trim().isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(12.dp)
                        ) { Text("添加自定义习惯", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
            item(key = "habit_list_title") {
                Text("今日习惯（${data.habits.size}/${HabitTrackerEngine.MAX_HABITS}）", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.padding(horizontal = 2.dp))
            }
            if (data.habits.isEmpty()) {
                item(key = "habit_empty") { EmptyBoxHint("还没有习惯。点上方预设一键添加，或自定义一个每天想坚持的小习惯。") }
            } else {
                items(data.habits.size, key = { i -> "habit_${data.habits[i].id}" }) { i ->
                    val h = data.habits[i]
                    val cnt = HabitTrackerEngine.countFor(data, h.id, todayStr)
                    val pct = (cnt.toFloat() / h.targetPerDay.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val hit7 = HabitTrackerEngine.hitDays(data, h.id, today, 7)
                    SectionCard(contentPadding = PaddingValues(14.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(h.name, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("今日 $cnt / ${h.targetPerDay} ${h.unit} · 最近 7 天达标 $hit7 天", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                                }
                                IconButton(onClick = { deleteTarget = h }, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.DeleteOutline, contentDescription = "删除习惯", tint = FitRed, modifier = Modifier.size(18.dp)) }
                            }
                            RoundedProgressBar(pct = pct, color = if (pct >= 1f) palette.accent else Color(0xFFF59E0B), height = 7.dp)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TonalButton(
                                    onClick = { repo.update { it.copy(habitTracker = HabitTrackerEngine.setCount(it.habitTracker, h.id, todayStr, cnt - 1)) } },
                                    enabled = cnt > 0, modifier = Modifier.weight(0.8f).height(40.dp)
                                ) { Text("−1", fontSize = 12.sp) }
                                TonalButton(
                                    onClick = {
                                        repo.update { it.copy(habitTracker = HabitTrackerEngine.setCount(it.habitTracker, h.id, todayStr, cnt + 1)) }
                                        if (cnt + 1 == h.targetPerDay) toast("「${h.name}」今日达标！")
                                    },
                                    modifier = Modifier.weight(0.8f).height(40.dp)
                                ) { Text("+1", fontSize = 12.sp) }
                                PrimaryButton(
                                    onClick = { repo.update { it.copy(habitTracker = HabitTrackerEngine.setCount(it.habitTracker, h.id, todayStr, h.targetPerDay)) } },
                                    enabled = cnt < h.targetPerDay,
                                    modifier = Modifier.weight(1.2f).height(40.dp), contentPadding = PaddingValues(horizontal = 6.dp)
                                ) { Text("达标", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                            }
                        }
                    }
                }
            }
            item(key = "habit_footer") {
                Text("习惯数据只存在本机 AppState，不参与 AI 上下文、不联网、不随分享/海报导出；卸载或彻底清空数据会一并清除。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp, modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp))
            }
        }
    }
}
