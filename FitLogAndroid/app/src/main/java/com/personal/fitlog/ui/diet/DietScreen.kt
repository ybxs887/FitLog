package com.personal.fitlog.ui.diet

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.WaterDrop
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
import kotlin.math.roundToInt
import kotlin.math.PI
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.MealPresetFilter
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
    onOpenAiConfig: () -> Unit = {},
    onOpenAiCoachPrompt: ((String) -> Unit)? = null
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    val actionSnack = LocalSnackAction.current
    val context = LocalContext.current

    val todayStr = LocalDate.now().toString()
    val hasWorkoutToday = state.history.any { it.date == todayStr }
    val day = state.nutritionDays[todayStr] ?: DayNutrition(todayStr, mode = "auto")
    val hcCache = state.healthDaily[todayStr]
    val bmr = LogicV2.effectiveBmr(state.bodyScans, state.userProfile)
    val summary = Engine.computeNutrition(day, state.healthDaily[todayStr], bmr, state.settings, hasWorkoutToday)
    val settings = state.settings

    var showMealEdit by remember { mutableStateOf<Pair<Boolean, MealSlot?>?>(null) }
    var editPreset by remember { mutableStateOf<MealPreset?>(null) }
    var showAiMeal by remember { mutableStateOf(false) }
    var showKcalDetail by remember { mutableStateOf(false) }
    var showWatchDialog by remember { mutableStateOf(false) }
    var showAiDietDetail by remember { mutableStateOf(false) }
    var showHealthHub by remember { mutableStateOf(false) }
    var hcGrantedLabels by remember { mutableStateOf<List<String>>(emptyList()) }
    var hcMissingLabels by remember { mutableStateOf<List<String>>(emptyList()) }
    var hcAvailable by remember { mutableStateOf(true) }
    LaunchedEffect(showHealthHub, healthSyncing) {
        if (showHealthHub) {
            hcAvailable = app.healthHelper.isAvailable()
            if (hcAvailable) {
                val st = app.healthHelper.permissionStatus()
                hcGrantedLabels = st.grantedLabels
                hcMissingLabels = st.missingLabels
            }
        }
    }
    var showPresetLibrary by remember { mutableStateOf(false) }
    var showFirstMealChooser by remember { mutableStateOf(false) }
    var detailMeal by remember { mutableStateOf<MealItem?>(null) }
    val sensorSteps by app.stepSensor.todaySteps.collectAsState()
    LaunchedEffect(sensorSteps, todayStr, day.manualSteps, state.healthDaily[todayStr]?.steps) {
        val st = sensorSteps
        if (st != null && st > 0 && day.manualSteps == null && state.healthDaily[todayStr]?.steps == null) {
            repo.saveSensorSteps(todayStr, st)
        }
    }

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
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("饮食与营养", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        // G1.3: 模式说明合并到副标题一行，去掉独立说明行，压缩首屏高度
                        Text(
                            if (day.mode == "auto") "自动 · 今日${if (hasWorkoutToday) "已训练，按训练日" else "未训练，按休息日"}目标"
                            else "手动 · ${if (day.mode == "train") "训练日" else "休息日"}目标（可切回自动）",
                            fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { showWatchDialog = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.DirectionsWalk, contentDescription = "手动填写步数", tint = palette.onSurfaceVariant, modifier = Modifier.size(22.dp))
                    }
                    IconButton(onClick = { showHealthHub = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Watch, contentDescription = "手表与 Health Connect 同步", tint = palette.accentSoftText, modifier = Modifier.size(22.dp))
                    }
                }
                SegmentedControl(
                    options = listOf("auto" to "自动模式", "train" to "训练日", "rest" to "休息日"),
                    selectedKey = day.mode,
                    onSelect = { repo.setDayMode(todayStr, it) }
                )
            }
        }

        // V2.15.0 (G2.2 AI-2): proactive diet insight card — max 1 per page, local rules/offline, collapsible
        item(key = "ai_proactive_diet") {
            val insight = remember(state, todayStr) {
                com.personal.fitlog.core.ai.ProactiveInsightEngine.buildForPage(
                    state, com.personal.fitlog.core.ai.ProactiveInsightEngine.PAGE_DIET, LocalDate.parse(todayStr)
                )
            }
            // V2.26: with zero meals logged the budget card + 3 direct entry actions are the hero; no explanatory insight wall.
            if (insight != null && day.meals.isNotEmpty()) {
                com.personal.fitlog.ui.common.AiProactiveInsightCard(insight = insight, onAction = { act ->
                    when (act.actionType) {
                        com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_LOG_FIRST_MEAL -> showFirstMealChooser = true
                        com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_LOG_MEAL -> {
                            val slots = settings.mealSlots
                            if (slots.isNotEmpty()) {
                                showMealEdit = Pair(false, slots.firstOrNull { it.id == suggestedSlotId() } ?: slots.first())
                            } else if (onOpenAiMeal != null) onOpenAiMeal() else showAiMeal = true
                        }
                        else -> Unit
                    }
                })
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
                    // V2.27: 热量状态词 + 训练日/休息日目标区间 + 可折叠的消耗口径（学魔训「区间＋状态＋口径」）
                    val trainT = settings.trainDayTargetKcal.coerceIn(1200, 3500)
                    val restT = settings.restDayTargetKcal.coerceIn(1200, 3500)
                    val effIsTrain = (if (day.mode == "auto") (if (hasWorkoutToday) "train" else "rest") else day.mode) == "train"
                    val statusText = when {
                        summary.consumedKcal == 0 -> "今天还没记餐"
                        summary.remainingKcal < 0 -> "已超出 ${-summary.remainingKcal} kcal"
                        summary.remainingKcal <= 100 -> "已基本达标"
                        else -> "还差 ${summary.remainingKcal} kcal 达标"
                    }
                    val over = summary.remainingKcal < 0
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = if (over) FitRed.copy(alpha = 0.12f) else palette.accentSoft, shape = RoundedCornerShape(99.dp)) {
                            Text(statusText, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = if (over) FitRed else palette.accentSoftText, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp), maxLines = 1)
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            if (showKcalDetail) "热量口径 ▴" else "热量口径 ▾",
                            fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { showKcalDetail = !showKcalDetail }.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                    if (showKcalDetail) {
                        Spacer(Modifier.height(6.dp))
                        Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("目标区间：训练日 $trainT kcal · 休息日 $restT kcal（今天按${if (effIsTrain) "训练日" else "休息日"}预设）", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.onSurface, lineHeight = 16.sp)
                                Text("基础代谢 BMR：约 ${bmr.roundToInt()} kcal（按体测/画像估算）", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                                val actLine = when (summary.activeSource) {
                                    "manual" -> "活动消耗：手动填写 ${summary.activeKcal?.roundToInt() ?: 0} kcal（按全天活动估算计入目标）"
                                    "health" -> "活动消耗：Health Connect 记录 ${summary.activeKcal?.roundToInt() ?: 0} kcal（仅超出日常基线的部分小幅计入目标，避免重复叠加）"
                                    "sensor_steps" -> "活动消耗：硬件计步估算 ${summary.activeKcal?.roundToInt() ?: 0} kcal（小幅计入目标）"
                                    else -> "活动消耗：未接入健康数据或计步，目标按训练日/休息日预设执行，不额外叠加运动消耗"
                                }
                                Text(actLine, fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                                Text("食物热效应 TEF：约 ${(summary.consumedKcal * 0.10).roundToInt()} kcal（按已吃热量的 10% 粗略估算，仅作科普参考）", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                                Text("保底规则：目标不会低于基础代谢 BMR；不同手表/手机的活动消耗口径不同，请以 7 天趋势为准。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FitProgressBar("蛋白质", "${Engine.formatNum(summary.proteinG, 1)} / ${summary.proteinTargetG} g", summary.proteinPct, palette.accent)
                    FitProgressBar("碳水", "${summary.carbG.toInt()} g（估）", (summary.carbG / (summary.carbTargetG().coerceAtLeast(1))).toFloat().coerceIn(0f, 1.2f), FitBlue)
                    FitProgressBar("脂肪", "${summary.fatG.toInt()} g（估）", (summary.fatG / (summary.fatTargetG().coerceAtLeast(1))).toFloat().coerceIn(0f, 1.2f), Color(0xFFF59E0B))
                    if (!showKcalDetail) Text(Engine.nutritionTargetSourceHint(summary.activeSource), fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp, modifier = Modifier.padding(top = 6.dp))

                    Spacer(Modifier.height(10.dp))
                    if (day.meals.isEmpty()) {
                        // V2.26: three equal, direct entry actions (AI recognition is no longer hidden behind a chooser)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton(
                                onClick = { if (onOpenAiMeal != null) onOpenAiMeal() else showAiMeal = true },
                                modifier = Modifier.weight(1.25f).height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) { Text("AI 识菜", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                            TonalButton(
                                onClick = { showMealEdit = Pair(false, null) },
                                modifier = Modifier.weight(1f).height(46.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) { Text("手动记", fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                            TonalButton(
                                onClick = { showPresetLibrary = true },
                                modifier = Modifier.weight(1f).height(46.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) { Text("搭配库", fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                        }
                    } else {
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
        }

        // V2.19.0: personalized AI diet recommendation (profile goals, preferences, allergens, meal rhythm, recent logs, RAG)
        item(key = "ai_diet_coach") {
            val advice = remember(state, todayStr) {
                runCatching { com.personal.fitlog.core.DietCoachEngine.recommend(state, LocalDate.parse(todayStr), com.personal.fitlog.core.knowledge.KnowledgePackRepo.pack) }.getOrNull()
            }
            if (advice != null) {
                SectionCard(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("AI 饮食建议", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
                            Surface(color = if (advice.isTrainingDay) palette.accentSoft else palette.surfaceAlt, shape = RoundedCornerShape(99.dp)) {
                                Text(if (advice.isTrainingDay) "训练日" else "休息日", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = if (advice.isTrainingDay) palette.accentSoftText else palette.onSurfaceVariant, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp))
                            }
                        }
                        if (!advice.profileComplete) {
                            Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(
                                   "资料还不完整，以下为按已填信息给出的参考估算；先到「我的 → AI 中心 → AI 个人评估」补全后会更准确。",
                                    fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                        Text(if (advice.profileComplete) advice.headline else "参考估算 · ${advice.headline}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, lineHeight = 18.sp)
                        Text(advice.mealPlan.joinToString(" · ") { "${it.slotLabel} ${it.targetKcal}kcal/${it.targetProteinG}g蛋白" }, fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                        if (showAiDietDetail) {
                            HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))
                            advice.mealPlan.forEach { m ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("${m.slotLabel} · ${m.targetKcal} kcal · 蛋白约 ${m.targetProteinG}g", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                                    Text(m.items.joinToString(" + "), fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                                    if (m.tip.isNotBlank()) Text("提示：${m.tip}", fontSize = 11.5.sp, color = palette.accentSoftText, lineHeight = 15.sp)
                                }
                            }
                            Text("饮水约 ${advice.hydrationMl}ml · ${advice.fiberNote}", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.5.sp)
                            advice.cautions.take(2).forEach { c -> Text("· $c", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            TonalButton(onClick = { showAiDietDetail = !showAiDietDetail }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                                Text(if (showAiDietDetail) "收起建议" else "查看分餐建议", fontSize = 12.sp)
                            }
                            TonalButton(onClick = {
                                val prompt = "根据我的目标、饮食偏好、作息和最近记录，帮我安排今天的饮食并给具体份量；如果缺关键信息先问我"
                                if (onOpenAiCoachPrompt != null) onOpenAiCoachPrompt(prompt) else toast("可在 AI 私教中询问饮食建议")
                            }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                                Text("问 AI 私教", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }


        // V2.31: hydration card — restore animated water cup/droplet (removed in G1.3 compaction) + one-tap "一键达标" target fill.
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
            SectionCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    WaterCupCanvas(
                        levelFraction = levelAnim.value,
                        wavePhase = wavePhase.value,
                        dropProgress = dropProgress.value,
                        modifier = Modifier.size(width = 54.dp, height = 66.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("今日饮水", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                            Text(
                                if (summary.waterMl >= summary.waterTargetMl) "已达标" else "还差 ${summary.waterTargetMl - summary.waterMl} ml",
                                fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0284C7), maxLines = 1
                            )
                        }
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${summary.waterMl}", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color(0xFF0284C7))
                            Text(" / ${summary.waterTargetMl} ml" + if (day.creatine) " · 含肌酸上调" else "", fontSize = 11.5.sp, color = palette.onSurfaceVariant, maxLines = 1)
                        }
                        Spacer(Modifier.height(5.dp))
                        RoundedProgressBar(pct = summary.waterPct, color = Color(0xFF38BDF8), height = 6.dp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TonalButton(
                        onClick = { repo.addWater(todayStr, -250) },
                        enabled = summary.waterMl > 0,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(0.8f).height(40.dp)
                    ) { Text("−250", fontSize = 12.sp) }
                    Button(
                        onClick = { repo.addWater(todayStr, 250); dropTrigger += 1 },
                        modifier = Modifier.weight(1.3f).height(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7), contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("+一杯 250ml", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                    TonalButton(
                        onClick = { repo.addWater(todayStr, 500); dropTrigger += 1 },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(0.8f).height(40.dp)
                    ) { Text("+500", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                }
                if (summary.waterMl < summary.waterTargetMl) {
                    val remain = summary.waterTargetMl - summary.waterMl
                    Spacer(Modifier.height(6.dp))
                    TonalButton(
                        onClick = {
                            // V2.31: one-tap reach daily water target (uses the effective target incl. creatine bump); undo via snackbar.
                            repo.addWater(todayStr, remain)
                            dropTrigger += 1
                            actionSnack?.invoke(SnackActionRequest(
                                message = "饮水已一键达标：${summary.waterTargetMl} ml",
                                actionLabel = "撤销",
                                onAction = { repo.addWater(todayStr, -remain) }
                            ))
                        },
                        containerColor = Color(0xFF0EA5E9).copy(alpha = 0.14f),
                        contentColor = Color(0xFF0369A1),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier.fillMaxWidth().height(38.dp)
                    ) {
                        Icon(Icons.Rounded.WaterDrop, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("一键达标 · 补 $remain ml", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
                val slotMeals = day.meals.filter { it.slotId == slot.id }
                if (slotMeals.isEmpty()) {
                    // 空餐次极简态：默认单行，不展示示例文案 / 快捷预设；点「+ 记」进入记录面板后才展示快捷项。
                    Surface(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { showMealEdit = Pair(false, slot) },
                        color = palette.surface, shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, palette.outline.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(slot.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.weight(1f))
                            TonalButton(
                                onClick = { showMealEdit = Pair(false, slot) },
                                containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.height(36.dp)
                            ) { Text("+ 记", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                } else {
                    SectionCard(contentPadding = PaddingValues(horizontal = 15.dp, vertical = 12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(slot.label, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                                val sk = slotMeals.sumOf { it.kcal }.toInt()
                                val sp = slotMeals.sumOf { it.proteinG }.toInt()
                                Text("已吃 $sk kcal · 蛋白 ${sp}g", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TonalButton(
                                onClick = { showMealEdit = Pair(false, slot) },
                                containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) { Text("+ 记", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                        }

                        val slotMealsDesc = slotMeals.reversed()
                        Spacer(Modifier.height(4.dp))
                        slotMealsDesc.forEachIndexed { idx, m ->
                            Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { detailMeal = m }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (m.photoNames.isNotEmpty()) {
                                    StoredPhoto(m.photoNames.first(), modifier = Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)))
                                    Spacer(Modifier.width(10.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${m.kcal.toInt()} kcal · 蛋白 ${m.proteinG.toInt()}g · 碳水 ${m.carbG.toInt()}g · 脂肪 ${m.fatG.toInt()}g", fontSize = 11.5.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "删除此餐", tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                }
                                Icon(androidx.compose.material.icons.Icons.Default.KeyboardArrowRight, contentDescription = "查看详情", tint = palette.onSurfaceVariant.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
                            }
                            if (idx < slotMealsDesc.lastIndex) HorizontalDivider(color = palette.outline.copy(alpha = 0.45f), thickness = 0.5.dp)
                        }
                    }
                }
            }
        }

        // 常吃搭配：默认只露出 4 个快捷项，完整列表/搜索/管理收进「搭配库」弹层。
        if (state.mealPresets.isNotEmpty()) {
            item(key = "preset_quick_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("常吃搭配", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                            Text("点一下入账（可撤销）· 仅显示 4 个常用", fontSize = 11.sp, color = palette.onSurfaceVariant)
                        }
                        TonalButton(
                            onClick = { showPresetLibrary = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) { Text("搭配库（${state.mealPresets.size}）›", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText) }
                    }
                    HorizontalChipRow {
                        MealPresetFilter.quickStrip(state.mealPresets).forEach { p ->
                            val shortName = p.name.take(12).let { if (p.name.length > 12) "$it…" else it }
                            TonalButton(
                                onClick = { logMealWithUndo(p.slotId, p.name, p.kcal, p.proteinG, p.carbG, p.fatG) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("+ ${slotShortLabel(p.slotId)} · $shortName · ${p.kcal.toInt()}kcal", fontSize = 11.sp, color = palette.accentSoftText, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // 补剂模块下移到搭配之后，避免新用户首屏被可选项占据
        if (settings.moduleSupplements) {
            item(key = "supplement_creatine") {
                SectionCard(contentPadding = PaddingValues(horizontal = 15.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { repo.toggleCreatine(todayStr) }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("补剂 · 一水肌酸 5g", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                            Text(
                                if (day.creatine) "已记录服用（可选补剂）· 今日饮水目标已上调至 ${summary.waterTargetMl} ml"
                                else "可选补剂 · 开启后今日饮水目标由 ${settings.waterTargetMl} 上调至 ${settings.waterCreatineTargetMl} ml",
                                fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp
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
            slotPresetsProvider = { sid -> state.mealPresets.filter { it.slotId == sid } },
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

    if (showFirstMealChooser) {
        AlertDialog(
            onDismissRequest = { showFirstMealChooser = false },
            containerColor = palette.surface,
            title = { Text("记第一餐", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = palette.onSurface) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("选一种最顺手的方式开始记账：", fontSize = 12.sp, color = palette.onSurfaceVariant)
                    PrimaryButton(
                        onClick = {
                            showFirstMealChooser = false
                            if (onOpenAiMeal != null) onOpenAiMeal() else showAiMeal = true
                        },
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(" AI 拍照/文字识菜", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold) }
                    TonalButton(
                        onClick = { showFirstMealChooser = false; showMealEdit = Pair(false, null) },
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) { Text("手动记一餐", fontSize = 13.sp) }
                    TonalButton(
                        onClick = { showFirstMealChooser = false; showPresetLibrary = true },
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) { Text(" 从搭配库选（${state.mealPresets.size}）", fontSize = 13.sp) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showFirstMealChooser = false }) { Text("取消") } }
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

    if (showPresetLibrary) {
        PresetLibraryDialog(
            presets = state.mealPresets,
            slots = settings.mealSlots,
            slotShortLabel = { slotShortLabel(it) },
            onPick = { p ->
                showPresetLibrary = false
                logMealWithUndo(p.slotId, p.name, p.kcal, p.proteinG, p.carbG, p.fatG)
            },
            onEdit = { p ->
                showPresetLibrary = false
                editPreset = p
            },
            onDelete = { p ->
                repo.deletePreset(p.id)
                toast("已删除搭配「${p.name.take(10)}」")
            },
            onCreate = {
                showPresetLibrary = false
                showMealEdit = Pair(true, settings.mealSlots.firstOrNull())
            },
            onDismiss = { showPresetLibrary = false }
        )
    }

    if (showHealthHub) {
        AlertDialog(
            onDismissRequest = { showHealthHub = false },
            title = { Text("手表与每日健康数据", fontSize = 16.sp) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    if (!hcAvailable) {
                        Text("当前设备未安装/未启用 Health Connect。可先「手动填写」今日活动消耗与步数，或在应用商店更新 Health Connect。", fontSize = 11.5.sp, color = FitRed, lineHeight = 17.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                    Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                                WatchChipValue(summary.activeKcal?.toInt()?.toString() ?: "--", "活动 kcal")
                                WatchChipValue(summary.steps?.toString() ?: "--", "步数")
                                WatchChipValue(summary.sleepHours?.let { "${Engine.formatNum(it, 1)}h" } ?: "--", "睡眠")
                                WatchChipValue(hcCache?.heartRateAvg?.let { "$it" } ?: "--", "平均心率")
                            }
                            if (hcCache?.heartRateMin != null && hcCache.heartRateMax != null || hcCache?.restingHeartRate != null || hcCache?.hrvRmssd != null || hcCache?.spo2Avg != null) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                                    WatchChipValue(hcCache?.heartRateMin?.let { mn -> hcCache.heartRateMax?.let { mx -> "$mn~$mx" } ?: "$mn" } ?: "--", "心率区间")
                                    WatchChipValue(hcCache?.restingHeartRate?.toString() ?: "--", "静息心率")
                                    WatchChipValue(hcCache?.hrvRmssd?.let { "${Engine.formatNum(it, 1)}ms" } ?: "--", "HRV")
                                    WatchChipValue(hcCache?.spo2Avg?.let { "${Engine.formatNum(it, 1)}%" } ?: "--", "血氧")
                                }
                            }
                            if (hcCache?.totalKcal != null || hcCache?.distanceKm != null || hcCache?.exerciseMin != null || hcCache?.weightKg != null) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                                    WatchChipValue(hcCache?.totalKcal?.toInt()?.toString() ?: "--", "总消耗")
                                    WatchChipValue(hcCache?.distanceKm?.let { "${Engine.formatNum(it, 2)}km" } ?: "--", "距离")
                                    WatchChipValue(hcCache?.exerciseMin?.let { "${it}分" } ?: "--", "运动时长")
                                    WatchChipValue(hcCache?.weightKg?.let { "${Engine.formatNum(it, 1)}kg" } ?: "--", "体重")
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (hcAvailable) {
                        Text(
                            if (hcGrantedLabels.isEmpty()) "尚未授权 Health Connect 读取权限。点下方按钮按需勾选：步数、活动消耗、总消耗、距离、运动记录、心率、静息心率、HRV、血氧、睡眠、体重、体脂。"
                            else "已授权：" + hcGrantedLabels.joinToString("、") + if (hcMissingLabels.isNotEmpty()) "\n未授权：" + hcMissingLabels.joinToString("、") else "",
                            fontSize = 11.sp, color = if (hcMissingLabels.isEmpty() && hcGrantedLabels.isNotEmpty()) palette.accentSoftText else palette.onSurfaceVariant, lineHeight = 16.sp
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    Text("三星手表 / Galaxy Watch：在 Samsung Health 中开启「与 Health Connect 同步」，再到 Health Connect → 应用权限 → FitLog 勾选上述全部读取项；同步后步数、心率、睡眠、运动等会保存到当日数据并供 AI 分析。若只读到了步数，多半是心率/体重等权限未勾选或三星健康未同步到 Health Connect。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    TonalButton(onClick = { onRequestHcPermissions() }, modifier = Modifier.fillMaxWidth()) { Text(if (hcGrantedLabels.isEmpty()) "授权 Health Connect 读取权限" else "补充 / 重新授权健康权限", fontSize = 12.sp) }
                    Spacer(Modifier.height(6.dp))
                    TonalButton(onClick = {
                        if (!app.healthHelper.openHealthConnectSettings()) toast("未能打开系统健康设置，请手动打开：设置 → 安全与隐私 → 健康连接 / 三星健康 → 设置 → Health Connect")
                    }, modifier = Modifier.fillMaxWidth()) { Text("打开 Health Connect 设置 / 三星健康", fontSize = 12.sp) }
                    Spacer(Modifier.height(6.dp))
                    TonalButton(onClick = { showHealthHub = false; showWatchDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("手动填写今日活动消耗/步数/睡眠", fontSize = 12.sp) }
                }
            },
            confirmButton = {
                PrimaryButton(onClick = onSyncHealth, enabled = !healthSyncing, shape = RoundedCornerShape(12.dp)) { Text(if (healthSyncing) "同步中..." else "立即同步", fontSize = 13.sp) }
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
            ensureTrialInstallId = { repo.ensureTrialInstallId() },
            onTrialRemaining = { fen -> repo.update { st -> st.copy(settings = st.settings.copy(aiTrialRemainingFen = fen)) } },
            onBaiduRemaining = { rem -> repo.update { st -> st.copy(settings = st.settings.copy(aiTrialBaiduRemaining = rem)) } },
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

@Composable
private fun PresetLibraryDialog(
    presets: List<MealPreset>,
    slots: List<MealSlot>,
    slotShortLabel: (String) -> String,
    onPick: (MealPreset) -> Unit,
    onEdit: (MealPreset) -> Unit,
    onDelete: (MealPreset) -> Unit,
    onCreate: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalFitPalette.current
    var query by remember { mutableStateOf("") }
    var slotFilter by remember { mutableStateOf("all") }
    var manageMode by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<MealPreset?>(null) }

    val filtered = remember(presets, query, slotFilter) {
        MealPresetFilter.filter(
            presets = presets,
            query = query,
            slotId = slotFilter,
            slotLabel = slotShortLabel
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SafeDialogFrame(
            fixedHeightFraction = 0.88f,
            maxHeightFraction = 0.92f,
            widthFraction = 0.95f,
            shape = RoundedCornerShape(24.dp),
            color = palette.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("搭配库（${presets.size}）", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                        Text("点一下记入对应餐次 · 误点可撤销", fontSize = 11.sp, color = palette.onSurfaceVariant)
                    }
                    TextButton(
                        onClick = { manageMode = !manageMode },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) { Text(if (manageMode) "完成管理" else "管理", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText) }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "关闭搭配库", tint = palette.onSurfaceVariant) }
                }
                HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))

                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftTextField(
                        value = query, onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("搜索搭配名称或餐次…", fontSize = 12.5.sp) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
                        shape = RoundedCornerShape(12.dp)
                    )
                    HorizontalChipRow {
                        ChoiceChipSimple("全部", slotFilter == "all", { slotFilter = "all" })
                        slots.forEach { s ->
                            ChoiceChipSimple(slotShortLabel(s.id), slotFilter == s.id, { slotFilter = s.id })
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            if (presets.isEmpty()) "还没有常吃搭配\n点下方「新建搭配」保存常吃的组合" else "没有找到匹配的搭配",
                            fontSize = 12.5.sp, color = palette.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 19.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.id }) { p ->
                            Surface(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).then(
                                    if (manageMode) Modifier else Modifier.clickable { onPick(p) }
                                ),
                                color = palette.surfaceAlt,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            p.name, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                            color = palette.onSurface, lineHeight = 18.sp
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            TagPill(slotShortLabel(p.slotId), bg = palette.accentSoft, fg = palette.accentSoftText)
                                            Text(
                                               "${p.kcal.toInt()} kcal · 蛋白 ${p.proteinG.toInt()}g",
                                                fontSize = 11.5.sp, color = palette.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (manageMode) {
                                        TextButton(onClick = { onEdit(p) }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                                            Text("编辑", fontSize = 12.sp, color = palette.accentSoftText)
                                        }
                                        TextButton(onClick = { pendingDelete = p }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) {
                                            Text("删", fontSize = 12.sp, color = FitRed)
                                        }
                                    } else {
                                        TonalButton(
                                            onClick = { onPick(p) },
                                            containerColor = palette.accentSoft,
                                            contentColor = palette.accentSoftText,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier.height(36.dp)
                                        ) { Text("+ 记", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TonalButton(onClick = onCreate, modifier = Modifier.weight(1f).height(44.dp)) {
                        Text("+ 新建搭配", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    PrimaryButton(onClick = onDismiss, modifier = Modifier.weight(1f).height(44.dp), shape = RoundedCornerShape(12.dp)) {
                        Text("关闭", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    pendingDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除常吃搭配？", fontSize = 16.sp) },
            text = { Text("「${p.name.take(24)}」删除后不影响已记录的饮食账本。", fontSize = 13.sp, lineHeight = 19.sp) },
            confirmButton = {
                PrimaryButton(
                    onClick = { pendingDelete = null; onDelete(p) },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("删除", fontSize = 13.sp) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } }
        )
    }
}

private fun NutritionSummary.carbTargetG(): Int = ((targetKcal - proteinTargetG * 4 - targetKcal * 0.25) / 4).toInt().coerceAtLeast(50)
private fun NutritionSummary.fatTargetG(): Int = (targetKcal * 0.25 / 9).toInt().coerceAtLeast(30)

@Composable
private fun WatchChipValue(v: String, l: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(v, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface)
        Text(l, fontSize = 11.sp, color = LocalFitPalette.current.onSurfaceVariant)
    }
}
