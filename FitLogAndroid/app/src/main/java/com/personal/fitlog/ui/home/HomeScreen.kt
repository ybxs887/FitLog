package com.personal.fitlog.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Build
import com.personal.fitlog.ui.common.GitHubContributionCard
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import kotlin.math.roundToInt
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.ai.AiClient
import com.personal.fitlog.ai.AiMealResult
import com.personal.fitlog.core.Engine
import com.personal.fitlog.model.*
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.nutrition.toMealAiDetail
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import com.personal.fitlog.ui.common.SafeDialogFrame

@Composable
fun HomeScreen(
    state: AppState,
    app: FitApplication,
    healthSyncing: Boolean = false,
    onStartWorkout: (String) -> Unit,
    onOpenTrain: () -> Unit,
    onSyncHealth: () -> Unit = {},
    onRequestHcPermissions: () -> Unit = {},
    toast: (String) -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenAcademy: () -> Unit = {},
    onOpenDiet: () -> Unit = {},
    onOpenBody: () -> Unit = {},
    onOpenToolbox: () -> Unit = {},
    onOpenAiCoach: () -> Unit = {},
    onOpenMarket: () -> Unit = {},
    onOpenAiMeal: () -> Unit = {},
    onOpenPlansLibrary: () -> Unit = onOpenTrain,
    onOpenAiConfig: () -> Unit = {},
    onOpenStarterTemplates: () -> Unit = onOpenTrain,
    onOpenAssessment: () -> Unit = {}
) {
    val repo = app.repo
    val today = LocalDate.now()
    val palette = LocalFitPalette.current
    var previewPlanId by remember(state.activePhase, state.draft?.planId) { mutableStateOf<String?>(null) }
    var confirmPhaseTarget by remember { mutableStateOf<String?>(null) }

    val phasePlans = state.plans.filter { it.phase == state.activePhase }.sortedBy { it.code }
    val safeAdvice = com.personal.fitlog.core.LogicV2.safeRotationAdvice(state)
    val displayPlan = phasePlans.firstOrNull { it.id == previewPlanId } ?: safeAdvice.plan ?: phasePlans.firstOrNull() ?: state.plans.firstOrNull()

    val hasWorkoutToday = state.history.any { it.date == today.toString() && it.totalSets > 0 }
    val summary = Engine.computeNutrition(
        day = state.nutritionDays[today.toString()] ?: DayNutrition(today.toString(), mode = "auto"),
        health = state.healthDaily[today.toString()],
        bmr = com.personal.fitlog.core.LogicV2.effectiveBmr(state.bodyScans, state.userProfile),
        settings = state.settings,
        hasWorkoutToday = hasWorkoutToday
    )

    val latestWeight = state.bodyScans.filter { it.weightKg != null }.maxByOrNull { it.date }?.weightKg
    val latestBf = state.bodyScans.filter { it.bodyFatPct != null }.maxByOrNull { it.date }?.bodyFatPct
    val latestWaist = state.bodyScans.filter { it.waistCm != null }.maxByOrNull { it.date }?.waistCm
    val homeAssessmentMissing = remember(state.userProfile, state.bodyScans) { com.personal.fitlog.core.coach.AiTargetAdvisor.missingInputs(state) }
    // V2.15.0 (G4.2): read-only home cards contributed by enabled official home_card plugins (max 4, hidden when no data)
    val pluginHomeCards = remember(state, today) { com.personal.fitlog.core.plugin.PluginCardsEngine.homeCards(state, today) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(palette.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Greeting (concise subtitle, no ellipsis truncation!)
        item {
            val profile = state.userProfile
            val streak = com.personal.fitlog.core.LogicV2.computeStreak(state, today)
            val weekDayCn = listOf("一", "二", "三", "四", "五", "六", "日")[today.dayOfWeek.value - 1]
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).clickable { onOpenSettings() }) {
                    Surface(modifier = Modifier.size(44.dp), shape = CircleShape, color = palette.accentSoft) {
                        Box(contentAlignment = Alignment.Center) {
                            if (profile.avatarPhotoName.isNotBlank()) {
                                StoredPhoto(profile.avatarPhotoName, modifier = Modifier.fillMaxSize().clip(CircleShape))
                            } else {
                                Text(profile.nickname.take(1), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                            }
                        }
                    }
                    Spacer(Modifier.width(11.dp))
                    Column {
                        Text("你好，${profile.nickname}", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(2.dp))
                        Text("${today.monthValue}月${today.dayOfMonth}日 周$weekDayCn · 连续 ${streak} 天", fontSize = 12.sp, color = palette.onSurfaceVariant, maxLines = 1)
                    }
                }
                if (state.plans.any { it.phase == "P2" }) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                            confirmPhaseTarget = if (state.activePhase == "P2") "P1" else "P2"
                        },
                        color = palette.surface, shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(when (state.activePhase) { "P2" -> "阶段二"; "CUSTOM" -> "自定义"; else -> "阶段一" }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "切换阶段", tint = palette.onSurfaceVariant, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }

        // 3. Training Hero Card (white button on dark hero, with mini body muscle preview)
        item(key = "training_hero") {
            val libList = remember(state.customExercises) { app.repo.allLibrary() }
            val libById = remember(libList) { libList.associateBy { it.id } }
            val ctxMuscle = androidx.compose.ui.platform.LocalContext.current
            val mVer by com.personal.fitlog.core.muscle.MuscleCatalogRepo.readyVersion.collectAsState()
            LaunchedEffect(Unit) { runCatching { com.personal.fitlog.core.muscle.MuscleCatalogRepo.ensureLoaded(ctxMuscle) } }
            val mCatalog = if (mVer >= 0) com.personal.fitlog.core.muscle.MuscleCatalogRepo.catalog else null
            val heroWeights = remember(displayPlan, mCatalog, mVer) {
                if (displayPlan != null && mCatalog != null) mCatalog.weightsForPlanExercises(displayPlan.exercises) { pe -> pe.libId.takeIf { id -> id.isNotBlank() }?.let { libById[it] } } else emptyMap()
            }
            val curDraft = state.draft
            val isCurDraft = displayPlan != null && curDraft != null && curDraft.planId == displayPlan.id
            val heroDone = if (isCurDraft) curDraft?.exercises?.sumOf { e -> e.sets.count { it.done && !it.warmup } } ?: 0 else 0
            val heroTot = if (isCurDraft) curDraft?.exercises?.sumOf { e -> e.sets.count { !it.warmup } } ?: 0 else 0

            Surface(modifier = Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(palette.heroBg, palette.heroSoft)), RoundedCornerShape(22.dp)), color = androidx.compose.ui.graphics.Color.Transparent, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("今日训练建议", color = Color(0xFFF3F4F6), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Surface(
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                val poolPlans = if (state.plans.any { it.phase == "P2" }) phasePlans else state.plans
                                if (poolPlans.isNotEmpty()) {
                                    val curIdx = poolPlans.indexOfFirst { it.id == displayPlan?.id }
                                    previewPlanId = poolPlans[(curIdx + 1) % poolPlans.size].id
                                } else onOpenStarterTemplates()
                            },
                            color = Color(0x33FFFFFF), shape = RoundedCornerShape(8.dp)
                        ) { Text(if (state.plans.isEmpty()) "去选模板" else "换一换", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(displayPlan?.name ?: "还没有训练日模板", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(5.dp))
                            if (displayPlan != null) {
                                val setsTotal = displayPlan.exercises.sumOf { it.sets }
                                val estMin = (setsTotal * 2.4).toInt().coerceIn(25, 75)
                                Text("${displayPlan.exercises.size} 个动作 · 共 ${setsTotal} 组 · 约 $estMin~${estMin + 15} 分钟", color = Color(0xFFF3F4F6), fontSize = 12.sp)
                            } else {
                                Text("一键套用新手示例模板，立即开练", color = Color(0xFFF3F4F6), fontSize = 12.5.sp)
                            }
                        }
                        if (heroWeights.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            com.personal.fitlog.ui.muscle.MiniBodyMapThumb(
                                weights = heroWeights,
                                modifier = Modifier.size(width = 54.dp, height = 60.dp),
                                primaryColor = Color(0xFFA3E635), secondaryColor = Color(0xFF65A30D),
                                baseColor = Color(0xFF64748B), inertColor = Color(0xFF94A3B8)
                            )
                        }
                    }

                    val warn = safeAdvice.warning
                    if (warn != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(warn, color = Color(0xFFFFFFFF), fontSize = 11.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                val dp = displayPlan
                                if (dp != null) onStartWorkout(dp.id) else onOpenStarterTemplates()
                            },
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = if (palette.isDark) palette.accent else Color.White, contentColor = if (palette.isDark) palette.buttonText else Color(0xFF17191F))
                        ) {
                            Text(if (displayPlan == null) "套用新手示例模板" else if (heroDone > 0) "继续训练（已勾 $heroDone/$heroTot 组）" else "开始训练", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (displayPlan != null) {
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                        if (displayPlan != null) {
                            Surface(
                                modifier = Modifier.height(46.dp).clip(RoundedCornerShape(12.dp)).clickable { onOpenPlansLibrary() },
                                color = palette.heroSoft, shape = RoundedCornerShape(12.dp)
                            ) {
                                Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                    Text("训练日", fontSize = 13.sp, color = Color(0xFFE5E7EB), fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. 训练热力图（首页默认展示近 10 周贡献格，直接放在今日训练下方，首屏可见）
        item {
            GitHubContributionCard(state, app = app, toast = toast)
        }

        // 4. Two quick overview cards: Diet & Body (tap to open dedicated pages)
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // Diet overview
                Surface(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable { onOpenDiet() },
                    color = palette.surface, shape = RoundedCornerShape(18.dp)
                ) {
                    Column(modifier = Modifier.padding(15.dp)) {
                        Text("今日饮食 ›", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${summary.consumedKcal}", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1)
                            Text(" /${summary.targetKcal}", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(bottom = 2.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        RoundedProgressBar(pct = summary.kcalPct, color = palette.accent, height = 5.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(if (summary.remainingKcal >= 0) "还可吃 ${summary.remainingKcal} kcal" else "已超出 ${-summary.remainingKcal} kcal", fontSize = 11.sp, color = if (summary.remainingKcal >= 0) palette.accentSoftText else FitRed, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
                // Body overview
                Surface(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable { onOpenBody() },
                    color = palette.surface, shape = RoundedCornerShape(18.dp)
                ) {
                    Column(modifier = Modifier.padding(15.dp)) {
                        Text("身体数据与体测 ›", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.onSurfaceVariant, maxLines = 1)
                        Spacer(Modifier.height(8.dp))
                        Text(if (latestWeight != null) "${Engine.formatNum(latestWeight, 1)} kg" else "去记体重", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        Spacer(Modifier.height(8.dp))
                        val subLine = buildString {
                            if (latestBf != null) append("体脂 ${Engine.formatNum(latestBf, 1)}%")
                            if (latestWaist != null) {
                                if (isNotEmpty()) append(" · ")
                                append("腰 ${Engine.formatNum(latestWaist, 1)}cm")
                            }
                            if (isEmpty()) append("点击查看体测档案")
                        }
                        Text(subLine, fontSize = 11.sp, color = palette.accentSoftText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(13.dp))
                    }
                }
            }
        }
        if (pluginHomeCards.isNotEmpty()) {
            item(key = "plugin_home_cards") {
                com.personal.fitlog.ui.plugins.PluginHomeCardsSection(pluginHomeCards)
            }
        }

        // V2.15.0 (G2.2 AI-2): local-rules proactive insight card — max 1 per page, collapsed by default, offline
        item(key = "ai_proactive_home") {
            val insight = remember(state, today) {
                com.personal.fitlog.core.ai.ProactiveInsightEngine.buildForPage(
                    state, com.personal.fitlog.core.ai.ProactiveInsightEngine.PAGE_HOME, today
                )
            }
            if (insight != null) {
                com.personal.fitlog.ui.common.AiProactiveInsightCard(insight = insight, onAction = { act ->
                    when (act.actionType) {
                        com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_DIET -> onOpenDiet()
                        com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_TRAIN,
                        com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_REVIEW -> onOpenTrain()
                        com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_PLANS -> onOpenPlansLibrary()
                        com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_COACH -> onOpenAiCoach()
                        else -> Unit
                    }
                })
            }
        }

        // V2.14.0: prompt based on real completeness (required assessment fields + weight), not just a stale flag
        if (homeAssessmentMissing.isNotEmpty()) {
            item(key = "ai_assessment_prompt") {
                Surface(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { onOpenAssessment() },
                    color = palette.accentSoft, shape = RoundedCornerShape(18.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(palette.surface), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = palette.accentSoftText, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("让 AI 更懂你 · 还差 ${homeAssessmentMissing.size} 项", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                            Text("补全目标、场地、作息等 ${homeAssessmentMissing.size} 项，AI 建议更贴合你并写明参考依据", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("去补全 ›", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText, maxLines = 1)
                    }
                }
            }
        }

        // 3.5 今日手表 / Health Connect 数据（步数、活动、睡眠、心率等保存到当日数据并供 AI 分析）
        item(key = "watch_today_card") {
            val hc = state.healthDaily[today.toString()]
            val dn = state.nutritionDays[today.toString()]
            val stepsVal = dn?.manualSteps ?: hc?.steps ?: dn?.sensorSteps
            val actVal = dn?.manualActiveKcal ?: hc?.activeKcal
            val sleepVal = dn?.manualSleepHours ?: hc?.sleepHours
            SectionCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("今日手表 / 健康数据", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
                        Text(
                            if (healthSyncing) "同步中…" else "同步",
                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = !healthSyncing) { onSyncHealth() }.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                        HomeWatchMetric("步数", stepsVal?.toString() ?: "--")
                        HomeWatchMetric("活动 kcal", actVal?.toInt()?.toString() ?: "--")
                        HomeWatchMetric("睡眠", sleepVal?.let { "${Engine.formatNum(it, 1)}h" } ?: "--")
                        HomeWatchMetric("平均心率", hc?.heartRateAvg?.let { "$it" } ?: "--")
                    }
                    val extraLine = buildList {
                        hc?.restingHeartRate?.let { add("静息 $it bpm") }
                        hc?.hrvRmssd?.let { add("HRV ${Engine.formatNum(it, 1)}ms") }
                        hc?.spo2Avg?.let { add("血氧 ${Engine.formatNum(it, 1)}%") }
                        hc?.exerciseMin?.let { add("运动 ${it} 分钟") }
                        hc?.distanceKm?.let { add("距离 ${Engine.formatNum(it, 2)}km") }
                    }.joinToString(" · ")
                    if (extraLine.isNotBlank()) {
                        Text(extraLine, fontSize = 11.5.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    } else if (hc == null && stepsVal == null) {
                        Text("点「同步」读取 Samsung Health / Health Connect 的步数、心率、睡眠等；也可到饮食 → 手表/同步 查看权限与手动填写", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }


        // 5. 快捷入口 + 新手 3 步引导（保留旧版首页底部引导并升级为可勾选的行动清单；完成后自动变成快捷入口）
        item(key = "home_quick_entries") {
            val mealsToday = state.nutritionDays[today.toString()]?.meals?.size ?: 0
            val stepAssessment = homeAssessmentMissing.isEmpty()
            val stepTraining = state.history.isNotEmpty()
            val stepMeal = mealsToday > 0
            val guideDone = listOf(stepAssessment, stepTraining, stepMeal).count { it }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = palette.surface, shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, palette.outline.copy(alpha = 0.85f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (guideDone < 3) "3 步开始使用 FitLog" else "快捷入口", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                            Text(
                                if (guideDone < 3) "已完成 $guideDone / 3 步；全部完成后这里会变成常用快捷入口"
                                else "工具箱 · 插件市场 · 知识中心 · AI 识菜，一键直达",
                                fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp
                            )
                        }
                        if (guideDone < 3) {
                            Surface(color = palette.accentSoft, shape = RoundedCornerShape(99.dp)) {
                                Text("$guideDone/3", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp))
                            }
                        }
                    }
                    if (guideDone < 3) {
                        Spacer(Modifier.height(10.dp))
                        HomeGuideStep("补全身体与目标画像", "让 AI 建议更贴合你，并写明参考依据", stepAssessment, onOpenAssessment)
                        HomeGuideStep("完成第一次训练", "套用新手模板或自建训练日，开始记录组次", stepTraining, onOpenTrain)
                        HomeGuideStep("记录今天的第一餐", "AI 识菜、手动记或搭配库都可以", stepMeal, onOpenDiet)
                    }
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = palette.outline.copy(alpha = 0.5f), thickness = 0.6.dp)
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        HomeQuickEntry(Icons.Default.Build, "工具箱", onOpenToolbox, Modifier.weight(1f))
                        HomeQuickEntry(Icons.Default.Extension, "插件市场", onOpenMarket, Modifier.weight(1f))
                        HomeQuickEntry(Icons.Default.School, "知识中心", onOpenAcademy, Modifier.weight(1f))
                        HomeQuickEntry(Icons.Default.Restaurant, "AI 识菜", onOpenAiMeal, Modifier.weight(1f))
                    }
                }
            }
        }
    }

    confirmPhaseTarget?.let { nextPhase ->
        AlertDialog(
            onDismissRequest = { confirmPhaseTarget = null },
            title = { Text(if (nextPhase == "P1") "切换到阶段一？" else "切换到阶段二？") },
            text = {
                val names = state.plans.filter { it.phase == nextPhase }.sortedBy { it.code }.joinToString(" / ") { it.name }
                val hasChecked = state.draft?.exercises?.any { e -> e.sets.any { it.done } } == true
                Text("切换后今日课表将包含：" + (names.ifBlank { "（该阶段暂无课表）" }) + if (hasChecked) "\n\n注意：当前有未归档勾组，确认切换会重置为新阶段第一课草稿（已归档历史不受影响）。" else "", fontSize = 12.5.sp, lineHeight = 19.sp)
            },
            confirmButton = {
                PrimaryButton(onClick = { repo.setActivePhase(nextPhase, discardDraft = true); previewPlanId = null; confirmPhaseTarget = null }, shape = RoundedCornerShape(12.dp)) { Text("确认切换") }
            },
            dismissButton = { TonalButton(onClick = { confirmPhaseTarget = null }) { Text("取消") } }
        )
    }

}

@Composable
private fun HomeGuideStep(title: String, sub: String, done: Boolean, onClick: () -> Unit) {
    val palette = LocalFitPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onClick() }.padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(22.dp).clip(CircleShape)
                .background(if (done) palette.accent else palette.surfaceAlt)
                .border(1.dp, if (done) palette.accent else palette.outline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (done) Icon(Icons.Default.Check, contentDescription = "已完成", tint = palette.accentText, modifier = Modifier.size(14.dp))
            else Text("", modifier = Modifier.size(6.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (done) palette.onSurfaceVariant else palette.onSurface)
            Text(sub, fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (done) "已完成" else "去完成 ›", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = if (done) palette.onSurfaceVariant else palette.accentSoftText, maxLines = 1)
    }
}

@Composable
private fun HomeQuickEntry(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalFitPalette.current
    Column(
        modifier = modifier.clip(RoundedCornerShape(12.dp)).clickable { onClick() }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(modifier = Modifier.size(42.dp), shape = RoundedCornerShape(14.dp), color = palette.accentSoft) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = palette.accentSoftText, modifier = Modifier.size(21.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.onSurface, maxLines = 1)
    }
}

private fun AcademyLearnedCount(state: AppState): Int = state.learnedLessons.size.coerceAtMost(12)

@Composable
fun CalorieRing(pct: Float, over: Boolean, modifier: Modifier = Modifier) {
    val track = LocalFitPalette.current.surfaceAlt
    val arcColor = if (over) FitRed else LocalFitPalette.current.accent
    Box(modifier = modifier.size(100.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val pad = stroke / 2 + 2
            val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
            drawArc(track, -90f, 360f, false, topLeft = Offset(pad, pad), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(arcColor, -90f, 360f * pct.coerceIn(0f, 1f), false, topLeft = Offset(pad, pad), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${(pct * 100).toInt()}%", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text("达成", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WatchMetric(value: String, label: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = valueColor)
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun MealEditDialog(
    initialSlot: String,
    slots: List<MealSlot>,
    initialPresetMode: Boolean = false,
    initialName: String = "",
    initialKcal: Double = 0.0,
    initialProtein: Double = 0.0,
    initialCarb: Double = 0.0,
    initialFat: Double = 0.0,
    dialogTitle: String? = null,
    slotPresetsProvider: (String) -> List<MealPreset> = { emptyList() },
    onDismiss: () -> Unit,
    onSave: (slotId: String, name: String, kcal: Double, protein: Double, carb: Double, fat: Double, saveAsPreset: Boolean) -> Unit
) {
    var slotId by remember { mutableStateOf(initialSlot) }
    var name by remember { mutableStateOf(initialName) }
    var kcal by remember { mutableStateOf(if (initialKcal > 0) initialKcal.toInt().toString() else "") }
    var pro by remember { mutableStateOf(if (initialProtein > 0) initialProtein.toInt().toString() else "") }
    var carb by remember { mutableStateOf(if (initialCarb > 0) initialCarb.toInt().toString() else "") }
    var fat by remember { mutableStateOf(if (initialFat > 0) initialFat.toInt().toString() else "") }
    var savePreset by remember { mutableStateOf(initialPresetMode) }
    var error by remember { mutableStateOf("") }
    var showGramCalc by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(false) }
    var per100Kcal by remember { mutableStateOf("") }
    var gramWeight by remember { mutableStateOf("") }

    SafeFormDialog(
        title = dialogTitle ?: (if (initialPresetMode) "新建常用餐模板" else "记录这一餐"),
        onDismiss = onDismiss,
        confirmText = "保存",
        dismissText = "取消",
        errorMessage = error.ifBlank { null },
        onConfirm = mealSave@{
                val k = kcal.toDoubleOrNull()
                val p = pro.toDoubleOrNull() ?: 0.0
                if (name.isBlank() || k == null || !k.isFinite() || !p.isFinite() || k <= 0 || k > 8000) { error = "请填写有效的名称和热量（1~8000 kcal）"; return@mealSave }
                onSave(slotId, name.trim(), k, p.coerceAtLeast(0.0), (carb.toDoubleOrNull() ?: 0.0).takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0, (fat.toDoubleOrNull() ?: 0.0).takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0, savePreset)
        }
    ) {

                Text("选择餐次", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 6.dp)) {
                    slots.forEach { s ->
                        ChoiceChipSimple(s.label, slotId == s.id, { slotId = s.id })
                    }
                }
                val guide = slots.firstOrNull { it.id == slotId }?.guide.orEmpty()
                val quickPresets = if (initialPresetMode) emptyList() else slotPresetsProvider(slotId).take(6)
                if (quickPresets.isNotEmpty()) {
                    Text("快捷填入（点一下自动填好，可再修改）", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                    HorizontalChipRow(modifier = Modifier.padding(vertical = 6.dp)) {
                        quickPresets.forEach { p ->
                            ChoiceChipSimple(
                                text = p.name.take(12) + if (p.name.length > 12) "…" else "",
                                selected = false,
                                onClick = {
                                    name = p.name
                                    kcal = p.kcal.toInt().toString()
                                    pro = p.proteinG.toInt().toString()
                                    carb = if (p.carbG > 0.0) p.carbG.toInt().toString() else ""
                                    fat = if (p.fatG > 0.0) p.fatG.toInt().toString() else ""
                                    error = ""
                                }
                            )
                        }
                    }
                }
                SoftTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("餐食名称（如 鸡胸肉糙米饭+西兰花）") },
                    placeholder = { Text("如 鸡胸肉糙米饭+西兰花", fontSize = 12.sp) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                if (guide.isNotBlank()) {
                    Text(
                        if (showGuide) "收起搭配示例 ▴" else "不知道吃啥？看这一餐的搭配示例 ›",
                        fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = LocalFitPalette.current.accentSoftText,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { showGuide = !showGuide }.padding(vertical = 6.dp)
                    )
                    if (showGuide) {
                        Surface(color = LocalFitPalette.current.accentSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                            Text(guide, fontSize = 11.5.sp, color = LocalFitPalette.current.accentSoftText, lineHeight = 17.sp, modifier = Modifier.padding(10.dp))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftTextField(value = kcal, onValueChange = { kcal = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("热量 kcal*") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    SoftTextField(value = pro, onValueChange = { pro = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("蛋白质 g*") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                Text(
                    if (showGramCalc) "收起克重换算 ▴" else "知道每100g热量和吃了几克？点这里自动算 ›",
                    fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = LocalFitPalette.current.accentSoftText,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { showGramCalc = !showGramCalc }.padding(vertical = 6.dp)
                )
                if (showGramCalc) {
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("点常见参考值可快速填入（已自动区分生/熟）：", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                                listOf(
                                    Triple("熟米饭 116", 116, "熟米饭"),
                                    Triple("生大米 346", 346, "生大米"),
                                    Triple("鸡胸(熟) 165", 165, "鸡胸肉(熟)"),
                                    Triple("燕麦(干) 377", 377, "燕麦片(干)")
                                ).forEach { (label, valK, foodName) ->
                                    ChoiceChipSimple(label, per100Kcal == valK.toString(), {
                                        per100Kcal = valK.toString()
                                        if (name.isBlank()) name = foodName
                                    })
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SoftTextField(value = per100Kcal, onValueChange = { per100Kcal = it.filter { c -> c.isDigit() || c == '.' }.take(6) }, label = { Text("每100g热量") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                                SoftTextField(value = gramWeight, onValueChange = { gramWeight = it.filter { c -> c.isDigit() || c == '.' }.take(6) }, label = { Text("吃了多少克") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(8.dp))
                            val calcK = Engine.kcalFromPer100g(per100Kcal.toDoubleOrNull() ?: 0.0, gramWeight.toDoubleOrNull() ?: 0.0)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (calcK > 0) "≈ $calcK kcal" else "输入后自动计算", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = LocalFitPalette.current.accentSoftText, modifier = Modifier.weight(1f))
                                PrimaryButton(
                                    onClick = {
                                        if (calcK !in 1..8000) {
                                            error = "请填写合理的每100g热量和克重"
                                        } else {
                                            kcal = calcK.toString()
                                            error = ""
                                            showGramCalc = false
                                        }
                                    },
                                    modifier = Modifier.height(44.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
                                ) { Text("填入热量", fontSize = 12.sp) }
                            }
                            Text("只填入上方「热量 kcal」，不改其它项。生熟热量差 2~3 倍，请按实际称重选生/熟参考。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 14.sp, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftTextField(value = carb, onValueChange = { carb = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("碳水 g(选)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    SoftTextField(value = fat, onValueChange = { fat = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("脂肪 g(选)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                }
                if (!initialPresetMode) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp).clickable { savePreset = !savePreset }) {
                        Checkbox(checked = savePreset, onCheckedChange = { savePreset = it })
                        Text("同时收藏为常用模板", fontSize = 12.sp)
                    }
                }
                if (error.isNotEmpty()) Text(error, color = FitRed, fontSize = 12.sp)
    }
}

@Composable
fun WatchManualDialog(
    initialAct: Double?,
    initialSteps: Int?,
    initialSleep: Double?,
    onDismiss: () -> Unit,
    onClear: () -> Unit,
    onSave: (Double?, Int?, Double?) -> Unit,
    onRequestHc: () -> Unit
) {
    var act by remember { mutableStateOf(initialAct?.toInt()?.toString() ?: "") }
    var step by remember { mutableStateOf(initialSteps?.toString() ?: "") }
    var sleep by remember { mutableStateOf(initialSleep?.toString() ?: "") }
    SafeFormDialog(
        title = "⌚ 手表与健康服务今日数据",
        onDismiss = onDismiss,
        onConfirm = null,
        bottomBar = {
            TonalButton(onClick = onDismiss, modifier = Modifier.weight(0.75f).height(46.dp)) { Text("取消", fontSize = 12.5.sp) }
            TonalButton(onClick = onClear, modifier = Modifier.weight(0.95f).height(46.dp), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("清除手动", fontSize = 12.sp, color = FitRed, maxLines = 1) }
            PrimaryButton(onClick = { onSave(act.toDoubleOrNull(), step.toIntOrNull(), sleep.toDoubleOrNull()) }, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).height(46.dp), contentPadding = PaddingValues(horizontal = 6.dp)) { Text("保存", fontSize = 12.5.sp) }
        }
    ) {
        Text("手动填写「全天预计活动消耗」后，按「BMR + 活动消耗 − 缺口（默认 250）」估算目标并设保底（不低于 BMR）。日常手表同步只用活动量小幅微调全天参考目标，避免中午活动量还没累积导致目标偏低。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 18.sp)
        Spacer(Modifier.height(10.dp))
        SoftTextField(value = act, onValueChange = { act = it.filter { c -> c.isDigit() } }, label = { Text("全天活动消耗 kcal (如 500，指非静息活动)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        SoftTextField(value = step, onValueChange = { step = it.filter { c -> c.isDigit() } }, label = { Text("今日步数 (如 8500)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        SoftTextField(value = sleep, onValueChange = { sleep = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("昨晚睡眠小时 (如 7.5)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        TonalButton(onClick = onRequestHc, modifier = Modifier.fillMaxWidth()) {
            Text("去授权 Health Connect 自动同步", fontSize = 12.5.sp)
        }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun SmartAiMealDialog(
    state: AppState,
    slots: List<MealSlot>,
    onDismiss: () -> Unit,
    onOpenAiConfig: () -> Unit = {},
    ensureTrialInstallId: () -> String = { state.settings.aiTrialInstallId },
    onTrialRemaining: (Double) -> Unit = {},
    onBaiduRemaining: (Int) -> Unit = {},
    initialResult: com.personal.fitlog.ai.MealAnalysis? = null,
    onSaved: (name: String, slotId: String, kcal: Double, pro: Double, carb: Double, fat: Double, photoNames: List<String>, aiDetail: MealAiDetail?) -> Unit
) {
    val palette = LocalFitPalette.current
    val defaultSlotId = remember(slots) {
        val hour = java.time.LocalTime.now().hour
        val wanted = when (hour) {
            in 6..10 -> "早"
            in 11..14 -> "午"
            in 17..20 -> "晚"
            else -> null
        }
        val matched = wanted?.let { w -> slots.firstOrNull { it.label.contains(w) } }
        (matched ?: slots.firstOrNull())?.id ?: "other"
    }
    var slotId by remember { mutableStateOf(defaultSlotId) }
    var lastResult by remember { mutableStateOf<com.personal.fitlog.ai.MealAnalysis?>(initialResult) }
    var lastPhotos by remember { mutableStateOf<List<String>>(emptyList()) }
    var lastEngineLabel by remember { mutableStateOf(if (initialResult != null) "AI 营养分析" else "") }

    var eName by remember { mutableStateOf(initialResult?.name ?: "") }
    var eKcal by remember { mutableStateOf(initialResult?.let { it.kcal.toInt().toString() } ?: "") }
    var ePro by remember { mutableStateOf(initialResult?.let { it.proteinG.toInt().toString() } ?: "") }
    var eCarb by remember { mutableStateOf(initialResult?.let { it.carbG.toInt().toString() } ?: "") }
    var eFat by remember { mutableStateOf(initialResult?.let { it.fatG.toInt().toString() } ?: "") }
    var refineNote by remember { mutableStateOf("") }
    var refineRequest by remember { mutableStateOf<Pair<String, Int>?>(null) }

    // After a result arrives, collapse the input form so result card is first; panel stays alive (hidden via 0-height layout)
    var showInputForm by remember { mutableStateOf(false) }
    var panelBusy by remember { mutableStateOf(false) }
    var panelStatus by remember { mutableStateOf("") }
    var panelError by remember { mutableStateOf("") }

    val resultBringRequester = remember { BringIntoViewRequester() }
    val scrollState = rememberScrollState()

    // V2.15.0 (AI-3): unified multimodal draft guard — recognition result becomes an editable draft; only valid + explicit confirm writes
    val mealDraft = com.personal.fitlog.core.ai.MealDraft(
        name = eName.trim().ifBlank { lastResult?.name ?: "AI 记录餐食" },
        kcal = eKcal.toDoubleOrNull() ?: 0.0,
        proteinG = ePro.toDoubleOrNull() ?: 0.0,
        carbG = eCarb.toDoubleOrNull() ?: 0.0,
        fatG = eFat.toDoubleOrNull() ?: 0.0,
        slotId = slotId,
        source = if (lastResult == null) "manual" else "ai_vision"
    )
    val mealDraftErrors = remember(mealDraft) { com.personal.fitlog.core.ai.MultimodalDraftGuard.validateMealDraft(mealDraft) }

    LaunchedEffect(lastResult) {
        val r = lastResult ?: return@LaunchedEffect
        eName = r.name
        eKcal = r.kcal.toInt().toString()
        ePro = r.proteinG.toInt().toString()
        eCarb = r.carbG.toInt().toString()
        eFat = r.fatG.toInt().toString()
        refineNote = ""
        showInputForm = false
        kotlinx.coroutines.delay(120)
        runCatching { resultBringRequester.bringIntoView() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SafeDialogFrame(
        fixedHeightFraction = 0.92f,
        maxHeightFraction = 0.92f,
        widthFraction = 0.94f,
        shape = RoundedCornerShape(24.dp),
        color = palette.surface
    ) {
Column(modifier = Modifier.fillMaxSize()) {
                // Fixed header
                Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(" 智能识菜", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = palette.onSurface)
                        Text("选方式 → 拍照或描述 → 核对数值 → 确认入账", fontSize = 11.sp, color = palette.onSurfaceVariant)
                    }
                    IconButton(onClick = onDismiss) { Text("✕", fontSize = 17.sp, color = palette.onSurfaceVariant) }
                }
                HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))

                // Single vertical scrollable column (never a Box, so result elements never overlap each other)
                Column(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState).padding(horizontal = 14.dp)) {
                    if (lastResult != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (panelBusy) "正在重新分析中…" else "✓ 分析完成 · 数值可直接修改",
                                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { showInputForm = !showInputForm },
                                enabled = !panelBusy,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(if (showInputForm) "收起拍照/输入 ▴" else "重拍 / 换方式重识 ▾", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                            }
                        }
                    }

                    // Keep analyzer composed at all times so refineRequest and photo/desc state never get destroyed,
                    // while visually collapsing it to 0 height when hidden in result view.
                    val panelVisible = lastResult == null || showInputForm
                    Column(
                        modifier = Modifier.fillMaxWidth().alpha(if (panelVisible) 1f else 0f).layout { measurable, constraints ->
                            val p = measurable.measure(constraints)
                            if (panelVisible) layout(p.width, p.height) { p.placeRelative(0, 0) }
                            else layout(p.width, 0) { p.placeRelative(0, 0) }
                        }
                    ) {
                        com.personal.fitlog.ui.nutrition.FoodAiAnalyzerPanel(
                            state = state,
                            showInlineCard = false,
                            refineRequest = refineRequest,
                            onStatusChange = { b, st, err ->
                                panelBusy = b; panelStatus = st; panelError = err
                            },
                            onOpenAiConfig = { onDismiss(); onOpenAiConfig() },
                            ensureTrialInstallId = ensureTrialInstallId,
                            onTrialRemaining = onTrialRemaining,
                            onBaiduRemaining = onBaiduRemaining,
                            initialSlotId = slotId,
                            onSlotChange = { slotId = it }
                        ) { analysis, photos, engineLabel ->
                            lastResult = analysis
                            lastPhotos = photos
                            lastEngineLabel = engineLabel
                        }
                    }

                    // Live status & errors surfaced in result view even when input form is collapsed
                    if (lastResult != null && panelBusy) {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accent)
                            Text(if (panelStatus.isNotBlank()) panelStatus else "AI 正在重新计算营养…", fontSize = 11.5.sp, color = palette.accentSoftText)
                        }
                    }
                    if (lastResult != null && !panelBusy && panelError.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Surface(color = FitRed.copy(alpha = 0.08f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Text("重算提示：$panelError", fontSize = 11.5.sp, color = FitRed, lineHeight = 17.sp, modifier = Modifier.padding(10.dp))
                        }
                    }

                    if (lastResult != null) {
                        val r = lastResult!!
                        Spacer(Modifier.height(8.dp))
                        Box(modifier = Modifier.fillMaxWidth().bringIntoViewRequester(resultBringRequester)) {
                            com.personal.fitlog.ui.nutrition.MealAnalysisCard(r, "营养估算结果 · 分项与总热量已对齐")
                        }
                        Spacer(Modifier.height(10.dp))

                        Surface(color = palette.accentSoft.copy(alpha = 0.55f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("分量猜得不对？一句话纠正后自动重算", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = palette.accentSoftText)
                                Text("例：菜其实有350g、酱两勺约30g / 两人吃我只吃了一半", fontSize = 11.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    SoftTextField(
                                        value = refineNote,
                                        onValueChange = { refineNote = it.take(120) },
                                        placeholder = { Text("输入真实分量…", fontSize = 12.sp) },
                                        singleLine = true, modifier = Modifier.weight(1f)
                                    )
                                    PrimaryButton(
                                        onClick = {
                                            val note = refineNote.trim()
                                            if (note.isNotBlank() && !panelBusy) {
                                                refineRequest = note to ((refineRequest?.second ?: 0) + 1)
                                            }
                                        },
                                        enabled = !panelBusy,
                                        shape = RoundedCornerShape(10.dp), modifier = Modifier.height(44.dp)
                                    ) { Text(if (panelBusy) "算中…" else "重算", fontSize = 12.sp) }
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Text("核对并微调最终入账数值", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                        Spacer(Modifier.height(6.dp))
                        SoftTextField(value = eName, onValueChange = { eName = it }, label = { Text("这一餐名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SoftTextField(value = eKcal, onValueChange = { eKcal = it.filter { c -> c.isDigit() || c == '.' }.take(7) }, label = { Text("热量 kcal") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            SoftTextField(value = ePro, onValueChange = { ePro = it.filter { c -> c.isDigit() || c == '.' }.take(6) }, label = { Text("蛋白 g") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SoftTextField(value = eCarb, onValueChange = { eCarb = it.filter { c -> c.isDigit() || c == '.' }.take(6) }, label = { Text("碳水 g") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            SoftTextField(value = eFat, onValueChange = { eFat = it.filter { c -> c.isDigit() || c == '.' }.take(6) }, label = { Text("脂肪 g") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        com.personal.fitlog.ui.common.AiBlockView(
                            block = com.personal.fitlog.core.ai.MultimodalDraftGuard.mealDraftBlock(
                                mealDraft, slotLabel = slots.firstOrNull { it.id == slotId }?.label.orEmpty()
                            )
                        )
                        if (mealDraftErrors.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("草稿需修正：${mealDraftErrors.first()}", fontSize = 11.5.sp, color = FitRed, lineHeight = 16.sp)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("记入到哪个餐次？", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                            slots.forEach { s -> ChoiceChipSimple(s.label.replace(Regex("^\\d{1,2}:\\d{2}\\s*"), ""), slotId == s.id, { slotId = s.id }) }
                        }
                        Spacer(Modifier.height(10.dp))
                    } else {
                        Spacer(Modifier.height(10.dp))
                    }
                }

                HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))
                // Fixed bottom action bar: always visible above nav bar & keyboard
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (lastResult == null) {
                        TonalButton(onClick = onDismiss) { Text("关闭") }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            TonalButton(onClick = onDismiss, modifier = Modifier.weight(0.7f).height(46.dp)) { Text("取消", fontSize = 13.sp) }
                            PrimaryButton(
                                onClick = {
                                    // V2.15.0: only valid drafts + explicit button tap (userConfirmed=true) can write
                                    if (com.personal.fitlog.core.ai.MultimodalDraftGuard.canWriteMeal(mealDraft, userConfirmed = true)) {
                                        val clean = com.personal.fitlog.core.ai.MultimodalDraftGuard.sanitizeMealDraft(mealDraft)
                                        val aiDetail = lastResult?.toMealAiDetail(lastEngineLabel.ifBlank { "AI 营养分析" })
                                        onSaved(clean.name, clean.slotId, clean.kcal, clean.proteinG, clean.carbG, clean.fatG, lastPhotos, aiDetail)
                                    }
                                },
                                enabled = mealDraftErrors.isEmpty(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1.6f).height(46.dp)
                            ) { Text("确认记入今日账本", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                        }
                    }
                }
            }
    }
    }
}

@Composable
fun AiMealDialog(
    state: AppState,
    context: android.content.Context,
    aiClient: AiClient,
    slots: List<MealSlot>,
    onDismiss: () -> Unit,
    onSaved: (name: String, slotId: String, kcal: Double, pro: Double, carb: Double, fat: Double) -> Unit
) {
    val scope = rememberCoroutineScope()
    var desc by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<AiMealResult?>(null) }
    var error by remember { mutableStateOf("") }
    var imgBase64 by remember { mutableStateOf<String?>(null) }
    var slotId by remember { mutableStateOf(slots.firstOrNull()?.id ?: "lunch") }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { aiClient.uriToBase64Jpeg(context, uri) } }
                    .onSuccess { imgBase64 = it; error = "" }
                    .onFailure { error = it.message ?: "图片读取失败" }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        title = { Text(" AI 估算热量与三大营养素", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (state.settings.aiKey.isBlank()) {
                    Text("还未配置 AI Key：可先在「我的 → AI 中心 → AI 接口与识菜设置」填入主模型 模型密钥（OpenAI 兼容接口），也可以直接用下方免费手动记餐。", fontSize = 12.sp, color = FitAmber)
                }
                SoftTextField(
                    value = desc, onValueChange = { desc = it },
                    label = { Text("一句话描述（如 1拳饭+150g去皮鸡腿+炒西兰花）") },
                    modifier = Modifier.fillMaxWidth(), minLines = 2
                )
                Spacer(Modifier.height(8.dp))
                TonalButton(onClick = { pickImage.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (imgBase64 == null) " 附加餐食照片（需视觉模型）" else "✓ 已附加照片（点击更换）", fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (desc.isBlank() && imgBase64 == null) { error = "请先输入食物描述或选一张照片"; return@Button }
                        loading = true; error = ""
                        scope.launch {
                            aiClient.estimateMeal(state.settings, desc, imgBase64)
                                .onSuccess { result = it; error = "" }
                                .onFailure { error = it.message ?: "估算失败，请检查网络或 Key" }
                            loading = false
                        }
                    },
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (loading) "AI 正在估算中..." else "开始 AI 估算", fontWeight = FontWeight.Bold) }

                if (error.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(error, color = FitRed, fontSize = 12.sp)
                }

                result?.let { r ->
                    Spacer(Modifier.height(12.dp))
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(r.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("热量 ${r.kcal.toInt()} kcal · 蛋白 ${r.proteinG.toInt()}g · 碳水 ${r.carbG.toInt()}g · 脂肪 ${r.fatG.toInt()}g", fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("记入到：", fontSize = 11.5.sp)
                    HorizontalChipRow {
                        slots.forEach { s -> ChoiceChipSimple(s.label, slotId == s.id, { slotId = s.id }) }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { result?.let { onSaved(it.name, slotId, it.kcal, it.proteinG, it.carbG, it.fatG) } },
                enabled = result != null && !loading
            ) { Text("确认记入") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !loading) { Text("取消") } }
    )
}

@Composable
private fun HomeWatchMetric(label: String, value: String) {
    val palette = LocalFitPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1)
        Text(label, fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1)
    }
}
