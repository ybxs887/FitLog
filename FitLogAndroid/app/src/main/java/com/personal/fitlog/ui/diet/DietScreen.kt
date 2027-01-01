package com.personal.fitlog.ui.diet

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import kotlin.math.sin
import kotlin.math.PI
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.NutritionSummary
import com.personal.fitlog.core.LogicV2
import com.personal.fitlog.model.*
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.home.CalorieRing
import com.personal.fitlog.ui.home.MealEditDialog
import com.personal.fitlog.ui.home.SmartAiMealDialog
import com.personal.fitlog.ui.home.WatchManualDialog
import com.personal.fitlog.ui.theme.*
import java.time.LocalDate

/** Custom animated water cup + falling droplet & splash ripple (pure Canvas, animates only on interaction, zero image assets). */
@Composable
private fun WaterCupCanvas(
    levelFraction: Float,
    wavePhase: Float,
    dropProgress: Float,
    modifier: Modifier = Modifier
) {
    val waterBlue = Color(0xFF38BDF8)
    val deepBlue = Color(0xFF0EA5E9)
    val rimColor = Color(0xFF64748B)
    val bgCup = Color(0xFFF0F9FF)
    val dropColor = Color(0xFF0284C7)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val topY = h * 0.16f
        val botY = h * 0.95f
        val cupPath = Path().apply {
            moveTo(w * 0.16f, topY)
            lineTo(w * 0.84f, topY)
            lineTo(w * 0.73f, botY - 6.dp.toPx())
            quadraticTo(w * 0.70f, botY, w * 0.64f, botY)
            lineTo(w * 0.36f, botY)
            quadraticTo(w * 0.30f, botY, w * 0.27f, botY - 6.dp.toPx())
            close()
        }

        drawPath(cupPath, color = bgCup)

        val innerWaterTop = topY + 4.dp.toPx()
        val innerBottom = botY - 3.dp.toPx()
        val frac = levelFraction.coerceIn(0.0f, 1.0f)
        val surfaceY = innerBottom - (innerBottom - innerWaterTop) * frac

        if (frac > 0.01f) {
            clipPath(cupPath) {
                val wavePath = Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, surfaceY)
                    val steps = 24
                    for (i in 0..steps) {
                        val x = w * (i.toFloat() / steps)
                        val y = surfaceY + (1.8.dp.toPx() * sin((i.toFloat() / steps) * 2f * PI.toFloat() + wavePhase * PI.toFloat()).toFloat())
                        lineTo(x, y)
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(wavePath, brush = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(waterBlue, deepBlue), startY = surfaceY, endY = h))
            }
        }

        drawPath(cupPath, color = rimColor, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Falling droplet & splash ripple only while animation is active
        if (dropProgress < 1f) {
            val cx = w * 0.5f
            if (dropProgress < 0.56f) {
                val t = dropProgress / 0.56f
                val startDy = 2.dp.toPx()
                val endDy = (if (frac > 0.01f) surfaceY else innerBottom - 6.dp.toPx()).coerceAtMost(h - 12.dp.toPx())
                val dy = startDy + (endDy - startDy) * (t * t) // gravity acceleration feel
                val r = 4.2.dp.toPx()
                val dropPath = Path().apply {
                    moveTo(cx, dy - r * 1.6f)
                    cubicTo(cx + r * 1.3f, dy - r * 0.2f, cx + r * 1.1f, dy + r, cx, dy + r)
                    cubicTo(cx - r * 1.1f, dy + r, cx - r * 1.3f, dy - r * 0.2f, cx, dy - r * 1.6f)
                    close()
                }
                drawPath(dropPath, color = dropColor)
            } else {
                val rt = ((dropProgress - 0.56f) / 0.44f).coerceIn(0f, 1f)
                val ry = (if (frac > 0.01f) surfaceY else innerBottom - 6.dp.toPx()).coerceAtMost(h - 12.dp.toPx())
                drawCircle(color = dropColor.copy(alpha = (1f - rt) * 0.65f), radius = 4.dp.toPx() + rt * 13.dp.toPx(), center = androidx.compose.ui.geometry.Offset(cx, ry), style = Stroke(width = 1.6.dp.toPx()))
            }
        }
    }
}

/**
 * Standalone Diet tab (饮食单列一级页面): calories & macros -> hydration card (cup & drop animation) -> meal-slot diary -> quick presets.
 */
@Composable
fun DietScreen(
    state: AppState,
    app: FitApplication,
    healthSyncing: Boolean,
    onSyncHealth: () -> Unit,
    onRequestHcPermissions: () -> Unit,
    toast: (String) -> Unit,
    onOpenAiMeal: (() -> Unit)? = null,
    onOpenAiConfig: () -> Unit = {}
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    val actionSnack = LocalSnackAction.current

    val todayStr = LocalDate.now().toString()
    val hasWorkoutToday = state.history.any { it.date == todayStr }
    val day = state.nutritionDays[todayStr] ?: DayNutrition(todayStr, mode = "auto")
    val bmr = LogicV2.effectiveBmr(state.bodyScans, state.userProfile)
    val summary = Engine.computeNutrition(day, state.healthDaily[todayStr], bmr, state.settings, hasWorkoutToday)
    val settings = state.settings

    var showMealEdit by remember { mutableStateOf<Pair<Boolean, MealSlot?>?>(null) }
    var editPreset by remember { mutableStateOf<MealPreset?>(null) }
    var showAiMeal by remember { mutableStateOf(false) }
    var showWatchDialog by remember { mutableStateOf(false) }
    var showHealthHub by remember { mutableStateOf(false) }
    var showPresetManager by remember { mutableStateOf(false) }
    var detailMeal by remember { mutableStateOf<MealItem?>(null) }
    val sensorSteps by app.stepSensor.todaySteps.collectAsState()
    LaunchedEffect(sensorSteps, todayStr, day.manualSteps, state.healthDaily[todayStr]?.steps) {
        val st = sensorSteps
        if (st != null && st > 0 && day.manualSteps == null && state.healthDaily[todayStr]?.steps == null) {
            repo.saveSensorSteps(todayStr, st)
        }
    }
    var expandAllPresets by remember { mutableStateOf(false) }

    fun slotShortLabel(slotId: String): String {
        val s = settings.mealSlots.firstOrNull { it.id == slotId }
        return (s?.label ?: "加餐").replace(Regex("^\\d{2}:\\d{2}\\s*"), "")
    }

    fun suggestedSlotId(preferred: String? = null): String {
        if (preferred != null && settings.mealSlots.any { it.id == preferred }) return preferred
        val h = java.time.LocalTime.now().hour
        val prefId = when { h < 10 -> "breakfast"; h < 14 -> "lunch"; h < 16 -> "pre_workout"; else -> "dinner" }
        return if (settings.mealSlots.any { it.id == prefId }) prefId else settings.mealSlots.firstOrNull()?.id ?: "other"
    }

    fun logMealWithUndo(slotId: String, name: String, kcal: Double, pro: Double, carb: Double, fat: Double) {
        val slotIdSafe = suggestedSlotId(slotId)
        val item = repo.addMeal(todayStr, slotIdSafe, name, kcal, pro, carb, fat, savePreset = false)
        if (actionSnack != null) {
            actionSnack(SnackActionRequest(
                message = "已记入「${slotShortLabel(slotIdSafe)}」${kcal.toInt()} kcal",
                actionLabel = "撤销",
                longDuration = false,
                onAction = { repo.deleteMeal(todayStr, item.id) }
            ))
        } else {
            toast("已记入 ${kcal.toInt()} kcal · 蛋白 ${pro.toInt()}g")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(palette.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "diet_header_mode") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("饮食与营养", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        Text("按餐次记账 · 热量保底不低于 BMR", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                    }
                    Row {
                        TextButton(onClick = { showWatchDialog = true }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) {
                            Text("手动步数", fontSize = 12.sp, color = palette.onSurfaceVariant)
                        }
                        TextButton(onClick = { showHealthHub = true }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) {
                            Text("手表/同步", fontSize = 12.sp, color = palette.accentSoftText)
                        }
                    }
                }
                SegmentedControl(
                    options = listOf("auto" to "自动模式", "train" to "训练日", "rest" to "休息日"),
                    selectedKey = day.mode,
                    onSelect = { repo.setDayMode(todayStr, it) }
                )
                Text(
                    if (day.mode == "auto") "自动模式：今日${if (hasWorkoutToday) "已训练，按训练日" else "未训练，暂按休息日"}目标执行" else "已手动锁定为${if (day.mode == "train") "训练日" else "休息日"}目标（切回自动模式可随时恢复）",
                    fontSize = 11.sp, color = palette.onSurfaceVariant
                )
            }
        }

        if (settings.moduleNutrition) {
            item(key = "calorie_macro_card") {
                SectionCard(contentPadding = PaddingValues(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (summary.remainingKcal >= 0) "今日还可摄入" else "已超出热量", fontSize = 12.sp, color = palette.onSurfaceVariant)
                            Spacer(Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text("${kotlin.math.abs(summary.remainingKcal)}", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = if (summary.remainingKcal >= 0) palette.onSurface else FitRed)
                                Spacer(Modifier.width(4.dp))
                                Text("kcal", fontSize = 12.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(bottom = 5.dp))
                            }
                            Text("已吃 ${summary.consumedKcal} / 目标 ${summary.targetKcal} kcal", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                        }
                        CalorieRing(pct = summary.kcalPct, over = summary.remainingKcal < 0, modifier = Modifier.size(84.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    FitProgressBar("蛋白质", "${Engine.formatNum(summary.proteinG, 1)} / ${summary.proteinTargetG} g", summary.proteinPct, palette.accent)
                    FitProgressBar("碳水", "${summary.carbG.toInt()} g（估）", (summary.carbG / (summary.carbTargetG().coerceAtLeast(1))).toFloat().coerceIn(0f, 1.2f), FitBlue)
                    FitProgressBar("脂肪", "${summary.fatG.toInt()} g（估）", (summary.fatG / (summary.fatTargetG().coerceAtLeast(1))).toFloat().coerceIn(0f, 1.2f), Color(0xFFF59E0B))
                    Text(Engine.nutritionTargetSourceHint(summary.activeSource), fontSize = 10.sp, color = palette.onSurfaceVariant.copy(alpha = 0.8f), lineHeight = 14.sp, modifier = Modifier.padding(top = 6.dp))

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TonalButton(
                            onClick = { showMealEdit = Pair(false, null) },
                            modifier = Modifier.weight(1f).height(46.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) { Text("手动记一餐", fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                        PrimaryButton(
                            onClick = { if (onOpenAiMeal != null) onOpenAiMeal() else showAiMeal = true },
                            modifier = Modifier.weight(1.2f).height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) { Text("AI 拍照/文字识菜", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                    }
                }
            }
        }

        // Hydration & creatine moved UP right below calorie card for one-tap water logging with cup & droplet animation
        item(key = "compact_water_creatine") {
            var dropTrigger by remember { mutableIntStateOf(0) }
            val targetLevel = summary.waterPct.coerceIn(0f, 1.15f)
            val levelAnim = remember { Animatable(targetLevel) }
            val wavePhase = remember { Animatable(0f) }
            val dropProgress = remember { Animatable(1f) }

            LaunchedEffect(summary.waterMl, summary.waterTargetMl) {
                levelAnim.animateTo(targetLevel, animationSpec = tween(680, easing = FastOutSlowInEasing))
                wavePhase.animateTo(wavePhase.value + 2f, animationSpec = tween(1100, easing = LinearEasing))
            }
            LaunchedEffect(dropTrigger) {
                if (dropTrigger > 0) {
                    dropProgress.snapTo(0f)
                    dropProgress.animateTo(1f, animationSpec = tween(620, easing = LinearEasing))
                }
            }

            SectionCard(contentPadding = PaddingValues(horizontal = 15.dp, vertical = 13.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    WaterCupCanvas(
                        levelFraction = levelAnim.value,
                        wavePhase = wavePhase.value,
                        dropProgress = dropProgress.value,
                        modifier = Modifier.size(width = 64.dp, height = 76.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("今日饮水", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                            val cups = (summary.waterMl / 250.0).let { kotlin.math.round(it * 10) / 10.0 }
                            Text(if (summary.waterMl >= summary.waterTargetMl) "已达标 💧" else "已喝 ${cups} 杯", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0284C7))
                        }
                        Spacer(Modifier.height(3.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${summary.waterMl}", fontSize = 24.sp, fontWeight = FontWeight.Black, color = Color(0xFF0284C7))
                            Text(" / ${summary.waterTargetMl} ml", fontSize = 12.sp, color = palette.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(6.dp))
                        RoundedProgressBar(pct = summary.waterPct, color = Color(0xFF38BDF8), height = 6.dp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (summary.waterMl >= summary.waterTargetMl) "今日目标已达成，继续保持 💧"
                            else "还差 ${summary.waterTargetMl - summary.waterMl} ml（约 ${kotlin.math.ceil((summary.waterTargetMl - summary.waterMl) / 250.0).toInt()} 杯）" + if (day.creatine) " · 肌酸日目标已自动上调" else "",
                            fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TonalButton(
                        onClick = { repo.addWater(todayStr, -250) },
                        enabled = summary.waterMl > 0,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(0.85f).height(44.dp)
                    ) { Text("−250", fontSize = 12.sp) }
                    Button(
                        onClick = { repo.addWater(todayStr, 250); dropTrigger += 1 },
                        modifier = Modifier.weight(1.35f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7), contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("💧 +一杯 250ml", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                    TonalButton(
                        onClick = { repo.addWater(todayStr, 500); dropTrigger += 1 },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(0.85f).height(44.dp)
                    ) { Text("+500", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                }
                if (settings.moduleSupplements) {
                    HorizontalDivider(color = palette.outline.copy(alpha = 0.4f), modifier = Modifier.padding(vertical = 8.dp), thickness = 0.6.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { repo.toggleCreatine(todayStr) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("今日一水肌酸 5g", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                            Text(
                                if (day.creatine) "已记录服用（可选补剂）· 今日饮水目标已上调至 ${summary.waterTargetMl} ml"
                                else "可选补剂 · 开启后今日饮水目标由 ${settings.waterTargetMl} 上调至 ${settings.waterCreatineTargetMl} ml",
                                fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp
                            )
                        }
                        Switch(
                            checked = day.creatine,
                            onCheckedChange = { repo.toggleCreatine(todayStr) },
                            colors = SwitchDefaults.colors(checkedTrackColor = palette.buttonBg, checkedThumbColor = palette.buttonText)
                        )
                    }
                }
            }
        }

        // Meal diary right below hydration & calorie card
        item(key = "diary_section_title") {
            SectionTitle("今日饮食账本", subtitle = "点「+ 记」记账 · 点已记食物可查看/修改") {
                TextButton(onClick = { showMealEdit = Pair(false, settings.mealSlots.firstOrNull { it.id == suggestedSlotId() }) }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) { Text("+ 记一笔", fontSize = 12.5.sp) }
            }
        }

        settings.mealSlots.forEach { slot ->
            item(key = "slot_${slot.id}") {
                SectionCard(contentPadding = PaddingValues(horizontal = 15.dp, vertical = 12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(slot.label, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                            val slotMeals = day.meals.filter { it.slotId == slot.id }
                            val sk = slotMeals.sumOf { it.kcal }.toInt()
                            val sp = slotMeals.sumOf { it.proteinG }.toInt()
                            Text(if (slotMeals.isEmpty()) slot.guide else "已吃 $sk kcal · 蛋白 ${sp}g", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TonalButton(
                            onClick = { showMealEdit = Pair(false, slot) },
                            containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text("+ 记", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                    }

                    // In-slot quick presets (1-tap log right where the meal belongs)
                    val slotPresets = state.mealPresets.filter { it.slotId == slot.id }.take(2)
                    if (slotPresets.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        HorizontalChipRow {
                            slotPresets.forEach { p ->
                                val shortName = p.name.take(10).let { if (p.name.length > 10) "$it…" else it }
                                TonalButton(
                                    onClick = { logMealWithUndo(slot.id, p.name, p.kcal, p.proteinG, p.carbG, p.fatG) },
                                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)
                                ) { Text("+ $shortName", fontSize = 10.5.sp, color = palette.accentSoftText, maxLines = 1) }
                            }
                        }
                    }

                    val slotMeals = day.meals.filter { it.slotId == slot.id }.reversed()
                    if (slotMeals.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        slotMeals.forEachIndexed { idx, m ->
                            Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { detailMeal = m }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (m.photoNames.isNotEmpty()) {
                                    StoredPhoto(m.photoNames.first(), modifier = Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)))
                                    Spacer(Modifier.width(10.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${m.kcal.toInt()} kcal · 蛋白 ${m.proteinG.toInt()}g · 碳水 ${m.carbG.toInt()}g · 脂肪 ${m.fatG.toInt()}g", fontSize = 10.5.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(
                                    onClick = {
                                        if (actionSnack != null) {
                                            // Logical delete WITHOUT touching photo files; cleanup orphans only if Snackbar not undone
                                            repo.deleteMeal(todayStr, m.id, deletePhotosNow = false)
                                            actionSnack(SnackActionRequest(
                                                message = "已删除「${m.name.take(12)}」",
                                                actionLabel = "撤销",
                                                longDuration = true,
                                                onAction = { repo.restoreMeal(todayStr, m) },
                                                onDismissed = { repo.cleanupOrphanPhotos(m.photoNames) }
                                            ))
                                        } else {
                                            repo.deleteMeal(todayStr, m.id, deletePhotosNow = true)
                                            toast("已删除该条记录")
                                        }
                                    },
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "删除此餐", tint = palette.onSurfaceVariant.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
                                }
                                Icon(androidx.compose.material.icons.Icons.Default.KeyboardArrowRight, contentDescription = "查看详情", tint = palette.onSurfaceVariant.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
                            }
                            if (idx < slotMeals.lastIndex) HorizontalDivider(color = palette.outline.copy(alpha = 0.45f), thickness = 0.5.dp)
                        }
                    }
                }
            }
        }

        // Quick presets grid with slot badges, undo on tap & 全部 › expansion
        item(key = "presets_grid") {
            SectionCard(contentPadding = PaddingValues(15.dp)) {
                SectionTitle("常吃搭配", subtitle = if (state.mealPresets.size > 6) "点一下入账 · 共 ${state.mealPresets.size} 个（可撤销）" else "点一下入账（误点可撤销）") {
                    if (state.mealPresets.size > 6) {
                        TextButton(onClick = { expandAllPresets = !expandAllPresets }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                            Text(if (expandAllPresets) "收起" else "全部 ›", fontSize = 12.sp, color = palette.accentSoftText)
                        }
                    }
                    TextButton(onClick = { showPresetManager = true }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) { Text("管理", fontSize = 12.sp) }
                }
                val shownPresets = if (expandAllPresets) state.mealPresets else state.mealPresets.take(6)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    shownPresets.chunked(2).forEach { row ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { p ->
                                Surface(
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).bounceClick {
                                        logMealWithUndo(p.slotId, p.name, p.kcal, p.proteinG, p.carbG, p.fatG)
                                    },
                                    color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp)
                                ) {
                                    Column(modifier = Modifier.padding(11.dp)) {
                                        Text(slotShortLabel(p.slotId), fontSize = 10.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText)
                                        Spacer(Modifier.height(2.dp))
                                        Text(p.name, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp)
                                        Spacer(Modifier.height(4.dp))
                                        Text("+${p.kcal.toInt()} kcal · ${p.proteinG.toInt()}g蛋白", fontSize = 10.5.sp, color = palette.accentSoftText, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

    }

    detailMeal?.let { m ->
        val live = state.nutritionDays[todayStr]?.meals?.firstOrNull { it.id == m.id } ?: m
        MealDetailDialog(
            meal = live, dateStr = todayStr, slots = settings.mealSlots,
            onDismiss = { detailMeal = null },
            onSave = { updated ->
                val ok = repo.updateMeal(todayStr, updated)
                if (ok) toast("已更新「${updated.name}」${updated.kcal.toInt()} kcal")
                ok
            },
            onDeleteRequest = { target ->
                repo.deleteMeal(todayStr, target.id, deletePhotosNow = false)
                if (actionSnack != null) {
                    actionSnack(SnackActionRequest(
                        message = "已删除「${target.name.take(12)}」",
                        actionLabel = "撤销", longDuration = true,
                        onAction = { repo.restoreMeal(todayStr, target) },
                        onDismissed = { repo.cleanupOrphanPhotos(target.photoNames) }
                    ))
                } else {
                    repo.cleanupOrphanPhotos(target.photoNames)
                    toast("已删除该条记录")
                }
            }
        )
    }

    showMealEdit?.let { (presetMode, initialSlot) ->
        MealEditDialog(
            initialSlot = initialSlot?.id ?: settings.mealSlots.firstOrNull()?.id ?: "other",
            slots = settings.mealSlots,
            initialPresetMode = presetMode,
            onDismiss = { showMealEdit = null },
            onSave = { slotId, name, kcal, pro, carb, fat, saveAsPreset ->
                if (presetMode && saveAsPreset) {
                    repo.addPreset(slotId, name, kcal, pro, carb, fat)
                    toast("已添加为常吃搭配")
                } else {
                    logMealWithUndo(slotId, name, kcal, pro, carb, fat)
                }
                showMealEdit = null
            }
        )
    }

    editPreset?.let { ep ->
        MealEditDialog(
            initialSlot = ep.slotId,
            slots = settings.mealSlots,
            initialPresetMode = true,
            initialName = ep.name,
            initialKcal = ep.kcal,
            initialProtein = ep.proteinG,
            initialCarb = ep.carbG,
            initialFat = ep.fatG,
            dialogTitle = "编辑常吃搭配",
            onDismiss = { editPreset = null },
            onSave = { slotId, name, kcal, pro, carb, fat, _ ->
                repo.updatePreset(ep.copy(slotId = slotId, name = name, kcal = kcal, proteinG = pro, carbG = carb, fatG = fat))
                editPreset = null
                toast("已更新常吃搭配")
            }
        )
    }

    if (showPresetManager) {
        AlertDialog(
            onDismissRequest = { showPresetManager = false },
            title = { Text("常吃搭配管理", fontSize = 16.sp) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.mealPresets, key = { it.id }) { p ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.name, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.onSurface, maxLines = Int.MAX_VALUE, lineHeight = 17.sp)
                                Text("${p.kcal.toInt()} kcal · 蛋白 ${p.proteinG.toInt()}g · ${slotShortLabel(p.slotId)}", fontSize = 11.sp, color = palette.onSurfaceVariant)
                            }
                            TextButton(onClick = { editPreset = p }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) { Text("编辑", fontSize = 12.sp, color = palette.accentSoftText) }
                            TextButton(onClick = { repo.deletePreset(p.id) }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) { Text("删", color = FitRed, fontSize = 12.sp) }
                        }
                    }
                }
            },
            confirmButton = {
                PrimaryButton(onClick = { showPresetManager = false; showMealEdit = Pair(true, settings.mealSlots.firstOrNull()) }, shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) { Text("+ 新建搭配", fontSize = 12.5.sp) }
            },
            dismissButton = { TextButton(onClick = { showPresetManager = false }) { Text("关闭") } }
        )
    }

    if (showHealthHub) {
        AlertDialog(
            onDismissRequest = { showHealthHub = false },
            title = { Text("手表与每日健康数据", fontSize = 16.sp) },
            text = {
                Column {
                    Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceAround) {
                            WatchChipValue(summary.activeKcal?.toInt()?.toString() ?: "--", "活动 kcal")
                            WatchChipValue(summary.steps?.toString() ?: "--", "步数")
                            WatchChipValue(summary.sleepHours?.let { "${Engine.formatNum(it, 1)}h" } ?: "--", "睡眠")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("连接健康服务（Health Connect）或开启本机计步传感器后自动读取活动数据；日常手表同步只小幅上调目标，不会把中午累计不足的目标压低到 BMR 以下。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                    Spacer(Modifier.height(8.dp))
                    TonalButton(onClick = { onRequestHcPermissions() }, modifier = Modifier.fillMaxWidth()) { Text("授权 Health Connect 读取权限", fontSize = 12.sp) }
                    Spacer(Modifier.height(6.dp))
                    TonalButton(onClick = { showHealthHub = false; showWatchDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("手动填写今日活动消耗/步数", fontSize = 12.sp) }
                }
            },
            confirmButton = {
                PrimaryButton(onClick = onSyncHealth, enabled = !healthSyncing, shape = RoundedCornerShape(12.dp)) { Text(if (healthSyncing) "同步中..." else "立即同步") }
            },
            dismissButton = { TextButton(onClick = { showHealthHub = false }) { Text("关闭") } }
        )
    }

    if (showWatchDialog) {
        WatchManualDialog(
            initialAct = day.manualActiveKcal, initialSteps = day.manualSteps, initialSleep = day.manualSleepHours,
            onDismiss = { showWatchDialog = false },
            onClear = { repo.saveManualHealth(todayStr, null, null, null); showWatchDialog = false },
            onSave = { a, s, sl -> repo.saveManualHealth(todayStr, a, s, sl); showWatchDialog = false },
            onRequestHc = { showWatchDialog = false; onRequestHcPermissions() }
        )
    }

    if (showAiMeal) {
        SmartAiMealDialog(
            state = state, slots = settings.mealSlots, onDismiss = { showAiMeal = false },
            onOpenAiConfig = { showAiMeal = false; onOpenAiConfig() },
            onSaved = { name, slotId, kcal, pro, carb, fat, photoNames, aiDetail ->
                val saved = repo.addMealWithPhotos(todayStr, slotId, name, kcal, pro, carb, fat, savePreset = false, photoNames = photoNames.take(2), aiDetail = aiDetail)
                if (actionSnack != null) {
                    actionSnack(SnackActionRequest("AI 识菜已记入 ${kcal.toInt()} kcal", "撤销", false, onAction = { repo.deleteMeal(todayStr, saved.id) }))
                } else {
                    toast("AI 识菜已记入：${kcal.toInt()} kcal / ${pro.toInt()}g 蛋白")
                }
                showAiMeal = false
            }
        )
    }
}

private fun NutritionSummary.carbTargetG(): Int = ((targetKcal - proteinTargetG * 4 - targetKcal * 0.25) / 4).toInt().coerceAtLeast(50)
private fun NutritionSummary.fatTargetG(): Int = (targetKcal * 0.25 / 9).toInt().coerceAtLeast(30)

@Composable
private fun WatchChipValue(v: String, l: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(v, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface)
        Text(l, fontSize = 10.sp, color = LocalFitPalette.current.onSurfaceVariant)
    }
}
