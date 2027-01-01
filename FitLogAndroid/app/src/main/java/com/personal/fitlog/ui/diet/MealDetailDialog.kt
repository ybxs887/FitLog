package com.personal.fitlog.ui.diet

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.core.Engine
import com.personal.fitlog.model.*
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.nutrition.MealAnalysisCard
import com.personal.fitlog.ui.nutrition.toMealAnalysis
import com.personal.fitlog.ui.theme.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Detail + edit dialog for any already-logged meal (tap a logged meal row to inspect details or modify). */
@Composable
fun MealDetailDialog(
    meal: MealItem,
    dateStr: String,
    slots: List<MealSlot>,
    onDismiss: () -> Unit,
    onSave: (MealItem) -> Boolean,
    onDeleteRequest: (MealItem) -> Unit
) {
    val palette = LocalFitPalette.current
    var editMode by remember(meal.id) { mutableStateOf(false) }
    var name by remember(meal.id) { mutableStateOf(meal.name) }
    var kcal by remember(meal.id) { mutableStateOf(meal.kcal.toInt().toString()) }
    var pro by remember(meal.id) { mutableStateOf(String.format(java.util.Locale.US, "%.1f", meal.proteinG)) }
    var carb by remember(meal.id) { mutableStateOf(String.format(java.util.Locale.US, "%.1f", meal.carbG)) }
    var fat by remember(meal.id) { mutableStateOf(String.format(java.util.Locale.US, "%.1f", meal.fatG)) }
    var note by remember(meal.id) { mutableStateOf(meal.note) }
    var slotId by remember(meal.id) { mutableStateOf(meal.slotId) }
    var errMsg by remember(meal.id) { mutableStateOf("") }
    var viewerIndex by remember(meal.id) { mutableStateOf<Int?>(null) }

    val slotLabel = slots.firstOrNull { it.id == meal.slotId }?.label ?: meal.slotId
    val timeStr = runCatching {
        if (meal.timeMs > 0L) Instant.ofEpochMilli(meal.timeMs).atZone(ZoneId.systemDefault()).toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")) else ""
    }.getOrDefault("")

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        title = {
            Text(if (editMode) "修改这条饮食记录" else "餐食详情", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (meal.photoNames.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        meal.photoNames.take(6).forEachIndexed { idx, pn ->
                            StoredPhoto(pn, modifier = Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)).clickable { viewerIndex = idx })
                        }
                    }
                    Text("点图片可全屏查看 · 支持双指缩放 / 双击放大", fontSize = 10.5.sp, color = palette.onSurfaceVariant)
                }

                if (!editMode) {
                    Text(meal.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, lineHeight = 21.sp)
                    Text("$dateStr · $slotLabel" + (if (timeStr.isNotBlank()) " · $timeStr" else ""), fontSize = 11.5.sp, color = palette.onSurfaceVariant)

                    Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("热量 ${meal.kcal.toInt()} kcal", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = palette.accentSoftText)
                            Text("蛋白质 ${Engine.formatNum(meal.proteinG, 1)} g  ·  碳水 ${Engine.formatNum(meal.carbG, 1)} g  ·  脂肪 ${Engine.formatNum(meal.fatG, 1)} g", fontSize = 12.sp, color = palette.onSurface, lineHeight = 18.sp)
                            val mk = 4.0 * meal.proteinG + 4.0 * meal.carbG + 9.0 * meal.fatG
                            if (mk > 0) {
                                Text("供能比估算：蛋白 ${(4.0 * meal.proteinG / mk * 100).toInt()}% · 碳水 ${(4.0 * meal.carbG / mk * 100).toInt()}% · 脂肪 ${(9.0 * meal.fatG / mk * 100).toInt()}%", fontSize = 10.5.sp, color = palette.onSurfaceVariant)
                            }
                        }
                    }
                    if (meal.note.isNotBlank()) {
                        Text("备注：${meal.note}", fontSize = 12.sp, color = palette.onSurface, lineHeight = 18.sp)
                    }
                    val ai = meal.aiDetail
                    if (ai != null && (ai.score > 0 || ai.items.isNotEmpty() || ai.tags.isNotEmpty() || ai.warnings.isNotEmpty() || ai.advice.isNotBlank())) {
                        Text("识图营养分析（已随记录存档）", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                        MealAnalysisCard(
                            analysis = ai.toMealAnalysis(meal.name, meal.kcal, meal.proteinG, meal.carbG, meal.fatG),
                            engineLabel = ai.engineLabel.ifBlank { "AI 营养分析" },
                            showMacros = false,
                            showTitle = false
                        )
                    }
                    Text("提示：点下方「编辑」可修改食物名称、餐次与营养数值，保存后立即重算今日热量环。", fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                } else {
                    SoftTextField(value = name, onValueChange = { name = it }, label = { Text("食物名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftTextField(value = kcal, onValueChange = { kcal = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("热量kcal") }, singleLine = true, modifier = Modifier.weight(1f))
                        SoftTextField(value = pro, onValueChange = { pro = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("蛋白g") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftTextField(value = carb, onValueChange = { carb = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("碳水g") }, singleLine = true, modifier = Modifier.weight(1f))
                        SoftTextField(value = fat, onValueChange = { fat = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("脂肪g") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Text("所属餐次", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                    HorizontalChipRow {
                        slots.forEach { s ->
                            ChoiceChipSimple(s.label.replace(Regex("^\\d{2}:\\d{2}\\s*"), ""), slotId == s.id, { slotId = s.id })
                        }
                    }
                    SoftTextField(value = note, onValueChange = { note = it.take(200) }, label = { Text("备注（可选，如 分量/酱料情况）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (errMsg.isNotBlank()) Text(errMsg, color = FitRed, fontSize = 11.5.sp, modifier = Modifier.padding(bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { onDismiss(); onDeleteRequest(meal) },
                    colors = ButtonDefaults.textButtonColors(contentColor = FitRed)
                ) { Text("删除", fontSize = 12.5.sp) }
                if (editMode) {
                    PrimaryButton(
                        onClick = {
                            val k = kcal.toDoubleOrNull() ?: -1.0
                            val p = pro.toDoubleOrNull() ?: -1.0
                            val c = carb.toDoubleOrNull() ?: -1.0
                            val f = fat.toDoubleOrNull() ?: -1.0
                            if (name.trim().isBlank()) { errMsg = "食物名称不能为空"; return@PrimaryButton }
                            if (k < 0 || k > 3000 || p < 0 || p > 300 || c < 0 || c > 600 || f < 0 || f > 250) {
                                errMsg = "请填写合理营养数值（热量 0~3000，蛋白≤300，碳水≤600，脂肪≤250）"; return@PrimaryButton
                            }
                            val ok = onSave(meal.copy(name = name.trim(), slotId = slotId, kcal = k, proteinG = p, carbG = c, fatG = f, note = note.trim()))
                            if (ok) onDismiss() else errMsg = "保存失败，请重试"
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("保存修改", fontSize = 13.sp) }
                } else {
                    TonalButton(onClick = { editMode = true }, shape = RoundedCornerShape(12.dp)) { Text("编辑", fontSize = 13.sp) }
                }
            }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (editMode) editMode = false else onDismiss() }) { Text(if (editMode) "取消编辑" else "关闭") }
        }
    )

    viewerIndex?.let { idx ->
        PhotoViewerDialog(
            photoNames = meal.photoNames,
            initialIndex = idx,
            onDismiss = { viewerIndex = null }
        )
    }
}
