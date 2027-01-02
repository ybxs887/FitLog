package com.personal.fitlog.ui.train

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.personal.fitlog.core.LogicV2
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.TrainingInsights
import com.personal.fitlog.model.*
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun TrainScreen(
    state: AppState,
    app: FitApplication,
    subTab: Int,
    onSubTabChange: (Int) -> Unit,
    onStartTimer: (Int, String) -> Unit,
    toast: (String) -> Unit,
    onRequestPoster: (com.personal.fitlog.model.CheckInItem) -> Unit = {},
    sessionMode: Boolean = false,
    onExitSessionMode: () -> Unit = {},
    onBackHome: () -> Unit = {},
    onEditPlan: (String?) -> Unit = {},
    onStartPlanSession: (String) -> Unit = {},
    onEnterFocusMode: () -> Unit = {},
    onOpenTemplateLibrary: () -> Unit = {},
    onOpenMarket: () -> Unit = {},
    onOpenAcademy: () -> Unit = {},
    onOpenDiet: () -> Unit = {},
    onOpenAiCoachPrompt: (String) -> Unit = {}
) {
    val repo = app.repo

    LaunchedEffect(Unit) { repo.ensureDraftForSelected() }

    if (sessionMode) {
        ActiveWorkoutSessionView(
            state = state, app = app, onStartTimer = onStartTimer, toast = toast,
            onRequestPoster = onRequestPoster, onExitSessionMode = onExitSessionMode, onBackHome = onBackHome
        )
        return
    }

    // Collapsible Train header (enter-always): scroll list up -> header slides away to give more room;
    // scroll list down -> header comes right back; switching sub-tab expands it again.
    var headerMaxPx by remember { mutableStateOf(0) }
    var headerOffsetPx by remember { mutableStateOf(0f) }
    val trainHeaderCollapse = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
                if (headerMaxPx <= 0) return Offset.Zero
                val prev = headerOffsetPx
                val next = (prev + available.y).coerceIn(-headerMaxPx.toFloat(), 0f)
                headerOffsetPx = next
                return Offset(0f, next - prev)
            }
        }
    }
    LaunchedEffect(subTab) { headerOffsetPx = 0f }

    Column(modifier = Modifier.fillMaxSize().nestedScroll(trainHeaderCollapse)) {
        // Top bar with segmented tabs (height collapses smoothly, content bottom-aligned and clipped)
        Box(
            modifier = Modifier.fillMaxWidth()
                .clipToBounds()
                .layout { measurable, constraints ->
                    val natural = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                    if (headerMaxPx != natural.height) headerMaxPx = natural.height
                    val visH = (natural.height.toFloat() + headerOffsetPx).coerceIn(0f, natural.height.toFloat()).toInt()
                    layout(constraints.maxWidth, visH) {
                        natural.placeRelative(0, visH - natural.height)
                    }
                }
        ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 8.dp, bottom = 6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("训练", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                TonalButton(
                    onClick = { onStartTimer(90, "手动计时") },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("休息计时", fontSize = 12.sp, fontWeight = FontWeight.Medium) }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(LocalFitPalette.current.surfaceAlt).padding(4.dp)
            ) {
                listOf("今日训练", "训练日", "动作库", "训练记录").forEachIndexed { i, label ->
                    val sel = subTab == i
                    Surface(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { onSubTabChange(i) },
                        color = if (sel) MaterialTheme.colorScheme.surface else Color.Transparent,
                        shadowElevation = if (sel) 1.dp else 0.dp,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            label, fontSize = 13.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = if (sel) MaterialTheme.colorScheme.onSurface else LocalFitPalette.current.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }
        }
        }

        // Hoisted library search/filter state so switching sub-tabs never loses search or category
        val libQuery = rememberSaveable { mutableStateOf("") }
        val libTypeFilter = rememberSaveable { mutableStateOf("all") }
        val libMuscleFilter = rememberSaveable { mutableStateOf("全部部位") }
        // 临时动作加入方式：默认仅改本次；用户可切到「同步模板」让新增动作回写训练日课表。
        var syncLibraryAddsToPlan by rememberSaveable { mutableStateOf(false) }

        Box(modifier = Modifier.weight(1f)) {
        when (subTab) {
            0 -> WorkoutLoggerView(
                state, app, onStartTimer, toast, onOpenLibrary = { onSubTabChange(2) },
                onRequestPoster = onRequestPoster, onEditPlanTemplate = onEditPlan,
                onOpenPlansLibrary = { onSubTabChange(1) }, onEnterFocusMode = onEnterFocusMode,
                onOpenTemplateLibrary = onOpenTemplateLibrary, onOpenMarket = onOpenMarket, onOpenAcademy = onOpenAcademy,
                syncLibraryAddsToPlan = syncLibraryAddsToPlan,
                onSyncLibraryAddsChange = { syncLibraryAddsToPlan = it }
            )
            1 -> PlansLibraryView(
                state = state, app = app, toast = toast,
                onStartPlan = { pid -> onStartPlanSession(pid) },
                onEditPlan = { pid -> onEditPlan(pid) },
                onOpenTemplateLibrary = onOpenTemplateLibrary,
                onOpenMarket = onOpenMarket
            )
            // V2.30: 动作库 + 肌肉地图合并为单页 —— 无二级 Tab；搜索→肌群入口/人体地图→分类→列表；
            // 顶部只留一行「本次已有 X 个动作 + 加入方式」，把整屏高度还给列表。
            2 -> Column(modifier = Modifier.fillMaxSize()) {
                var exploreMode by rememberSaveable { mutableStateOf(false) }
                var explorerMuscleTarget by remember { mutableStateOf<String?>(null) }
                val palette = LocalFitPalette.current
                val addedCount = state.draft?.exercises?.size ?: 0
                val hasTemplateForAdds = state.draft?.planId?.let { pid -> state.plans.any { it.id == pid } } ?: false
                val libraryHeaderContent: @Composable () -> Unit = {
                    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                        if (exploreMode) {
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "‹ 返回动作库列表", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { exploreMode = false }.padding(horizontal = 6.dp, vertical = 8.dp)
                                )
                                Spacer(Modifier.weight(1f))
                                Text("点选肌群 · 按肌群组课", fontSize = 11.sp, color = palette.onSurfaceVariant)
                            }
                        } else {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(99.dp)).clickable { onSubTabChange(0) },
                                    color = palette.accentSoft, shape = RoundedCornerShape(99.dp)
                                ) {
                                    Text(
                                        "本次已有 $addedCount 个动作 · 回今日训练 ›",
                                        fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                                Surface(
                                    modifier = Modifier.clip(RoundedCornerShape(99.dp)).clickable(enabled = hasTemplateForAdds) { syncLibraryAddsToPlan = !syncLibraryAddsToPlan },
                                    color = if (syncLibraryAddsToPlan && hasTemplateForAdds) palette.buttonBg else palette.surfaceAlt,
                                    shape = RoundedCornerShape(99.dp)
                                ) {
                                    Text(
                                        when {
                                            !hasTemplateForAdds -> "仅本次（无模板）"
                                            syncLibraryAddsToPlan -> "加入：同步模板 ⇄"
                                            else -> "加入：仅本次 ⇄"
                                        },
                                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                        color = if (syncLibraryAddsToPlan && hasTemplateForAdds) palette.buttonText else palette.onSurfaceVariant,
                                        maxLines = 1, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            Text(
                                when {
                                    !hasTemplateForAdds -> "当前没有对应的训练日模板（自由训练），新增动作只会加入本次训练"
                                    syncLibraryAddsToPlan -> "新增动作会去重合并回写当前训练日模板，不覆盖原有组次"
                                    else -> "只加入今天，不改动已保存的训练日模板；点右侧可切换为同步模板"
                                },
                                fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp,
                                modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                            )
                        }
                    }
                }
                if (exploreMode) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        com.personal.fitlog.ui.muscle.MuscleExplorerView(
                            state = state, app = app, toast = toast,
                            initialMuscleSlug = explorerMuscleTarget,
                            onConsumeInitialMuscle = { explorerMuscleTarget = null },
                            onStartBuiltPlan = { pid -> onStartPlanSession(pid) },
                            onOpenAcademy = onOpenAcademy,
                            headerContent = libraryHeaderContent
                        )
                    }
                } else {
                    val hasTemplateForLibraryAdd = state.draft?.planId?.let { pid -> state.plans.any { it.id == pid } } ?: false
                    val syncActive = syncLibraryAddsToPlan && hasTemplateForLibraryAdd
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        ExerciseLibraryView(
                            state = state, app = app, toast = toast,
                            queryState = libQuery, typeFilterState = libTypeFilter, muscleFilterState = libMuscleFilter,
                            addButtonLabel = if (syncActive) "+ 同步模板" else "+ 本次",
                            detailAddLabel = if (syncActive) "加入本次并同步到模板" else "加入本次训练",
                            onAddExercise = { pe ->
                                val hasTemplate = state.draft?.planId?.let { pid -> state.plans.any { it.id == pid } } ?: false
                                if (syncLibraryAddsToPlan && hasTemplate) {
                                    repo.addPlanExerciseToDraft(pe, alsoSaveToTemplate = true)
                                    toast("已把「${pe.name}」加入本次训练并同步到模板（可继续挑选）")
                                } else {
                                    repo.addToDraftOnly(pe)
                                    toast(
                                        if (syncLibraryAddsToPlan) "当前没有对应的训练日模板，已把「${pe.name}」加入本次（仅本次）"
                                        else "已把「${pe.name}」加入本次训练（仅本次，可继续挑选）"
                                    )
                                }
                            },
                            onExploreMuscle = { slug -> explorerMuscleTarget = slug; exploreMode = true },
                            headerContent = libraryHeaderContent,
                            muscleMapEntry = {
                                // 肌群入口：不用切换二级 Tab 就能打开人体肌肉地图；下方仍保留胸/背/肩/腿等快捷筛选 chips
                                Surface(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp))
                                        .clickable { explorerMuscleTarget = null; exploreMode = true },
                                    color = palette.accentSoft, shape = RoundedCornerShape(14.dp)
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = palette.accentSoftText, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(9.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("按肌群找动作 · 人体肌肉地图", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText, maxLines = 1)
                                            Text("点选胸 / 背 / 肩 / 腿 / 臀等肌群，按肌群直接组一节课", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text("打开 ›", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText, maxLines = 1)
                                    }
                                }
                            }
                        )
                    }
                }
            }
            else -> HistoryReviewView(
                state, app, toast,
                onOpenDiet = onOpenDiet,
                onOpenPlans = { onSubTabChange(1) },
                onAskCoach = onOpenAiCoachPrompt,
                onOpenToday = { onSubTabChange(0) }
            )
        }
        }
    }
}

@Composable
private fun WorkoutLoggerView(
    state: AppState,
    app: FitApplication,
    onStartTimer: (Int, String) -> Unit,
    toast: (String) -> Unit,
    onOpenLibrary: () -> Unit,
    onRequestPoster: (com.personal.fitlog.model.CheckInItem) -> Unit,
    onEditPlanTemplate: (String?) -> Unit = {},
    onOpenPlansLibrary: () -> Unit = {},
    onEnterFocusMode: () -> Unit = {},
    onOpenTemplateLibrary: () -> Unit = {},
    onOpenMarket: () -> Unit = {},
    onOpenAcademy: () -> Unit = {},
    syncLibraryAddsToPlan: Boolean = false,
    onSyncLibraryAddsChange: (Boolean) -> Unit = {}
) {
    val repo = app.repo
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var pendingSwitchPlanId by remember { mutableStateOf<String?>(null) }
    var showImportExport by remember { mutableStateOf(false) }
    var confirmPrompt by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    val palette = LocalFitPalette.current
    var showAddExercise by remember { mutableStateOf(false) }
    var showEditPlan by remember { mutableStateOf(false) }
    var showPlanPicker by remember { mutableStateOf(false) }
    var detailLib by remember { mutableStateOf<LibraryExercise?>(null) }

    // Keypad state: (exIdx, setIdx, isWeight)
    var keypadTarget by remember { mutableStateOf<Triple<Int, Int, Boolean>?>(null) }
    var rirPickerTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var restEditTarget by remember { mutableStateOf<Int?>(null) }


    var finishedSession by remember { mutableStateOf<WorkoutSession?>(null) }
    var showQuickFinish by remember { mutableStateOf(false) }
    var pendingArchive by remember { mutableStateOf<Pair<Int, () -> Unit>?>(null) }
    var lastNewPRs by remember { mutableStateOf<List<String>>(emptyList()) }
    var swapTargetExIdx by remember { mutableStateOf<Int?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.draft?.startedAtMs) {
        if (state.draft?.startedAtMs != null) {
            while (true) {
                nowMs = System.currentTimeMillis()
                kotlinx.coroutines.delay(1000)
            }
        }
    }
    var hcSyncing by remember { mutableStateOf(false) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val scopeAct = rememberCoroutineScope()

    val phase = state.activePhase
    val hasPhases = state.plans.any { it.phase == "P2" }
    val phasePlans = (if (hasPhases) state.plans.filter { it.phase == phase } else state.plans).sortedBy { it.code }
    val draft = state.draft
    val currentPlan = if (draft != null) state.plans.firstOrNull { it.id == draft.planId } else state.plans.firstOrNull { it.id == state.selectedPlanId }
    val cardioNote = draft?.cardioNote ?: ""
    val workoutNotes = draft?.notes ?: ""
    fun requestArchive(finishAction: () -> Unit) {
        val missing = repo.missingTemplateExerciseCount()
        if (missing > 0) pendingArchive = missing to finishAction else finishAction()
    }
    fun completeInlineWorkout() {
        val curDraft = state.draft ?: return
        val prs = LogicV2.findPRsInDraft(state.history, curDraft)
        lastNewPRs = prs
        val s = repo.finishWorkout(cardioNote, workoutNotes)
        val nextPlanNameAfter = repo.state.value.draft?.planName
        showQuickFinish = false
        if (s != null) {
            com.personal.fitlog.ui.common.FeedbackFx.success(context, state.settings.hapticFeedback, state.settings.soundFeedback)
            finishedSession = s
            toast(if (nextPlanNameAfter != null) "训练已归档！已自动推进到「${nextPlanNameAfter}」" else "训练已归档！")
            if (state.settings.autoWriteHealthConnect && app.healthHelper.isAvailable()) {
                scopeAct.launch {
                    val granted = app.healthHelper.grantedPermissions()
                    if (granted.containsAll(app.healthHelper.writePermissions)) {
                        app.healthHelper.writeWorkout(s).onSuccess { id ->
                            repo.markHcSynced(s.id, id)
                            finishedSession = s.copy(hcRecordId = id.ifBlank { "synced" })
                        }
                    }
                }
            }
        } else {
            toast("请至少勾选完成 1 个正式组再归档（热身组不算正式组）")
        }
    }
    val safeAdvice = LogicV2.safeRotationAdvice(state)
    val nextSuggest = safeAdvice.plan
    val switchPhase: (String) -> Unit = { k ->
        val hasChecked = draft?.exercises?.any { e -> e.sets.any { it.done } } == true
        val targetCandidates = state.plans.filter { it.phase == k }.sortedBy { it.code }
        val targetPlan = targetCandidates.firstOrNull { it.id == state.selectedPlanId } ?: targetCandidates.firstOrNull()
        if (hasChecked && targetPlan != null && draft?.planId != targetPlan.id) {
            pendingSwitchPlanId = targetPlan.id
        } else {
            repo.setActivePhase(k, discardDraft = !hasChecked)
            if (!hasChecked) { repo.updateDraftNotes("", "") }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 96.dp), // keep last card clear of bottom nav/FAB
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // V2.7.0 Training Center 2.0: focused daily session hero; phase/plan management moves into the plan picker sheet.
        item(key = "train_hero") {
            val exs = draft?.exercises ?: emptyList()
            val totSets = exs.sumOf { e -> e.sets.count { !it.warmup } }
            val doneSets = exs.sumOf { e -> e.sets.count { it.done && !it.warmup } }
            val vol = exs.sumOf { e -> e.sets.filter { it.done && !it.warmup }.sumOf { it.kg * it.reps } }.toInt()
            val started = draft?.startedAtMs
            val elapsedSec = if (started != null) ((nowMs - started) / 1000L).coerceAtLeast(0) else 0L
            val elapsedStr = String.format(java.util.Locale.US, "%02d:%02d", elapsedSec / 60, elapsedSec % 60)
            val planTitle = currentPlan?.name ?: draft?.planName
            val estMin = if (totSets > 0) (totSets * 2.4).toInt().coerceIn(20, 75) else 0
            val hasExercises = exs.isNotEmpty()
            val lastS = state.history.filter { it.totalSets > 0 }.maxByOrNull { it.endEpochMs }
            val hintLine: String? = when {
                safeAdvice.warning != null -> safeAdvice.warning
                nextSuggest != null && currentPlan?.id != nextSuggest.id ->
                   "建议下一课：${nextSuggest.name}" + (lastS?.let { " · 上次 ${it.date.takeLast(5)} ${it.planName}" } ?: "")
                lastS != null -> "上次训练：${lastS.date.takeLast(5)} ${lastS.planName} · ${lastS.totalSets} 组 · 容量 ${lastS.volumeKg.toInt()} kg"
                else -> "还没有训练记录，从第一课开始吧"
            }
            Surface(modifier = Modifier.fillMaxWidth(), color = Color.Transparent, shape = RoundedCornerShape(22.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(palette.heroBg, palette.heroSoft)), RoundedCornerShape(22.dp))
                        .padding(16.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("今日训练", color = Color(0xFFF3F4F6), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(4.dp))
                            Text(planTitle ?: "还没有训练计划", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { showPlanPicker = true },
                            color = Color(0x33FFFFFF), shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("切换计划", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (hasExercises) {
                        Text("${exs.size} 个动作 · 共 $totSets 组 · 约 $estMin~${estMin + 15} 分钟", color = Color(0xFFE5E7EB), fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        RoundedProgressBar(pct = if (totSets > 0) doneSets.toFloat() / totSets else 0f, color = if (palette.isDark) palette.accent else Color(0xFFA3E635), height = 6.dp)
                        Spacer(Modifier.height(7.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("已完成 $doneSets / $totSets 组 · 容量 $vol kg", color = Color(0xFFF3F4F6), fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                            Text(if (started != null) "已练 $elapsedStr" else "勾第 1 组开始计时", color = Color(0xFFA3E635), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        if (draft == null || draft.exercises.isEmpty()) Text("选一套训练日模板，或从动作库自由组合；每个动作都能记录组数、重量、次数与 RIR。", color = Color(0xFFE5E7EB), fontSize = 12.sp, lineHeight = 17.sp)
                    }
                    if (!hintLine.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(hintLine, color = Color(0xFFD1D5DB), fontSize = 11.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (hasExercises) {
                            Button(
                                onClick = onEnterFocusMode,
                                modifier = Modifier.weight(1.25f).height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = if (palette.isDark) palette.accent else Color.White, contentColor = if (palette.isDark) palette.buttonText else Color(0xFF17191F))
                            ) { Text(if (doneSets > 0) "继续训练（已勾 $doneSets/$totSets）" else "进入专注训练 →", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        } else {
                            Button(
                                onClick = onOpenTemplateLibrary,
                                modifier = Modifier.weight(1.25f).height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = if (palette.isDark) palette.accent else Color.White, contentColor = if (palette.isDark) palette.buttonText else Color(0xFF17191F))
                            ) { Text("选择训练模板", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold) }
                        }
                        Surface(
                            modifier = Modifier.weight(0.9f).height(46.dp).clip(RoundedCornerShape(12.dp)).clickable {
                                if (hasExercises) showPlanPicker = true else onOpenLibrary()
                            },
                            color = Color(0x33FFFFFF), shape = RoundedCornerShape(12.dp)
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                                Text(if (hasExercises) "换训练日" else "动作库组装", fontSize = 12.5.sp, color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1)
                            }
                        }
                    }
                    if (!hasExercises) {
                        Text(
                           "一键套用新手示例模板 ›",
                            color = Color(0xFFA3E635), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().padding(top = 9.dp).clip(RoundedCornerShape(6.dp)).clickable {
                                val msg = repo.applyStarterTemplatePack(com.personal.fitlog.core.SeedData.starterTemplateOptions().first(), replaceExisting = false)
                                toast(msg)
                            }.padding(vertical = 2.dp)
                        )
                    }
                    if (hasExercises) {
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (doneSets > 0) {
                                Text(
                                   "重置勾选", color = Color(0xFFD1D5DB), fontSize = 11.sp,
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable {
                                        confirmPrompt = Triple("重置本节勾选？", "所有已勾选的组会恢复为未完成状态（保留动作与重量设置）。", { repo.resetDraftSets(); toast("已重置本节勾选") })
                                    }.padding(horizontal = 4.dp, vertical = 4.dp)
                                )
                            }
                            if (!currentPlan?.note.isNullOrBlank()) {
                                var expandNote by remember { mutableStateOf(false) }
                                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                                    Text(currentPlan?.note ?: "", color = Color(0xFFD1D5DB), fontSize = 11.5.sp, lineHeight = 15.sp, maxLines = if (expandNote) 10 else 1, overflow = TextOverflow.Ellipsis)
                                    if (draft == null || draft.exercises.isEmpty()) Text(if (expandNote) "收起说明" else "展开训练日说明 ›", color = Color(0xFFA3E635), fontSize = 11.sp, modifier = Modifier.clickable { expandNote = !expandNote })
                                }
                            }
                        }
                    }
                }
            }
        }

        // V2.15.0 (G2.2 AI-2): proactive insight card only when there is no active draft — once a training day is
        // loaded the hero already says what to do today, so a second insight card is just duplicated noise.
        if (draft == null || draft.exercises.isEmpty()) {
            item(key = "ai_proactive_train") {
                val insight = remember(state) {
                    com.personal.fitlog.core.ai.ProactiveInsightEngine.buildForPage(
                        state, com.personal.fitlog.core.ai.ProactiveInsightEngine.PAGE_TRAIN
                    )
                }
                if (insight != null) {
                    com.personal.fitlog.ui.common.AiProactiveInsightCard(insight = insight, onAction = { act ->
                        when (act.actionType) {
                            com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_PICK_PLAN -> { showPlanPicker = true }
                            com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_PLANS -> onOpenPlansLibrary()
                            else -> Unit
                        }
                    })
                }
            }
        }

        // Current draft exercises
        if (draft == null || draft.exercises.isEmpty()) {
            item(key = "empty_plan_quick_template") {
                SectionCard(contentPadding = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionTitle("第一次练？三步就上手", subtitle = "不用研究复杂设置，先把今天练完并记录下来")
                        TrainHowStep("1", "选训练日", "点上方「选择训练模板」挑推/拉/腿，或到「训练日」换一套；也可以去动作库自由组装")
                        TrainHowStep("2", "跟练勾组", "点重量/次数直接输入，做完一组按 ✓，自动启动组间休息计时；RIR 帮你判断还能做几次")
                        TrainHowStep("3", "归档复盘", "点底部「完成训练」保存历史、自动算容量/PR 与下次建议，还能生成打卡海报")
                    }
                }
            }
        } else {
            itemsIndexed(draft.exercises, key = { _, e -> e.planExId }) { exIdx, ex ->
                val pe = currentPlan?.exercises?.firstOrNull { it.id == ex.planExId }
                    ?: PlanExercise(ex.planExId, ex.name, ex.libId, ex.targetSets, ex.minReps, ex.maxReps, ex.sets.firstOrNull()?.kg ?: 0.0, ex.stepKg, ex.restSec, ex.isDuration, ex.isBodyweight, ex.pattern, ex.notes)
                val lib = remember(ex.libId, state.customExercises) {
                    app.repo.allLibrary().firstOrNull { it.id == ex.libId }
                }
                var showLastDetail by remember(ex.planExId) { mutableStateOf(false) }

                SectionCard(contentPadding = PaddingValues(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Surface(modifier = Modifier.size(30.dp), color = LocalFitPalette.current.accentSoft, shape = RoundedCornerShape(10.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("${exIdx + 1}", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText)
                            }
                        }
                        Spacer(Modifier.width(9.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(ex.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f, fill = false), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                IconButton(onClick = { detailLib = lib }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Outlined.Info, contentDescription = "动作要领", tint = LocalFitPalette.current.onSurfaceVariant, modifier = Modifier.size(17.dp))
                                }
                            }
                            val subParts = buildList {
                                val targetTxt = lib?.target?.takeIf { it.isNotBlank() } ?: lib?.category.orEmpty()
                                if (targetTxt.isNotBlank()) add(targetTxt)
                                add("${ex.sets.count { !it.warmup }} 组")
                                add("休 ${ex.restSec}s")
                            }
                            Text(subParts.joinToString(" · "), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (ex.notes.isNotBlank()) Text(ex.notes, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        IconButton(onClick = { confirmPrompt = Triple("从本次移除「${ex.name}」？", "只移除本次训练草稿中的这个动作，不会删除训练日模板里的原动作。", { repo.removeDraftExercise(exIdx); toast("已从本次移除「${ex.name}」") }) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "移除", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    // V2.10.1: concise one-line last-session hint (full details via 上次明细) instead of dumping every historical set
                    Text(
                        Engine.compactProgressionHint(pe, state.history),
                        fontSize = 11.sp, color = LocalFitPalette.current.accentSoftText, lineHeight = 16.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    val lastRec = remember(state.history, ex.libId, ex.name) { Engine.findLastExerciseRecord(state.history, ex.libId, ex.name) }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (lastRec != null) {
                                Surface(
                                    modifier = Modifier.heightIn(min = 36.dp).wrapContentWidth().clip(RoundedCornerShape(8.dp)).clickable { repo.applyLastSessionToDraftExercise(exIdx); toast("已填入未完成组数据（已勾组保持不变）") },
                                    color = LocalFitPalette.current.surfaceAlt, shape = RoundedCornerShape(8.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)) {
                                        Text("⇣ 套上次", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface)
                                    }
                                }
                            }
                            if (ex.restSec > 0) {
                                Surface(
                                    modifier = Modifier.heightIn(min = 36.dp).wrapContentWidth().clip(RoundedCornerShape(8.dp)).clickable { restEditTarget = exIdx },
                                    color = LocalFitPalette.current.surfaceAlt, shape = RoundedCornerShape(8.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)) {
                                        Text("休${ex.restSec}s · 改", fontSize = 11.5.sp, color = LocalFitPalette.current.onSurface)
                                    }
                                }
                            } else {
                                Surface(
                                    modifier = Modifier.heightIn(min = 36.dp).wrapContentWidth().clip(RoundedCornerShape(8.dp)).clickable { restEditTarget = exIdx },
                                    color = LocalFitPalette.current.surfaceAlt, shape = RoundedCornerShape(8.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)) {
                                        Text("不设组间休息 · 改", fontSize = 11.5.sp, color = LocalFitPalette.current.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (lastRec != null) {
                                Text(
                                   "上次明细", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = LocalFitPalette.current.accentSoftText,
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { showLastDetail = !showLastDetail }.padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    if (showLastDetail && lastRec != null) {
                        val lastDate = remember(state.history, ex.libId, ex.name) {
                            state.history.filter { s -> s.records.any { r -> (ex.libId.isNotBlank() && r.libId == ex.libId) || r.name == ex.name } }
                                .maxByOrNull { it.endEpochMs }?.date.orEmpty()
                        }
                        Spacer(Modifier.height(6.dp))
                        LastSessionPeekCard(lastRec = lastRec, lastDate = lastDate)
                    }

                    Spacer(Modifier.height(6.dp))
                    // Header row
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("组", modifier = Modifier.width(38.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text(col1Label(ex), modifier = Modifier.weight(1f), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text(col2Label(ex), modifier = Modifier.weight(1f), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        if (rirExerciseSupported(ex)) {
                            Text("RIR", modifier = Modifier.width(44.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            Spacer(Modifier.width(52.dp))
                        } else {
                            Spacer(Modifier.width(56.dp))
                        }
                    }

                    ex.sets.forEachIndexed { sIdx, st ->
                        val rowBg by androidx.compose.animation.animateColorAsState(targetValue = if (st.done) LocalFitPalette.current.accentSoft else LocalFitPalette.current.surfaceAlt, animationSpec = tween(180), label = "rowDoneBg")
                        val checkPop by androidx.compose.animation.core.animateFloatAsState(targetValue = if (st.done) 1.26f else 1f, animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow), label = "checkPop")
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Set number / W toggle
                            Surface(
                                modifier = Modifier.width(34.dp).height(40.dp).clip(RoundedCornerShape(10.dp)).clickable {
                                    repo.updateSet(exIdx, sIdx, warmup = !st.warmup)
                                },
                                color = if (st.warmup) Color(0xFFFEF3C7) else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Text("${sIdx + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (st.warmup) (if (LocalFitPalette.current.isDark) Color(0xFFFCD34D) else Color(0xFFB45309)) else MaterialTheme.colorScheme.onSurface)
                                    if (st.warmup) Text("W", fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color(0xFFD97706))
                                }
                            }
                            Spacer(Modifier.width(4.dp))

                            // Weight box
                            Surface(
                                modifier = Modifier.weight(1f).height(48.dp).padding(horizontal = 3.dp).clip(RoundedCornerShape(10.dp)).clickable { keypadTarget = Triple(exIdx, sIdx, true) },
                                color = rowBg,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    val mtBox = Engine.metricTypeOf(ex)
                                    Text(
                                        when (mtBox) {
                                           "cardio_dist_time" -> Engine.formatNum(st.minutes, 1)
                                           "duration_sec" -> if (ex.isBodyweight) "自重" else Engine.formatKg(st.kg)
                                            else -> if (st.kg % 1.0 == 0.0) st.kg.toInt().toString() else Engine.formatKg(st.kg)
                                        },
                                        fontSize = if (mtBox == "duration_sec" && ex.isBodyweight) 12.sp else 15.sp, fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            // Reps box
                            Surface(
                                modifier = Modifier.weight(1f).height(48.dp).padding(horizontal = 3.dp).clip(RoundedCornerShape(10.dp)).clickable { keypadTarget = Triple(exIdx, sIdx, false) },
                                color = rowBg,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(if (Engine.metricTypeOf(ex) == "cardio_dist_time") Engine.formatNum(st.distanceKm, 1) else "${st.reps}", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            if (rirExerciseSupported(ex)) {
                                RirCell(rir = st.rir, enabled = !st.warmup, rowBg = rowBg, onClick = { rirPickerTarget = Pair(exIdx, sIdx) })
                            }
                            Spacer(Modifier.width(if (rirExerciseSupported(ex)) 4.dp else 6.dp))

                            // Big green check button (44dp+ touch target)
                            Button(
                                onClick = {
                                    com.personal.fitlog.ui.common.FeedbackFx.tick(context, state.settings.hapticFeedback)
                                    val (done, rest) = repo.toggleSet(exIdx, sIdx)
                                    if (done) {
                                        val freshEx = repo.state.value.draft?.exercises?.getOrNull(exIdx) ?: ex
                                        onStartTimer(rest, "${ex.name} · ${Engine.restNextSetHint(freshEx)}")
                                    }
                                },
                                modifier = Modifier.size(48.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(0.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (st.done) LocalFitPalette.current.buttonBg else LocalFitPalette.current.surfaceAlt,
                                    contentColor = if (st.done) LocalFitPalette.current.buttonText else LocalFitPalette.current.onSurfaceVariant
                                )
                            ) {
                                Icon(Icons.Default.Check, contentDescription = "完成本组", modifier = Modifier.size(22.dp).graphicsLayer { scaleX = checkPop; scaleY = checkPop })
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                val lastSt = ex.sets.lastOrNull()
                                if (lastSt?.done == true) confirmPrompt = Triple("删掉最后一组（已勾）？", "最后一组已勾选完成，确定删除这组吗？", { repo.removeLastSet(exIdx) }) else repo.removeLastSet(exIdx)
                            }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) { Text("− 组", fontSize = 12.sp, color = LocalFitPalette.current.onSurfaceVariant) }
                            TextButton(onClick = { repo.addSet(exIdx) }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) { Text("+ 组", fontSize = 12.sp, color = LocalFitPalette.current.onSurfaceVariant) }
                            TextButton(
                                onClick = {
                                    val remainCnt = ex.sets.count { !it.done }
                                    if (remainCnt > 1) confirmPrompt = Triple("勾完「${ex.name}」剩余 $remainCnt 组？", "一次性把剩余未勾组全部标为已完成（不会启动组间计时，完成整组动作后再开始下一动作）。", { repo.completeRemainingSets(exIdx); toast("已勾完「${ex.name}」") })
                                    else { repo.completeRemainingSets(exIdx); if (remainCnt == 1) onStartTimer(ex.restSec, ex.name); toast("「${ex.name}」已勾完") }
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                            ) { Text("全勾", fontSize = 12.sp, color = LocalFitPalette.current.onSurfaceVariant) }
                        }
                        TextButton(
                            onClick = { swapTargetExIdx = exIdx },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                        ) {
                            Text("器械被占换动作", fontSize = 12.sp, color = LocalFitPalette.current.accentSoftText, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }

        // Add exercise & edit plan buttons (hidden when there is no draft at all)
        if (draft != null) {
        item(key = "add_exercise_actions") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TonalButton(
                    onClick = { showAddExercise = true }, modifier = Modifier.weight(1f),
                    containerColor = LocalFitPalette.current.accentSoft, contentColor = LocalFitPalette.current.accentSoftText
                ) {
                    Text("＋ 添加动作", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                if (currentPlan != null) {
                    TonalButton(onClick = { onEditPlanTemplate(currentPlan.id) }, modifier = Modifier.weight(1f)) {
                        Text("编辑训练日", fontSize = 13.sp)
                    }
                }
            }
        }

        // Warm-up & Cooldown stretch quick builders (compact; explanation lives in the toast / action library)
        item(key = "warmup_cooldown_builders") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TonalButton(
                    onClick = { val n = repo.addWarmupDynamicToDraft(); toast(if (n > 0) "已在最前面加入 $n 个动态热身（每个30秒，标W不占力量容量）" else "动态热身已经加好啦") },
                    modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                ) { Text(" 练前热身", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                TonalButton(
                    onClick = { val n = repo.addStretchCooldownToDraft(); toast(if (n > 0) "已按本次练的部位在末尾加入 $n 个静态拉伸（每侧30秒）" else "练后拉伸已加全啦") },
                    modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                ) { Text(" 练后拉伸", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            }
        }
        }
    }

    // V2.7.0: sticky finish bar — primary action never scrolls away, no giant empty bottom padding
    if (draft != null && draft.exercises.isNotEmpty()) {
        val barTot = draft.exercises.sumOf { e -> e.sets.count { !it.warmup } }
        val barDone = draft.exercises.sumOf { e -> e.sets.count { it.done && !it.warmup } }
        val barVol = draft.exercises.sumOf { e -> e.sets.filter { it.done && !it.warmup }.sumOf { it.kg * it.reps } }.toInt()
        Surface(color = palette.surface, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
            Column {
                HorizontalDivider(color = palette.outline.copy(alpha = 0.6f), thickness = 0.6.dp)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (barDone > 0) "已完成 $barDone / $barTot 组" else "共 $barTot 组 · 勾选第 1 组开始计时",
                            fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text("容量 $barVol kg" + if (barDone > 0) " · 可归档" else " · 至少完成 1 个正式组", fontSize = 11.5.sp, color = palette.onSurfaceVariant, maxLines = 1)
                    }
                    PrimaryButton(
                        onClick = { showQuickFinish = true },
                        enabled = barDone > 0,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(44.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp)
                    ) { Text("完成训练", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                }
            }
        }
    }
    }

    // V2.7.0: plan picker sheet (phase switch / routine switch / template library / import-export)
    if (showPlanPicker) {
        Dialog(
            onDismissRequest = { showPlanPicker = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            SafeDialogFrame(
                fixedHeightFraction = 0.76f,
                maxHeightFraction = 0.82f,
                widthFraction = 0.94f,
                shape = RoundedCornerShape(22.dp),
                color = palette.surface
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("切换训练计划", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                            Text("历史记录不受影响；若有未归档勾组会先二次确认", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                        }
                        IconButton(onClick = { showPlanPicker = false }) { Text("✕", fontSize = 17.sp, color = palette.onSurfaceVariant) }
                    }
                    HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (hasPhases) {
                            Text("训练阶段", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurfaceVariant)
                            HorizontalChipRow {
                                if (state.plans.any { it.phase == "P1" }) ChoiceChipSimple("阶段一 P1", phase == "P1", { switchPhase("P1") })
                                ChoiceChipSimple("阶段二 P2", phase == "P2", { switchPhase("P2") })
                                if (state.plans.any { it.phase == "CUSTOM" }) ChoiceChipSimple("自定义/导入", phase == "CUSTOM", { switchPhase("CUSTOM") })
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("当前阶段训练日", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurfaceVariant)
                            Text("${phasePlans.size} 套", fontSize = 11.sp, color = palette.onSurfaceVariant)
                        }
                        phasePlans.forEach { p ->
                            val isCur = draft?.planId == p.id || (draft == null && state.selectedPlanId == p.id)
                            val pSets = p.exercises.sumOf { it.sets }
                            Surface(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                                    if (isCur) {
                                        showPlanPicker = false
                                    } else {
                                        val hasChecked = draft?.exercises?.any { e -> e.sets.any { it.done } } == true
                                        if (hasChecked) {
                                            pendingSwitchPlanId = p.id
                                            showPlanPicker = false
                                        } else {
                                            repo.selectPlan(p.id, discardDraft = true)
                                            showPlanPicker = false
                                        }
                                    }
                                },
                                color = if (isCur) palette.accentSoft else palette.surfaceAlt,
                                shape = RoundedCornerShape(14.dp),
                                border = if (isCur) BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)) else null
                            ) {
                                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(p.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                            if (nextSuggest?.id == p.id && !isCur) {
                                                Spacer(Modifier.width(6.dp))
                                                TagPill("推荐下一课", bg = palette.accentSoft, fg = palette.accentSoftText)
                                            }
                                        }
                                        Text(
                                           "${p.exercises.size} 个动作 · $pSets 组" + if (p.note.isNotBlank()) " · ${p.note.take(24)}" else "",
                                            fontSize = 11.5.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    if (isCur) TagPill("当前", bg = palette.accent, fg = palette.accentText) else Text("选择 ›", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText)
                                }
                            }
                        }
                        if (phasePlans.isEmpty()) {
                            Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                Text("这个阶段还没有训练日模板，试试从模板库挑一套或导入已有计划。", fontSize = 12.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(14.dp), lineHeight = 18.sp)
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TonalButton(onClick = { showPlanPicker = false; onOpenTemplateLibrary() }, modifier = Modifier.weight(1f).height(44.dp)) { Text("模板库切换", fontSize = 12.5.sp) }
                            TonalButton(onClick = { showPlanPicker = false; showImportExport = true }, modifier = Modifier.weight(1f).height(44.dp)) { Text("导入 / 导出", fontSize = 12.5.sp) }
                        }
                        if (currentPlan != null) {
                            TextButton(
                                onClick = { showPlanPicker = false; onEditPlanTemplate(currentPlan.id) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("编辑当前训练日模板（名称 / 动作 / 组次）", fontSize = 12.sp, color = palette.accentSoftText) }
                        }
                    }
                }
            }
        }
    }

    // V2.10.1: rest seconds editor (presets + custom 10~600s + optional template sync + start timer)
    restEditTarget?.let { exIdx ->
        val ex = draft?.exercises?.getOrNull(exIdx)
        if (ex != null) {
            var restInput by remember(exIdx, ex.restSec) { mutableStateOf(ex.restSec.toString()) }
            var syncTemplate by remember(exIdx) { mutableStateOf(currentPlan != null) }
            AlertDialog(
                onDismissRequest = { restEditTarget = null },
                title = { Text("休息时间 · ${ex.name.take(14)}", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (ex.restSec <= 0) "当前不设组间休息；可选常用值或输入 0~600 秒（0 = 不启动休息计时）。" else "当前 ${ex.restSec} 秒；可选常用值或输入 0~600 秒（0 = 不启动休息计时）。", fontSize = 11.5.sp, color = LocalFitPalette.current.onSurfaceVariant, lineHeight = 16.sp)
                        HorizontalChipRow {
                            listOf(0, 10, 30, 45, 60, 90, 120, 180).forEach { sec ->
                                ChoiceChipSimple(if (sec == 0) "不休息" else "${sec}s", restInput == sec.toString(), { restInput = sec.toString() })
                            }
                        }
                        SoftTextField(
                            value = restInput, onValueChange = { v -> restInput = v.filter { it.isDigit() }.take(3) },
                            label = { Text("休息秒数（0~600，0=不休息）") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth()
                        )
                        if (currentPlan != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { syncTemplate = !syncTemplate }) {
                                Checkbox(checked = syncTemplate, onCheckedChange = { syncTemplate = it })
                                Text("同时保存为该训练日模板的默认休息时间", fontSize = 11.5.sp, color = LocalFitPalette.current.onSurface)
                            }
                        }
                    }
                },
                confirmButton = {
                    PrimaryButton(onClick = {
                        val v = restInput.toIntOrNull()
                        if (v == null || v !in 0..600) {
                            toast("请输入 0~600 之间的休息秒数（0=不休息）")
                        } else {
                            repo.updateDraftRestSec(exIdx, v, applyToTemplate = syncTemplate && currentPlan != null)
                            toast((if (v == 0) "已设为不设组间休息" else "已设置休息 ${v}s") + if (syncTemplate && currentPlan != null) "（已同步模板）" else "")
                            restEditTarget = null
                        }
                    }, shape = RoundedCornerShape(10.dp)) { Text("保存", fontSize = 12.5.sp) }
                },
                dismissButton = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onStartTimer(ex.restSec, "${ex.name} · ${Engine.restNextSetHint(ex)}"); restEditTarget = null }) { Text("开始计时", fontSize = 12.sp, color = LocalFitPalette.current.accentSoftText) }
                        TextButton(onClick = { restEditTarget = null }) { Text("取消", fontSize = 12.sp) }
                    }
                }
            )
        }
    }

    if (showQuickFinish) {
        SafeFormDialog(
            title = "完成并归档本次训练？",
            onDismiss = { showQuickFinish = false },
            confirmText = "确认归档",
            dismissText = "继续练",
            onConfirm = { requestArchive { completeInlineWorkout() } },
            fillFraction = 0.62f
        ) {
            Text("将把已勾选的正式组归档保存（训练日模板会自动计算下一次轮换）。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            SoftTextField(value = cardioNote, onValueChange = { repo.updateDraftNotes(it, workoutNotes) }, label = { Text("练后有氧记录（选填）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            SoftTextField(value = workoutNotes, onValueChange = { repo.updateDraftNotes(cardioNote, it) }, label = { Text("训练备注（选填）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }

    pendingArchive?.let { (missing, finishAction) ->
        AlertDialog(
            onDismissRequest = { pendingArchive = null },
            title = { Text("把 $missing 个临时动作保存到训练日模板？", fontSize = 16.sp) },
            text = {
                Text(
                   "本次训练新增了 $missing 个当前训练日模板里没有的动作。" +
                       "保存后下次练同一天会自动带上；已存在动作的组次和重量不会被覆盖。",
                    fontSize = 13.sp, lineHeight = 19.sp
                )
            },
            confirmButton = {
                PrimaryButton(
                    onClick = {
                        val added = repo.syncDraftExercisesToPlan()
                        pendingArchive = null
                        if (added > 0) toast("已同步 $added 个动作到训练日模板")
                        finishAction()
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("保存并归档（推荐）") }
            },
            dismissButton = {
                TextButton(onClick = { pendingArchive = null; finishAction() }) { Text("仅归档") }
            }
        )
    }

    confirmPrompt?.let { cp ->
        AlertDialog(
            onDismissRequest = { confirmPrompt = null },
            title = { Text(cp.first, fontSize = 16.sp) },
            text = { Text(cp.second, fontSize = 13.sp, lineHeight = 19.sp) },
            confirmButton = { PrimaryButton(onClick = { confirmPrompt = null; cp.third.invoke() }, shape = RoundedCornerShape(12.dp)) { Text("确认") } },
            dismissButton = { TextButton(onClick = { confirmPrompt = null }) { Text("取消") } }
        )
    }

    // Switch plan confirmation
    pendingSwitchPlanId?.let { pid ->
        AlertDialog(
            onDismissRequest = { pendingSwitchPlanId = null },
            title = { Text("切换训练模板？") },
            text = { Text("当前未归档的勾组记录将清空（已归档历史不会受影响）。若要保留本次记录，请点取消后先「完成并归档」。") },
            confirmButton = {
                Button(onClick = {
                    repo.selectPlan(pid, discardDraft = true)
                    pendingSwitchPlanId = null
                }) { Text("继续切换") }
            },
            dismissButton = { TextButton(onClick = { pendingSwitchPlanId = null }) { Text("取消") } }
        )
    }

    // Keypad / Cardio duration+distance dialog
    keypadTarget?.let { (exIdx, sIdx, isWeight) ->
        val ex = draft?.exercises?.getOrNull(exIdx)
        val st = ex?.sets?.getOrNull(sIdx)
        if (ex != null && st != null) {
            if (Engine.metricTypeOf(ex) == "cardio_dist_time") {
                val prof = com.personal.fitlog.core.CardioMetricCatalog.profileFor(ex.name, "", ex.pattern)
                val planHint = if (prof != null) {
                    val fake = com.personal.fitlog.model.PlanExercise(
                        id = "", name = ex.name, libId = ex.libId, pattern = ex.pattern, metricType = ex.metricType,
                        targetMinutes = ex.targetMinutes, targetDistanceKm = ex.targetDistanceKm,
                        targetSpeedKmh = ex.targetSpeedKmh, targetInclinePct = ex.targetInclinePct,
                        targetResistanceLevel = ex.targetResistanceLevel, targetCadence = ex.targetCadence
                    )
                   "计划：${com.personal.fitlog.core.CardioMetricCatalog.summaryLine(fake, prof)}"
                } else ""
                CardioSetDialog(
                    exName = ex.name, setNo = sIdx + 1, st = st, profile = prof, planHint = planHint,
                    onDismiss = { keypadTarget = null },
                    onConfirm = { mins, km, applyRest ->
                        repo.updateSet(exIdx, sIdx, minutes = mins, distanceKm = km, applyToRest = applyRest)
                        keypadTarget = null
                    }
                )
            } else {
                NumberKeypadDialog(
                    title = "${ex.name} · 第 ${sIdx + 1} 组${if (isWeight) (if (Engine.metricTypeOf(ex) == "assist_reps") "辅助重量" else "重量/负重") else (if (Engine.metricTypeOf(ex) == "duration_sec") "保持秒数" else "次数")}",
                    initialValue = if (isWeight) st.kg else st.reps.toDouble(),
                    unit = if (isWeight) "kg" else (if (ex.isDuration) "秒" else "次"),
                    allowDecimal = isWeight,
                    showApplyToRest = true,
                    showPlateHint = isWeight && run {
                        val l = app.repo.allLibrary().firstOrNull { it.id == ex.libId }
                        val eq = l?.equipment ?: ""
                        eq.contains("杠铃") || eq.contains("史密斯")
                    },
                    onDismiss = { keypadTarget = null },
                    onConfirm = { v, applyRest ->
                        if (isWeight) repo.updateSet(exIdx, sIdx, kg = v, applyToRest = applyRest)
                        else repo.updateSet(exIdx, sIdx, reps = v.toInt().coerceAtLeast(1), applyToRest = applyRest)
                    }
                )
            }
        }
    }

    // RIR quick picker (tap once, no keyboard needed)
    rirPickerTarget?.let { (exIdx, sIdx) ->
        val ex = draft?.exercises?.getOrNull(exIdx)
        val st = ex?.sets?.getOrNull(sIdx)
        if (ex != null && st != null) {
            RirPickerDialog(
                exName = ex.name, setNo = sIdx + 1, currentRir = st.rir,
                onDismiss = { rirPickerTarget = null },
                onSelect = { r -> repo.setSetRir(exIdx, sIdx, r); rirPickerTarget = null }
            )
        } else rirPickerTarget = null
    }

    // Add exercise dialog
    if (showAddExercise) {
        AddExerciseDialog(
            libCount = app.repo.allLibrary().size,
            syncToTemplate = syncLibraryAddsToPlan,
            onSyncToTemplateChange = onSyncLibraryAddsChange,
            onDismiss = { showAddExercise = false },
            onFromLibrary = {
                showAddExercise = false
                onOpenLibrary()
            },
            onConfirmCustom = { name, sets, reps, kg, rest, isDur, alsoSaveToTemplate ->
                repo.addCustomExerciseToPlan(name, sets, reps, reps, kg, 2.5, rest, isDur, alsoSaveToTemplate)
                showAddExercise = false
                toast("已添加「$name」" + if (alsoSaveToTemplate) "并同步到模板" else "（仅本次）")
            }
        )
    }

    // Import / Export dialog
    if (showImportExport) {
        ImportExportDialog(
            state = state,
            repo = repo,
            onDismiss = { showImportExport = false },
            toast = toast
        )
    }

    // Exercise detail sheet
    detailLib?.let { lib ->
        ExerciseDetailDialog(
            lib = lib,
            customMediaUri = state.customMedia[lib.id],
            onSetCustomMedia = { uri -> repo.setCustomMedia(lib.id, uri) },
            onDismiss = { detailLib = null },
            onAddToPlan = null,
            savedLinks = state.customTutorials[lib.id] ?: emptyList(),
            onAddLink = { t, u -> repo.addTutorialLink(lib.id, t, u) },
            onRemoveLink = { idx -> repo.removeTutorialLink(lib.id, idx) },
            history = state.history
        )
    }

    // Swap exercise on peak hour: keep position & set count, reset weight & done marks with confirmation
    var pendingSwapLib by remember { mutableStateOf<LibraryExercise?>(null) }
    swapTargetExIdx?.let { targetIdx ->
        val currentEx = draft?.exercises?.getOrNull(targetIdx)
        Dialog(
            onDismissRequest = { swapTargetExIdx = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(10.dp).fillMaxHeight(0.88f).systemBarsPadding().imePadding(),
                shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface
            ) {
                Column {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("器械被占换动作（${currentEx?.name ?: ""}）", fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp, modifier = Modifier.weight(1f), maxLines = 1)
                        TextButton(onClick = { swapTargetExIdx = null }) { Text("取消") }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        ExerciseLibraryView(
                            state = state, app = app, toast = toast,
                            onAddExercise = {},
                            restrictPattern = currentEx?.pattern,
                            pickModeLabel = "防伤规则：换动作保留组数与位置，但重量重置为新动作参考起步值、勾选清空（不照搬旧重量防受伤）",
                            onPickDirect = { lib -> pendingSwapLib = lib }
                        )
                    }
                }
            }
        }
    }
    pendingSwapLib?.let { lib ->
        val oldName = draft?.exercises?.getOrNull(swapTargetExIdx ?: -1)?.name ?: "原动作"
        AlertDialog(
            onDismissRequest = { pendingSwapLib = null },
            title = { Text("确认替换动作？") },
            text = {
                Text("把「$oldName」替换为「${lib.name}」？\n\n• 保留位置与组数，已勾选状态清空\n• 参考起步重量：${if (lib.defaultWeightKg % 1.0 == 0.0) lib.defaultWeightKg.toInt() else lib.defaultWeightKg}${if (lib.isDuration) "秒计时/徒手" else "kg"}\n• 只改本次训练，不改训练日模板\n\n提示：插片器械、哑铃、钢索的重量口径不同，请先轻重量试做 1 组。")
            },
            confirmButton = {
                Button(onClick = {
                    val idx = swapTargetExIdx
                    if (idx != null) {
                        val changed = repo.swapDraftExercise(idx, lib)
                        toast("已替换为「${lib.name}」，重量已重置为起步参考值，请先核对" + if (changed) "（注意：发力部位与原动作不同）" else "")
                    }
                    pendingSwapLib = null
                    swapTargetExIdx = null
                }) { Text("确认替换") }
            },
            dismissButton = { TextButton(onClick = { pendingSwapLib = null }) { Text("再看看") } }
        )
    }

    // Finished workout summary dialog
    finishedSession?.let { sess ->
        AlertDialog(
            onDismissRequest = { if (!hcSyncing) finishedSession = null },
            title = { Text(" 训练完成！", fontWeight = FontWeight.Black, fontSize = 20.sp) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(sess.planName, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    val durTxt = if (sess.durationSec < 60) "${sess.durationSec} 秒" else "${sess.durationSec / 60} 分钟"
                    Text("用时 $durTxt · 完成 ${sess.totalSets} 个正式组 · 总容量 ${sess.volumeKg.toInt()} kg", fontSize = 12.5.sp, color = LocalFitPalette.current.accentSoftText, modifier = Modifier.padding(vertical = 6.dp))
                    sess.records.forEach { r ->
                        val setStr = r.sets.joinToString(" / ") { Engine.formatRecordSet(Engine.metricTypeOf(r), r.isDuration, it) }
                        Text("• ${r.name}：$setStr", fontSize = 11.5.sp, lineHeight = 18.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    if (lastNewPRs.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(color = if (LocalFitPalette.current.isDark) Color(0xFF422006) else Color(0xFFFEF3C7), shape = RoundedCornerShape(10.dp)) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(" 恭喜！打破个人新纪录 (PR)", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = if (LocalFitPalette.current.isDark) Color(0xFFFCD34D) else Color(0xFFB45309))
                                lastNewPRs.forEach { Text("• $it", fontSize = 11.5.sp, color = if (LocalFitPalette.current.isDark) Color(0xFFFDE68A) else Color(0xFF92400E)) }
                            }
                        }
                    }
                    val next = state.plans.firstOrNull { it.id == state.selectedPlanId }
                    if (next != null) Text("下次轮换已就绪：${next.name}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText, modifier = Modifier.padding(top = 6.dp))
                    if (sess.hcRecordId.isNotEmpty()) {
                        Text("✓ 已同步到 Health Connect", fontSize = 11.5.sp, color = LocalFitPalette.current.accentSoftText, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            },
            confirmButton = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val ci = app.repo.createWorkoutCheckIn(sess)
                            finishedSession = null
                            toast("已同步到打卡汇报时间线")
                            onRequestPoster(ci)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = LocalFitPalette.current.buttonBg, contentColor = LocalFitPalette.current.buttonText)
                    ) { Text(" 生成训练打卡海报发教练", fontSize = 12.5.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = !hcSyncing && sess.hcRecordId.isEmpty(),
                        onClick = {
                            hcSyncing = true
                            scopeAct.launch(kotlinx.coroutines.Dispatchers.Main) {
                                app.healthHelper.writeWorkout(sess)
                                    .onSuccess { id ->
                                        repo.markHcSynced(sess.id, id)
                                        toast("已写入健康服务（Health Connect）")
                                        finishedSession = null
                                    }
                                    .onFailure { e ->
                                        toast("同步失败：${e.message}（可在「我的」先授权 Health Connect）")
                                    }
                                hcSyncing = false
                            }
                        }
                    ) { Text(if (hcSyncing) "同步中..." else if (sess.hcRecordId.isNotEmpty()) "已同步 ✓" else "同步到健康服务", color = LocalFitPalette.current.accentSoftText, fontSize = 12.sp) }
                    Button(onClick = { finishedSession = null }, enabled = !hcSyncing) { Text("完成") }
                    }
                }
            }
        )
    }
}

@Composable
fun AddExerciseDialog(
    libCount: Int = 204,
    syncToTemplate: Boolean = false,
    onSyncToTemplateChange: (Boolean) -> Unit = {},
    onDismiss: () -> Unit,
    onFromLibrary: () -> Unit,
    onConfirmCustom: (name: String, sets: Int, reps: Int, kg: Double, rest: Int, isDur: Boolean, alsoSaveToTemplate: Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var sets by remember { mutableStateOf("3") }
    var reps by remember { mutableStateOf("12") }
    var kg by remember { mutableStateOf("0") }
    var rest by remember { mutableStateOf("60") }
    var isDur by remember { mutableStateOf(false) }

    SafeFormDialog(
        title = "添加动作到本次训练",
        onDismiss = onDismiss,
        confirmText = "添加",
        dismissText = "取消",
        confirmEnabled = name.isNotBlank(),
        onConfirm = { onConfirmCustom(name.trim(), sets.toIntOrNull() ?: 3, reps.toIntOrNull() ?: 12, kg.toDoubleOrNull() ?: 0.0, rest.toIntOrNull() ?: 60, isDur, syncToTemplate) },
        fillFraction = 0.8f
    ) {
        PrimaryButton(onClick = onFromLibrary, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) { Text("从 $libCount 个离线动作库挑选（带要领与教学）", fontSize = 12.5.sp, maxLines = 1) }
        Spacer(Modifier.height(10.dp))
        Text("或手动输入自定义动作：", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        SoftTextField(value = name, onValueChange = { name = it }, label = { Text("动作名（如 哑铃弯举）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SoftTextField(value = sets, onValueChange = { sets = it.filter { c -> c.isDigit() } }, label = { Text("组数") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            SoftTextField(value = reps, onValueChange = { reps = it.filter { c -> c.isDigit() } }, label = { Text(if (isDur) "秒数" else "次数") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            SoftTextField(value = kg, onValueChange = { kg = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("kg") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftTextField(value = rest, onValueChange = { rest = it.filter { c -> c.isDigit() } }, label = { Text("组间休秒") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1.2f).clickable { isDur = !isDur }) {
                Checkbox(checked = isDur, onCheckedChange = { isDur = it })
                Text("按时间计", fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onSyncToTemplateChange(!syncToTemplate) }) {
            Checkbox(checked = syncToTemplate, onCheckedChange = onSyncToTemplateChange)
            Text("同时同步到训练日模板（去重，不覆盖已有组次）", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun EditPlanTemplateDialog(plan: WorkoutPlan, onDismiss: () -> Unit, onSave: (WorkoutPlan) -> Unit) {
    var name by remember { mutableStateOf(plan.name) }
    var note by remember { mutableStateOf(plan.note) }
    var exs by remember { mutableStateOf(plan.exercises) }

    SafeFormDialog(
        title = "编辑训练日模板",
        onDismiss = onDismiss,
        confirmText = "保存模板",
        dismissText = "取消",
        confirmEnabled = name.isNotBlank(),
        onConfirm = { onSave(plan.copy(name = name.trim(), note = note, exercises = exs)) }
    ) {
                SoftTextField(value = name, onValueChange = { name = it }, label = { Text("课表名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                SoftTextField(value = note, onValueChange = { note = it }, label = { Text("热身 / 有氧 / 备注说明") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                exs.forEachIndexed { i, e ->
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(e.name, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                IconButton(onClick = { exs = exs.filterIndexed { idx, _ -> idx != i } }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Default.Delete, contentDescription = "删", tint = FitRed, modifier = Modifier.size(16.dp))
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                var sStr by remember(e.id) { mutableStateOf(e.sets.toString()) }
                                var wStr by remember(e.id) { mutableStateOf(Engine.formatKg(e.weightKg)) }
                                var rStr by remember(e.id) { mutableStateOf(e.minReps.toString()) }
                                LaunchedEffect(sStr, wStr, rStr) {
                                    val ns = sStr.toIntOrNull() ?: e.sets
                                    val nw = wStr.toDoubleOrNull() ?: e.weightKg
                                    val nr = rStr.toIntOrNull() ?: e.minReps
                                    exs = exs.mapIndexed { idx, item -> if (idx == i) item.copy(sets = ns.coerceAtLeast(1), weightKg = nw.coerceAtLeast(0.0), minReps = nr.coerceAtLeast(1), maxReps = if (item.maxReps < nr) nr else item.maxReps) else item }
                                }
                                SoftTextField(value = sStr, onValueChange = { sStr = it.filter { c -> c.isDigit() } }, label = { Text("组") }, singleLine = true, modifier = Modifier.weight(1f))
                                SoftTextField(value = rStr, onValueChange = { rStr = it.filter { c -> c.isDigit() } }, label = { Text(if (e.isDuration) "秒" else "次数") }, singleLine = true, modifier = Modifier.weight(1f))
                                SoftTextField(value = wStr, onValueChange = { wStr = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("kg") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
    }
}



@Composable
private fun TrainHowStep(no: String, title: String, desc: String) {
    val palette = LocalFitPalette.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Surface(modifier = Modifier.size(24.dp), color = palette.accentSoft, shape = RoundedCornerShape(8.dp)) {
            Box(contentAlignment = Alignment.Center) { Text(no, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText) }
        }
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
            Text(desc, fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun ActiveWorkoutSessionView(
    state: AppState,
    app: FitApplication,
    onStartTimer: (Int, String) -> Unit,
    toast: (String) -> Unit,
    onRequestPoster: (CheckInItem) -> Unit,
    onExitSessionMode: () -> Unit,
    onBackHome: () -> Unit
) {
    val repo = app.repo
    val palette = LocalFitPalette.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val actionSnack = LocalSnackAction.current
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    val draft = state.draft
    val currentPlan = if (draft != null) state.plans.firstOrNull { it.id == draft.planId } else state.plans.firstOrNull { it.id == state.selectedPlanId }
    val cardioNote = draft?.cardioNote ?: ""
    val workoutNotes = draft?.notes ?: ""
    var showNoteDialog by remember { mutableStateOf(false) }
    var showFinishConfirm by remember { mutableStateOf(false) }
    var pendingArchiveMissing by remember { mutableStateOf(0) }
    var finishedSession by remember { mutableStateOf<WorkoutSession?>(null) }
    var focusConfirm by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    var lastNewPRs by remember { mutableStateOf<List<String>>(emptyList()) }
    var hcSyncing by remember { mutableStateOf(false) }

    var keypadTarget by remember { mutableStateOf<Triple<Int, Int, Boolean>?>(null) }
    var rirPickerTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var detailLib by remember { mutableStateOf<LibraryExercise?>(null) }
    var swapTargetExIdx by remember { mutableStateOf<Int?>(null) }
    var pendingSwapLib by remember { mutableStateOf<LibraryExercise?>(null) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(draft?.startedAtMs) {
        if (draft?.startedAtMs != null) {
            while (true) {
                nowMs = System.currentTimeMillis()
                kotlinx.coroutines.delay(1000)
            }
        }
    }

    val exs = draft?.exercises ?: emptyList()
    val totSets = exs.sumOf { e -> e.sets.count { !it.warmup } }
    val doneSets = exs.sumOf { e -> e.sets.count { it.done && !it.warmup } }
    val vol = exs.sumOf { e -> e.sets.filter { it.done && !it.warmup }.sumOf { it.kg * it.reps } }.toInt()

    val timerText = draft?.startedAtMs?.let { st ->
        val sec = ((nowMs - st) / 1000L).coerceAtLeast(0L)
        String.format(java.util.Locale.US, "训练计时 %02d:%02d", sec / 60, sec % 60)
    } ?: "勾选第 1 组开始计时"

    fun doFinish() {
        val prs = LogicV2.findPRsInDraft(state.history, state.draft ?: return)
        lastNewPRs = prs
        val s = repo.finishWorkout(cardioNote, workoutNotes)
        showFinishConfirm = false
        if (s != null) {
            com.personal.fitlog.ui.common.FeedbackFx.success(context, state.settings.hapticFeedback, state.settings.soundFeedback)
            finishedSession = s
            if (state.settings.autoWriteHealthConnect && app.healthHelper.isAvailable()) {
                scope.launch {
                    val granted = app.healthHelper.grantedPermissions()
                    if (granted.containsAll(app.healthHelper.writePermissions)) {
                        app.healthHelper.writeWorkout(s).onSuccess { id ->
                            repo.markHcSynced(s.id, id)
                            finishedSession = s.copy(hcRecordId = id.ifBlank { "synced" })
                        }
                    }
                }
            }
        } else toast("请至少勾选 1 组完成再归档")
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        // Fixed focused session top bar (no browsing sub-tabs!)
        Surface(color = palette.surface, tonalElevation = 0.dp) {
            Column {
                Row(modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onExitSessionMode) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回训练中心", tint = palette.onSurface)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(draft?.planName ?: currentPlan?.name ?: "本次训练", fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        // V2.29: one compact line = done/total sets + volume + timer (replaces the separate summary card below)
                        Text("$doneSets/$totSets 组 · 容量 $vol kg · $timerText", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("$doneSets/$totSets", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        Text("已完成组", fontSize = 11.sp, color = palette.onSurfaceVariant)
                    }
                }
                RoundedProgressBar(pct = if (totSets > 0) doneSets.toFloat() / totSets else 0f, color = palette.accent, height = 3.dp)
                if (!currentPlan?.note.isNullOrBlank()) {
                    Text(
                        "计划备注：${currentPlan!!.note}",
                        fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 5.dp, bottom = 5.dp)
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(exs, key = { _, e -> e.planExId }) { exIdx, ex ->
                SectionCard(contentPadding = PaddingValues(15.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${exIdx + 1}. ${ex.name}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.weight(1f, fill = false), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                IconButton(onClick = { detailLib = app.repo.allLibrary().firstOrNull { it.id == ex.libId } }) {
                                    Icon(Icons.Outlined.Info, contentDescription = "动作要领", tint = palette.onSurfaceVariant, modifier = Modifier.size(17.dp))
                                }
                            }
                            if (ex.notes.isNotBlank()) Text(ex.notes, fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp)
                        }
                        IconButton(onClick = {
                            val keep = draft?.exercises ?: emptyList()
                            repo.removeDraftExercise(exIdx)
                            actionSnack?.invoke(SnackActionRequest(message = "已从本次移除「${ex.name}」", actionLabel = "撤销", longDuration = true, onAction = { repo.restoreDraftExercises(keep) }))
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "移除", tint = palette.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    val pe = currentPlan?.exercises?.firstOrNull { it.id == ex.planExId }
                        ?: PlanExercise(ex.planExId, ex.name, ex.libId, ex.targetSets, ex.minReps, ex.maxReps, ex.sets.firstOrNull()?.kg ?: 0.0, ex.stepKg, ex.restSec, ex.isDuration, ex.isBodyweight, ex.pattern, ex.notes)
                    Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(Engine.compactProgressionHint(pe, state.history), fontSize = 11.5.sp, color = palette.accentSoftText, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp), lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    Spacer(Modifier.height(6.dp))
                    val lastRec = remember(state.history, ex.libId, ex.name) { Engine.findLastExerciseRecord(state.history, ex.libId, ex.name) }
                    var showLastDetail by remember(ex.planExId) { mutableStateOf(false) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (lastRec != null) {
                            TonalButton(onClick = { repo.applyLastSessionToDraftExercise(exIdx); toast("已填入未完成组数据（已勾组保持不变）") }, modifier = Modifier.heightIn(min = 40.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                                Text("套上次数据", fontSize = 11.sp, color = palette.onSurface)
                            }
                        }
                        if (ex.restSec > 0) {
                            TonalButton(onClick = { onStartTimer(ex.restSec, "${ex.name} · ${Engine.restNextSetHint(ex)}") }, contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp)) {
                                Text("计时 休${ex.restSec}s", fontSize = 11.sp, color = palette.onSurface)
                            }
                        } else {
                            Text("不设组间休息", fontSize = 11.sp, color = palette.onSurfaceVariant)
                        }
                        if (lastRec != null) {
                            TonalButton(onClick = { showLastDetail = !showLastDetail }, contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp)) {
                                Text(if (showLastDetail) "收起上次" else "上次明细", fontSize = 11.sp, color = palette.accentSoftText)
                            }
                        }
                    }
                    if (showLastDetail && lastRec != null) {
                        val lastDate = remember(state.history, ex.libId, ex.name) {
                            state.history.filter { s -> s.records.any { r -> (ex.libId.isNotBlank() && r.libId == ex.libId) || r.name == ex.name } }
                                .maxByOrNull { it.endEpochMs }?.date.orEmpty()
                        }
                        Spacer(Modifier.height(6.dp))
                        LastSessionPeekCard(lastRec = lastRec, lastDate = lastDate)
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("组", modifier = Modifier.width(38.dp), fontSize = 11.sp, color = palette.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text(col1Label(ex), modifier = Modifier.weight(1f), fontSize = 11.sp, color = palette.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text(col2Label(ex), modifier = Modifier.weight(1f), fontSize = 11.sp, color = palette.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        if (rirExerciseSupported(ex)) {
                            Text("RIR", modifier = Modifier.width(44.dp), fontSize = 11.sp, color = palette.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            Spacer(Modifier.width(54.dp))
                        } else {
                            Spacer(Modifier.width(50.dp))
                        }
                    }

                    ex.sets.forEachIndexed { sIdx, st ->
                        val rowBg by androidx.compose.animation.animateColorAsState(targetValue = if (st.done) palette.accentSoft else palette.surfaceAlt, animationSpec = tween(180), label = "rowBgS")
                        val checkPop by androidx.compose.animation.core.animateFloatAsState(targetValue = if (st.done) 1.26f else 1f, animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow), label = "checkPopS")
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                modifier = Modifier.width(38.dp).height(48.dp).clip(RoundedCornerShape(10.dp)).clickable { val nw = !st.warmup; repo.updateSet(exIdx, sIdx, warmup = nw); if (nw) toast("已标为热身组 W") },
                                color = if (st.warmup) (if (palette.isDark) Color(0xFF3D2B0A) else Color(0xFFFEF3C7)) else palette.surfaceAlt, shape = RoundedCornerShape(10.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Text("${sIdx + 1}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (st.warmup) (if (palette.isDark) Color(0xFFFCD34D) else Color(0xFFB45309)) else palette.onSurface)
                                    if (st.warmup) Text("W", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color(0xFFD97706))
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                            Surface(
                                modifier = Modifier.weight(1f).height(48.dp).padding(horizontal = 3.dp).clip(RoundedCornerShape(10.dp)).clickable { keypadTarget = Triple(exIdx, sIdx, true) },
                                color = rowBg, shape = RoundedCornerShape(10.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(when (Engine.metricTypeOf(ex)) { "cardio_dist_time" -> Engine.formatNum(st.minutes, 1); "duration_sec" -> if (ex.isBodyweight) "自重" else Engine.formatKg(st.kg); else -> Engine.formatKg(st.kg) }, fontSize = if (Engine.metricTypeOf(ex) == "duration_sec" && ex.isBodyweight) 12.sp else 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                                }
                            }
                            Surface(
                                modifier = Modifier.weight(1f).height(48.dp).padding(horizontal = 3.dp).clip(RoundedCornerShape(10.dp)).clickable { keypadTarget = Triple(exIdx, sIdx, false) },
                                color = rowBg, shape = RoundedCornerShape(10.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(if (Engine.metricTypeOf(ex) == "cardio_dist_time") Engine.formatNum(st.distanceKm, 1) else "${st.reps}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                                }
                            }
                            if (rirExerciseSupported(ex)) {
                                RirCell(rir = st.rir, enabled = !st.warmup, rowBg = rowBg, onClick = { rirPickerTarget = Pair(exIdx, sIdx) })
                            }
                            Spacer(Modifier.width(if (rirExerciseSupported(ex)) 4.dp else 6.dp))
                            Button(
                                onClick = {
                                    com.personal.fitlog.ui.common.FeedbackFx.tick(context, state.settings.hapticFeedback)
                                    val (done, rest) = repo.toggleSet(exIdx, sIdx)
                                    if (done) {
                                        val freshEx = repo.state.value.draft?.exercises?.getOrNull(exIdx) ?: ex
                                        onStartTimer(rest, "${ex.name} · ${Engine.restNextSetHint(freshEx)}")
                                    }
                                },
                                modifier = Modifier.size(48.dp),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(0.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (st.done) palette.buttonBg else palette.surfaceAlt,
                                    contentColor = if (st.done) palette.buttonText else palette.onSurfaceVariant
                                )
                            ) { Icon(Icons.Default.Check, contentDescription = "完成本组", modifier = Modifier.size(20.dp)) }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                if (ex.sets.size <= 1) { toast("每个动作至少保留 1 组") }
                                else {
                                    val keep = draft?.exercises ?: emptyList()
                                    repo.removeLastSet(exIdx)
                                    actionSnack?.invoke(SnackActionRequest(message = "已删除最后一组", actionLabel = "撤销", onAction = { repo.restoreDraftExercises(keep) }))
                                }
                            }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) { Text("− 组", fontSize = 12.sp, color = palette.onSurfaceVariant) }
                            TextButton(onClick = { repo.addSet(exIdx) }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) { Text("+ 组", fontSize = 12.sp, color = palette.onSurfaceVariant) }
                            TextButton(onClick = {
                                val rc = ex.sets.count { !it.done }
                                if (rc == 0) { toast("剩余组已经全部勾完啦") }
                                else {
                                    val keep = draft?.exercises ?: emptyList()
                                    repo.completeRemainingSets(exIdx)
                                    if (rc == 1) onStartTimer(ex.restSec, ex.name)
                                    actionSnack?.invoke(SnackActionRequest(message = "已勾完剩余 $rc 组", actionLabel = "撤销", onAction = { repo.restoreDraftExercises(keep) }))
                                }
                            }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) { Text("勾完剩余", fontSize = 12.sp, color = palette.onSurfaceVariant) }
                        }
                        TextButton(onClick = { swapTargetExIdx = exIdx }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) {
                            Text("换动作", fontSize = 12.sp, color = palette.accentSoftText, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }

        // Sticky bottom session action bar (never scrolls away!)
        Surface(color = palette.surface, shadowElevation = 0.dp) {
            Column {
                HorizontalDivider(color = palette.outline.copy(alpha = 0.6f), thickness = 0.6.dp)
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TonalButton(onClick = { showNoteDialog = true }, modifier = Modifier.weight(0.85f).height(48.dp)) {
                        Text("有氧/备注", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    PrimaryButton(
                        onClick = { showFinishConfirm = true },
                        enabled = doneSets > 0,
                        modifier = Modifier.weight(1.4f).height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("完成训练 · $doneSets 组", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                }
            }
        }
    }

    focusConfirm?.let { fc ->
        AlertDialog(
            onDismissRequest = { focusConfirm = null },
            title = { Text(fc.first, fontSize = 16.sp) },
            text = { Text(fc.second, fontSize = 13.sp) },
            confirmButton = { PrimaryButton(onClick = { focusConfirm = null; fc.third.invoke() }, shape = RoundedCornerShape(12.dp)) { Text("确认") } },
            dismissButton = { TextButton(onClick = { focusConfirm = null }) { Text("取消") } }
        )
    }

    // Optional cardio / workout notes dialog
    if (showNoteDialog) {
        SafeFormDialog(
            title = "练后有氧与训练备注",
            onDismiss = { showNoteDialog = false },
            confirmText = "保存",
            dismissText = "关闭",
            onConfirm = { showNoteDialog = false },
            fillFraction = 0.62f
        ) {
            SoftTextField(value = cardioNote, onValueChange = { repo.updateDraftNotes(it, workoutNotes) }, label = { Text("练后有氧（如 爬楼机 20 分钟）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            SoftTextField(value = workoutNotes, onValueChange = { repo.updateDraftNotes(cardioNote, it) }, label = { Text("训练感受备注（选填）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }

    // Finish confirmation dialog
    if (showFinishConfirm) {
        SafeFormDialog(
            title = "完成并归档本次训练？",
            onDismiss = { showFinishConfirm = false },
            confirmText = "确认归档",
            dismissText = "继续练",
            onConfirm = {
                val missing = repo.missingTemplateExerciseCount()
                showFinishConfirm = false
                if (missing > 0) pendingArchiveMissing = missing else doFinish()
            },
            fillFraction = 0.62f
        ) {
            Text("已完成 $doneSets 个正式组 · 标称容量 $vol kg", fontSize = 13.sp, color = palette.onSurface, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            SoftTextField(value = cardioNote, onValueChange = { repo.updateDraftNotes(it, workoutNotes) }, label = { Text("练后有氧（如 爬楼机15分钟，选填）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            SoftTextField(value = workoutNotes, onValueChange = { repo.updateDraftNotes(cardioNote, it) }, label = { Text("备注（选填）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }

    if (pendingArchiveMissing > 0) {
        val missing = pendingArchiveMissing
        AlertDialog(
            onDismissRequest = { pendingArchiveMissing = 0 },
            title = { Text("把 $missing 个临时动作保存到训练日模板？", fontSize = 16.sp) },
            text = {
                Text(
                   "本次训练新增了 $missing 个当前训练日模板里没有的动作。" +
                       "保存后下次练同一天会自动带上；已存在动作的组次和重量不会被覆盖。",
                    fontSize = 13.sp, lineHeight = 19.sp
                )
            },
            confirmButton = {
                PrimaryButton(
                    onClick = {
                        val added = repo.syncDraftExercisesToPlan()
                        pendingArchiveMissing = 0
                        if (added > 0) toast("已同步 $added 个动作到训练日模板")
                        doFinish()
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("保存并归档（推荐）") }
            },
            dismissButton = {
                TextButton(onClick = { pendingArchiveMissing = 0; doFinish() }) { Text("仅归档") }
            }
        )
    }

    // Summary dialog
    finishedSession?.let { sess ->
        AlertDialog(
            onDismissRequest = { if (!hcSyncing) { finishedSession = null; onExitSessionMode() } },
            title = { Text("训练完成！", fontWeight = FontWeight.Bold, fontSize = 19.sp) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Box(modifier = Modifier.fillMaxWidth().height(90.dp), contentAlignment = Alignment.Center) {
                        com.personal.fitlog.ui.common.ConfettiCelebration(modifier = Modifier.fillMaxSize())
                        Surface(modifier = Modifier.size(60.dp), shape = androidx.compose.foundation.shape.CircleShape, color = palette.accentSoft) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = palette.accentSoftText, modifier = Modifier.size(34.dp))
                            }
                        }
                    }
                    Text(sess.planName, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                    Text("用时 ${sess.durationSec / 60} 分钟 · ${sess.totalSets} 正式组 · 容量 ${sess.volumeKg.toInt()} kg", fontSize = 12.5.sp, color = palette.accentSoftText, modifier = Modifier.padding(vertical = 6.dp))
                    sess.records.forEach { r ->
                        val setStr = r.sets.joinToString(" / ") { Engine.formatRecordSet(Engine.metricTypeOf(r), r.isDuration, it) }
                        Text("• ${r.name}：$setStr", fontSize = 12.sp, lineHeight = 18.sp, color = palette.onSurface)
                    }
                    if (lastNewPRs.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(color = palette.accentSoft, shape = RoundedCornerShape(10.dp)) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("恭喜！打破个人新纪录 (PR)", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                                lastNewPRs.forEach { Text("• $it", fontSize = 11.5.sp, color = palette.accentSoftText) }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = {
                            val base = TrainingInsights.sessionToPlanTemplate(sess)
                            val uniqueName = com.personal.fitlog.core.PlanStandards.uniqueName(base.name, repo.state.value.plans.map { it.name })
                            val p = base.copy(name = uniqueName)
                            repo.savePlanTemplate(p)
                            toast("已存为训练日模板「${p.name}」（${p.exercises.size} 个动作），可在「训练日」查看和开练")
                        },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                    ) { Text(" 把本次实战存为训练日模板（不影响当前轮换）", fontSize = 12.sp, color = palette.accentSoftText, fontWeight = FontWeight.SemiBold) }
                    if (sess.hcRecordId.isNotEmpty()) {
                        Text("✓ 已同步到 Health Connect", fontSize = 11.5.sp, color = palette.accentSoftText, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val ci = repo.createWorkoutCheckIn(sess)
                            finishedSession = null
                            onExitSessionMode()
                            onRequestPoster(ci)
                            toast("已同步到汇报时间线，可分享海报给教练")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.buttonBg, contentColor = palette.buttonText)
                    ) { Text("生成打卡海报发教练", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            enabled = !hcSyncing && sess.hcRecordId.isEmpty(),
                            onClick = {
                                hcSyncing = true
                                scope.launch {
                                    app.healthHelper.writeWorkout(sess)
                                        .onSuccess { id -> repo.markHcSynced(sess.id, id); finishedSession = sess.copy(hcRecordId = id.ifBlank { "synced" }); toast("已写入健康服务") }
                                        .onFailure { e -> toast("同步失败：${e.message}") }
                                    hcSyncing = false
                                }
                            }
                        ) { Text(if (sess.hcRecordId.isNotEmpty()) "已同步健康 ✓" else if (hcSyncing) "同步中..." else "同步到健康服务", fontSize = 12.sp, color = palette.onSurfaceVariant) }
                        TonalButton(onClick = { finishedSession = null; onExitSessionMode() }) { Text("完成", fontSize = 12.sp) }
                    }
                }
            }
        )
    }

    // Keypad / Cardio duration+distance dialog
    keypadTarget?.let { (exIdx, sIdx, isWeight) ->
        val ex = draft?.exercises?.getOrNull(exIdx)
        val st = ex?.sets?.getOrNull(sIdx)
        if (ex != null && st != null) {
            if (Engine.metricTypeOf(ex) == "cardio_dist_time") {
                CardioSetDialog(
                    exName = ex.name, setNo = sIdx + 1, st = st,
                    onDismiss = { keypadTarget = null },
                    onConfirm = { mins, km, applyRest ->
                        repo.updateSet(exIdx, sIdx, minutes = mins, distanceKm = km, applyToRest = applyRest)
                        keypadTarget = null
                    }
                )
            } else {
                NumberKeypadDialog(
                    title = "${ex.name} · 第 ${sIdx + 1} 组${if (isWeight) (if (Engine.metricTypeOf(ex) == "assist_reps") "辅助重量" else "重量/负重") else (if (Engine.metricTypeOf(ex) == "duration_sec") "保持秒数" else "次数")}",
                    initialValue = if (isWeight) st.kg else st.reps.toDouble(),
                    unit = if (isWeight) "kg" else (if (ex.isDuration) "秒" else "次"),
                    allowDecimal = isWeight,
                    showApplyToRest = true,
                    showPlateHint = isWeight && run {
                        val l = app.repo.allLibrary().firstOrNull { it.id == ex.libId }
                        val eq = l?.equipment ?: ""
                        eq.contains("杠铃") || eq.contains("史密斯")
                    },
                    onDismiss = { keypadTarget = null },
                    onConfirm = { v, applyRest ->
                        if (isWeight) repo.updateSet(exIdx, sIdx, kg = v, applyToRest = applyRest)
                        else repo.updateSet(exIdx, sIdx, reps = v.toInt().coerceAtLeast(1), applyToRest = applyRest)
                    }
                )
            }
        }
    }

    detailLib?.let { lib ->
        ExerciseDetailDialog(
            lib = lib,
            customMediaUri = state.customMedia[lib.id],
            onSetCustomMedia = { uri -> repo.setCustomMedia(lib.id, uri) },
            onDismiss = { detailLib = null },
            onAddToPlan = null,
            savedLinks = state.customTutorials[lib.id] ?: emptyList(),
            onAddLink = { t, u -> repo.addTutorialLink(lib.id, t, u) },
            onRemoveLink = { idx -> repo.removeTutorialLink(lib.id, idx) },
            history = state.history
        )
    }

    rirPickerTarget?.let { (exIdx, sIdx) ->
        val ex = draft?.exercises?.getOrNull(exIdx)
        val st = ex?.sets?.getOrNull(sIdx)
        if (ex != null && st != null) {
            RirPickerDialog(
                exName = ex.name, setNo = sIdx + 1, currentRir = st.rir,
                onDismiss = { rirPickerTarget = null },
                onSelect = { r -> repo.setSetRir(exIdx, sIdx, r); rirPickerTarget = null }
            )
        } else rirPickerTarget = null
    }

    swapTargetExIdx?.let { targetIdx ->
        val currentEx = exs.getOrNull(targetIdx)
        androidx.compose.ui.window.Dialog(onDismissRequest = { swapTargetExIdx = null }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(modifier = Modifier.fillMaxWidth().padding(10.dp).fillMaxHeight(0.88f).systemBarsPadding().imePadding(), shape = RoundedCornerShape(20.dp), color = palette.surface) {
                Column {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("器械被占换动作", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        TonalButton(onClick = { swapTargetExIdx = null }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) { Text("取消", fontSize = 12.sp) }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        ExerciseLibraryView(
                            state = state, app = app, toast = toast,
                            onAddExercise = {}, restrictPattern = currentEx?.pattern,
                            pickModeLabel = "换动作保留位置与组数，重量重置为新动作起步参考值（不改训练日模板）",
                            onPickDirect = { lib -> pendingSwapLib = lib }
                        )
                    }
                }
            }
        }
    }

    pendingSwapLib?.let { lib ->
        AlertDialog(
            onDismissRequest = { pendingSwapLib = null },
            title = { Text("确认替换动作？") },
            text = { Text("替换为「${lib.name}」：保留组数、重量重置为起步参考值并清空已勾状态（仅本次生效）。") },
            confirmButton = {
                Button(onClick = {
                    val idx = swapTargetExIdx
                    if (idx != null) { repo.swapDraftExercise(idx, lib); toast("已换为「${lib.name}」，请核对起步重量") }
                    pendingSwapLib = null; swapTargetExIdx = null
                }) { Text("确认替换") }
            },
            dismissButton = { TonalButton(onClick = { pendingSwapLib = null }) { Text("再看看") } }
        )
    }
}


private fun isStretchDraft(ex: DraftExercise): Boolean =
    ex.pattern == "mobility" || ex.name.contains("拉伸") || ex.name.contains("伸展") || ex.name.contains("热身") || ex.name.contains("猫式")

private fun col1Label(ex: DraftExercise): String {
    val mt = Engine.metricTypeOf(ex)
    return when (mt) {
       "cardio_dist_time" -> "时长(分)"
       "duration_sec" -> if (ex.isBodyweight) "方式" else "负重kg"
       "assist_reps" -> "辅助kg"
       "bodyweight_reps" -> if (isStretchDraft(ex)) "自重" else if (ex.perSide) "负重/只" else "负重(可0)"
        else -> if (ex.perSide) "每只 kg" else "重量 kg"
    }
}

private fun col2Label(ex: DraftExercise): String = when (Engine.metricTypeOf(ex)) {
   "cardio_dist_time" -> "距离km"
   "duration_sec" -> "秒数"
    else -> "次数"
}

@Composable
private fun CardioSetDialog(
    exName: String, setNo: Int, st: SetEntry,
    profile: com.personal.fitlog.core.CardioProfile? = null,
    planHint: String = "",
    onDismiss: () -> Unit, onConfirm: (Double, Double, Boolean) -> Unit
) {
    val usesDistance = profile == null || profile.usesDistance
    var mins by remember { mutableStateOf(if (st.minutes > 0) Engine.formatNum(st.minutes, 1) else (profile?.defaultMinutes ?: 20).toString()) }
    var km by remember { mutableStateOf(if (st.distanceKm > 0) Engine.formatNum(st.distanceKm, 2) else if (usesDistance) (profile?.defaultDistanceKm?.takeIf { it > 0 } ?: 3.0).toString() else "0") }
    var err by remember { mutableStateOf("") }
    val palette = LocalFitPalette.current
    fun validate(): Boolean {
        val m = mins.toDoubleOrNull()
        if (m == null || m <= 0 || m > 300) { err = "时长请填 1~300 分钟"; return false }
        if (usesDistance) {
            val k = km.toDoubleOrNull()
            if (k == null || k < 0 || k > 200) { err = "距离请填 0~200 km（可按器械面板修改）"; return false }
        }
        err = ""
        return true
    }
    SafeFormDialog(
        title = "$exName · 第 $setNo 段有氧",
        onDismiss = onDismiss,
        errorMessage = err.ifBlank { null },
        fillFraction = 0.8f,
        bottomBar = {
            TonalButton(onClick = onDismiss, modifier = Modifier.weight(0.75f).height(46.dp)) { Text("取消", fontSize = 12.5.sp) }
            TonalButton(onClick = {
                if (!validate()) return@TonalButton
                onConfirm(mins.toDouble(), if (usesDistance) km.toDouble() else 0.0, false)
            }, modifier = Modifier.weight(1f).height(46.dp), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("仅本段", fontSize = 12.sp, maxLines = 1) }
            PrimaryButton(onClick = {
                if (!validate()) return@PrimaryButton
                onConfirm(mins.toDouble(), if (usesDistance) km.toDouble() else 0.0, true)
            }, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1.15f).height(46.dp), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("同步后续", fontSize = 12.sp, maxLines = 1) }
        }
    ) {
        if (planHint.isNotBlank()) {
            Surface(color = palette.accentSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Text(planHint, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText, lineHeight = 17.sp, modifier = Modifier.padding(10.dp))
            }
            Spacer(Modifier.height(8.dp))
        }
        Text(
            when {
                profile == null -> "有氧按「时长（分钟）+ 距离（公里）」记录，比按秒或重量更直观。"
                !usesDistance -> "${profile.label}：本次只需记录实际时长（分钟）；计划中的${profile.resistanceLabel}/${profile.cadenceLabel}仅作提醒，不用填距离。"
                profile.distanceDerivedFromSpeed -> "跑步机：记录实际时长与器械显示的距离；计划里的速度和坡度仅作目标参考。"
                else -> "${profile.label}：记录实际时长与距离（${profile.hint}）"
            },
            fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftTextField(value = mins, onValueChange = { mins = it.filter { c -> c.isDigit() || c == '.' }; err = "" }, label = { Text("时长（分钟）") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            if (usesDistance) {
                SoftTextField(value = km, onValueChange = { km = it.filter { c -> c.isDigit() || c == '.' }; err = "" }, label = { Text(if (profile?.distanceDerivedFromSpeed == true) "距离 km（按器械）" else "距离（km）") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
        HorizontalChipRow {
            listOf(10, 15, 20, 30, 45).forEach { m -> ChoiceChipSimple("${m}分", false, { mins = m.toString(); err = "" }) }
        }
        if (usesDistance) {
            HorizontalChipRow(modifier = Modifier.padding(top = 4.dp)) {
                listOf("1", "2", "3", "5").forEach { k -> ChoiceChipSimple("${k}km", false, { km = k; err = "" }) }
            }
        }
    }
}

private fun rirExerciseSupported(ex: DraftExercise): Boolean {
    if (isStretchDraft(ex)) return false
    if (listOf("开合跳", "波比", "高抬腿", "登山跑", "深蹲跳", "HIIT", "间歇").any { ex.name.contains(it, ignoreCase = true) }) return false
    return Engine.metricTypeOf(ex) in listOf("weight_reps", "bodyweight_reps", "assist_reps")
}

@Composable
private fun RirCell(rir: Int?, enabled: Boolean, rowBg: Color, onClick: () -> Unit) {
    val palette = LocalFitPalette.current
    // Anti-clutter: unfilled RIR blends into the row with only a faint dash — zero visual noise until tapped.
    val bg = when {
        !enabled || rir == null -> rowBg
        rir <= 1 -> if (palette.isDark) Color(0xFF3D2B0A) else Color(0xFFFEF3C7)
        else -> palette.accentSoft.copy(alpha = 0.85f)
    }
    val fg = when {
        !enabled -> Color.Transparent
        rir == null -> palette.onSurfaceVariant.copy(alpha = 0.28f)
        rir <= 1 -> if (palette.isDark) Color(0xFFFCD34D) else Color(0xFFB45309)
        else -> palette.accentSoftText
    }
    Surface(
        modifier = Modifier.width(44.dp).height(48.dp).padding(horizontal = 2.dp).clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClick),
        color = bg,
        shape = RoundedCornerShape(10.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(if (rir == null) "·" else if (rir >= 5) "5+" else rir.toString(), fontSize = if (rir == null) 14.sp else 12.sp, fontWeight = FontWeight.Bold, color = fg)
        }
    }
}

@Composable
private fun RirPickerDialog(exName: String, setNo: Int, currentRir: Int?, onDismiss: () -> Unit, onSelect: (Int?) -> Unit) {
    val palette = LocalFitPalette.current
    val opts: List<Pair<Int?, String>> = listOf(
        null to "不记",
        0 to "0\n力竭",
        1 to "1",
        2 to "2",
        3 to "3",
        4 to "4",
        5 to "5+\n余力"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("第 $setNo 组 · 剩余几次余力（RIR）", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(exName, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                Text("RIR = 做完这一组时，以标准动作还能再做几次。RIR 0 = 完全力竭；RIR 2 = 还能再做 2 次。点一下直接保存，不弹键盘。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    opts.take(4).forEach { (v, label) ->
                        val sel = currentRir == v
                        Surface(
                            modifier = Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(10.dp)).clickable { onSelect(v) },
                            color = if (sel) palette.buttonBg else palette.surfaceAlt,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sel) palette.buttonText else palette.onSurface, lineHeight = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    opts.drop(4).forEach { (v, label) ->
                        val sel = currentRir == v
                        Surface(
                            modifier = Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(10.dp)).clickable { onSelect(v) },
                            color = if (sel) palette.buttonBg else palette.surfaceAlt,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sel) palette.buttonText else palette.onSurface, lineHeight = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun LastSessionPeekCard(lastRec: ExerciseRecord, lastDate: String) {
    val palette = LocalFitPalette.current
    Surface(color = palette.surfaceAlt.copy(alpha = 0.8f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text("上次（$lastDate）每组明细 · 只翻看，不影响倒计时", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
            Spacer(Modifier.height(4.dp))
            val mt = Engine.metricTypeOf(lastRec)
            lastRec.sets.forEachIndexed { i, st ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 1.5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (st.warmup) "第 ${i + 1} 组 (W 热身)" else "第 ${i + 1} 组", fontSize = 11.sp, color = palette.onSurfaceVariant)
                    Text(Engine.formatRecordSet(mt, lastRec.isDuration, st), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                }
            }
        }
    }
}
