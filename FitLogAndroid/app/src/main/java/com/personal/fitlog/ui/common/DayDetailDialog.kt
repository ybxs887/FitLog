package com.personal.fitlog.ui.common

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.Engine
import com.personal.fitlog.model.*
import com.personal.fitlog.ui.diet.MealDetailDialog
import com.personal.fitlog.ui.theme.*
import com.personal.fitlog.ui.train.ExerciseDetailDialog
import com.personal.fitlog.ui.train.RecordExerciseCard
import java.time.LocalDate

/** Opened by tapping any heatmap cell or recent-date chip: inspect/modify/add workouts, meals, water for that date. */
@Composable
fun DayDetailDialog(
    dateStr: String,
    state: AppState,
    app: FitApplication,
    onDismiss: () -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    val isToday = dateStr == LocalDate.now().toString()
    val isFuture = runCatching { LocalDate.parse(dateStr).isAfter(LocalDate.now()) }.getOrDefault(false)

    val dayHistory = remember(state.history, dateStr) { state.history.filter { it.date == dateStr }.sortedByDescending { it.endEpochMs } }
    val dayMeals = remember(state.nutritionDays, dateStr) { state.nutritionDays[dateStr]?.meals ?: emptyList() }
    val dayCheckIns = remember(state.checkIns, dateStr) { state.checkIns.filter { it.date == dateStr } }
    val dayWater = state.nutritionDays[dateStr]?.waterMl ?: 0

    var detailMeal by remember { mutableStateOf<MealItem?>(null) }
    var detailRecordLib by remember { mutableStateOf<LibraryExercise?>(null) }
    var showBackfill by remember { mutableStateOf(false) }
    var showAddMeal by remember { mutableStateOf(false) }
    var deleteSessionTarget by remember { mutableStateOf<WorkoutSession?>(null) }
    val library = remember(state.customExercises) { app.repo.allLibrary() }
    fun libForRecord(libId: String, name: String): LibraryExercise? =
        library.firstOrNull { it.id == libId && libId.isNotBlank() }
            ?: library.firstOrNull { it.name == name }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        SafeDialogFrame(
        fixedHeightFraction = 0.88f,
        maxHeightFraction = 0.88f,
        widthFraction = 0.94f,
        shape = RoundedCornerShape(22.dp),
        color = palette.surface
    ) {
Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${dateStr.takeLast(5)}${if (isToday) "（今天）" else ""}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                        Text("查看与修改这天的训练、饮食与喝水记录", fontSize = 11.sp, color = palette.onSurfaceVariant)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "关闭", tint = palette.onSurfaceVariant) }
                }
                HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))
                Spacer(Modifier.height(8.dp))

                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Workout section
                    SectionCard(contentPadding = PaddingValues(12.dp)) {
                        SectionTitle("训练记录（${dayHistory.size}）")
                        if (dayHistory.isEmpty()) {
                            Text("这天还没有训练记录", fontSize = 12.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
                        } else {
                            dayHistory.forEach { s ->
                                Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(s.planName, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            TextButton(onClick = { deleteSessionTarget = s }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("删除", fontSize = 11.sp, color = FitRed) }
                                        }
                                        val cardioMin = s.records.sumOf { r -> r.sets.sumOf { it.minutes } }
                                        Row(modifier = Modifier.fillMaxWidth().padding(top = 3.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            TagPill("${s.totalSets} 组", bg = palette.accentSoft, fg = palette.accentSoftText)
                                            TagPill("${s.durationSec / 60} 分钟", bg = palette.surface, fg = palette.onSurfaceVariant)
                                            if (s.volumeKg > 0) TagPill("容量 ${s.volumeKg.toInt()} kg", bg = palette.surface, fg = palette.onSurfaceVariant)
                                            if (cardioMin > 0) TagPill("有氧 ${cardioMin.toInt()} 分", bg = palette.surface, fg = palette.onSurfaceVariant)
                                        }
                                        if (s.avgHeartRate != null) {
                                            Text("平均心率 ${s.avgHeartRate}", fontSize = 11.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        val prInfos = remember(s.id, state.history) { com.personal.fitlog.core.WorkoutPrDetector.detectRecordPrs(s, state.history) }
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            s.records.forEachIndexed { idx, r ->
                                                val lib = libForRecord(r.libId, r.name)
                                                RecordExerciseCard(
                                                    record = r,
                                                    lib = lib,
                                                    onOpenDetail = if (lib != null) ({ detailRecordLib = lib }) else null,
                                                    prLabel = prInfos.getOrNull(idx)?.badge
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (!isFuture) {
                            Spacer(Modifier.height(6.dp))
                            TonalButton(onClick = { showBackfill = true }, modifier = Modifier.fillMaxWidth(), containerColor = palette.accentSoft, contentColor = palette.accentSoftText) {
                                Text("+ 补记这天训练", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Nutrition section
                    SectionCard(contentPadding = PaddingValues(12.dp)) {
                        val totalK = dayMeals.sumOf { it.kcal }.toInt()
                        SectionTitle("饮食记录（${dayMeals.size} 条 · $totalK kcal）")
                        if (dayMeals.isEmpty()) {
                            Text("这天还没有记餐", fontSize = 12.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
                        } else {
                            dayMeals.forEach { m ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { detailMeal = m }.padding(vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(m.name, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val sl = state.settings.mealSlots.firstOrNull { it.id == m.slotId }?.label?.replace(Regex("^\\d{2}:\\d{2}\\s*"), "") ?: m.slotId
                                        Text("$sl · ${m.kcal.toInt()} kcal · 蛋白 ${m.proteinG.toInt()}g", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                                    }
                                    Text("详情 ›", fontSize = 11.sp, color = palette.accentSoftText, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        if (!isFuture) {
                            Spacer(Modifier.height(6.dp))
                            TonalButton(onClick = { showAddMeal = true }, modifier = Modifier.fillMaxWidth(), containerColor = palette.accentSoft, contentColor = palette.accentSoftText) {
                                Text("+ 给这天记一餐", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Water & check-ins
                    SectionCard(contentPadding = PaddingValues(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("喝水：$dayWater ml", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                                Text("汇报打卡：${dayCheckIns.size} 条", fontSize = 11.sp, color = palette.onSurfaceVariant)
                            }
                            TonalButton(onClick = { repo.addWater(dateStr, 250); toast("已给 $dateStr 加 250ml 水") }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                Text("+250ml 水", fontSize = 12.sp)
                            }
                        }
                        if (dayCheckIns.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            dayCheckIns.take(3).forEach { c ->
                                Text("• ${c.title.ifBlank { c.note }.take(60)}", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
    }
    }

    detailRecordLib?.let { lib ->
        ExerciseDetailDialog(
            lib = lib,
            customMediaUri = state.customMedia[lib.id],
            onSetCustomMedia = { uri -> repo.setCustomMedia(lib.id, uri) },
            onDismiss = { detailRecordLib = null },
            onAddToPlan = null,
            savedLinks = state.customTutorials[lib.id] ?: emptyList(),
            onAddLink = { title, url -> repo.addTutorialLink(lib.id, title, url); toast("已收藏到「${lib.name}」的教学链接") },
            onRemoveLink = { idx -> repo.removeTutorialLink(lib.id, idx) },
            history = state.history
        )
    }

    detailMeal?.let { m ->
        val liveMeal = state.nutritionDays[dateStr]?.meals?.firstOrNull { it.id == m.id } ?: m
        MealDetailDialog(
            meal = liveMeal, dateStr = dateStr, slots = state.settings.mealSlots,
            onDismiss = { detailMeal = null },
            onSave = { updated ->
                val ok = repo.updateMeal(dateStr, updated)
                if (ok) toast("已更新「${updated.name}」")
                ok
            },
            onDeleteRequest = { target ->
                repo.deleteMeal(dateStr, target.id, deletePhotosNow = false)
                toast("已删除「${target.name.take(12)}」")
                repo.cleanupOrphanPhotos(target.photoNames)
            }
        )
    }

    if (showBackfill) {
        DayBackfillDialog(
            dateStr = dateStr, state = state,
            onDismiss = { showBackfill = false },
            onConfirm = { plan ->
                runCatching { repo.logPastWorkout(dateStr, plan) }
                    .onSuccess { showBackfill = false; toast("已给 $dateStr 补记「${plan.name}」训练！") }
                    .onFailure { e -> toast("补记失败：${e.message}") }
            }
        )
    }

    if (showAddMeal) {
        DayQuickMealDialog(
            dateStr = dateStr, slots = state.settings.mealSlots, presets = state.mealPresets,
            onDismiss = { showAddMeal = false },
            onSave = { slotId, name, k, p, c, f, note ->
                repo.addMeal(dateStr, slotId, name, k, p, c, f, savePreset = false, note = note)
                showAddMeal = false
                toast("已记入 $dateStr 的「$name」（${k.toInt()} kcal）")
            }
        )
    }

    deleteSessionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteSessionTarget = null },
            title = { Text("删除这条训练记录？") },
            text = { Text("将从历史记录与热力图中删除 $dateStr 的「${target.planName}」（不会删除训练日模板，操作不可撤销）。") },
            confirmButton = {
                Button(onClick = { repo.deleteHistory(target.id); deleteSessionTarget = null; toast("已删除该训练记录") }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("确认删除") }
            },
            dismissButton = { TextButton(onClick = { deleteSessionTarget = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun DayBackfillDialog(dateStr: String, state: AppState, onDismiss: () -> Unit, onConfirm: (WorkoutPlan) -> Unit) {
    var selectedId by remember { mutableStateOf(state.plans.firstOrNull()?.id ?: "") }
    val chosen = state.plans.firstOrNull { it.id == selectedId } ?: state.plans.firstOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("补记 $dateStr 训练", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("按所选训练日模板的组数与参考重量生成一条已完成记录。", fontSize = 12.sp, color = LocalFitPalette.current.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                if (state.plans.isEmpty()) {
                    Text("当前没有训练日模板，请先创建或套用模板。", fontSize = 12.sp, color = FitRed)
                } else {
                    state.plans.forEach { p ->
                        Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { selectedId = p.id }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = chosen?.id == p.id, onClick = { selectedId = p.id })
                            Text(p.name, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { PrimaryButton(onClick = { chosen?.let { onConfirm(it) } }, enabled = chosen != null, shape = RoundedCornerShape(12.dp)) { Text("确认补记") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun DayQuickMealDialog(
    dateStr: String, slots: List<MealSlot>, presets: List<MealPreset>,
    onDismiss: () -> Unit, onSave: (String, String, Double, Double, Double, Double, String) -> Unit
) {
    var slotId by remember { mutableStateOf(slots.firstOrNull()?.id ?: "other") }
    var name by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf("") }
    var pro by remember { mutableStateOf("") }
    var carb by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        title = { Text("给 $dateStr 记一餐", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("所属餐次", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                HorizontalChipRow {
                    slots.forEach { s -> ChoiceChipSimple(s.label.replace(Regex("^\\d{2}:\\d{2}\\s*"), ""), slotId == s.id, { slotId = s.id }) }
                }
                val relPresets = presets.filter { it.slotId == slotId }.take(4)
                if (relPresets.isNotEmpty()) {
                    Text("点预设快速填入：", fontSize = 11.sp, color = LocalFitPalette.current.onSurfaceVariant)
                    relPresets.forEach { p ->
                        Surface(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable {
                            name = p.name; kcal = p.kcal.toInt().toString(); pro = p.proteinG.toInt().toString(); carb = p.carbG.toInt().toString(); fat = p.fatG.toInt().toString()
                        }.padding(vertical = 5.dp), color = LocalFitPalette.current.surfaceAlt) {
                            Text("• ${p.name.take(22)}（${p.kcal.toInt()}kcal）", fontSize = 11.5.sp, modifier = Modifier.padding(8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                SoftTextField(value = name, onValueChange = { name = it }, label = { Text("吃了什么") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SoftTextField(value = kcal, onValueChange = { kcal = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("热量kcal") }, singleLine = true, modifier = Modifier.weight(1f))
                    SoftTextField(value = pro, onValueChange = { pro = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("蛋白g") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SoftTextField(value = carb, onValueChange = { carb = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("碳水g(可空)") }, singleLine = true, modifier = Modifier.weight(1f))
                    SoftTextField(value = fat, onValueChange = { fat = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("脂肪g(可空)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                SoftTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("备注(可选)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (err.isNotBlank()) Text(err, color = FitRed, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
            PrimaryButton(onClick = {
                val k = kcal.toDoubleOrNull()
                if (name.isBlank()) { err = "请填写食物名称（或点上方预设）"; return@PrimaryButton }
                if (k == null || k <= 0 || k > 3000) { err = "请填写有效热量（1~3000 kcal）"; return@PrimaryButton }
                onSave(slotId, name.trim(), k, (pro.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 300.0), (carb.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 600.0), (fat.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 250.0), note.trim())
            }, shape = RoundedCornerShape(12.dp)) { Text("记入账本") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
