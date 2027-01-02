package com.personal.fitlog

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.personal.fitlog.model.CheckInItem
import com.personal.fitlog.reminder.ReminderScheduler
import com.personal.fitlog.share.PosterRenderer
import com.personal.fitlog.timer.RestTimerHub
import com.personal.fitlog.timer.RestTimerService
import com.personal.fitlog.ui.body.BodyScreen
import com.personal.fitlog.ui.checkin.CheckInScreen
import com.personal.fitlog.ui.common.OnboardingDialog
import com.personal.fitlog.ui.common.PosterPreviewDialog
import com.personal.fitlog.ui.common.RoundedProgressBar
import com.personal.fitlog.ui.common.PrimaryButton
import com.personal.fitlog.ui.common.LocalSnackAction
import com.personal.fitlog.ui.common.SnackActionRequest
import com.personal.fitlog.ui.home.HomeScreen
import com.personal.fitlog.ui.settings.SettingsScreen
import com.personal.fitlog.ui.diet.DietScreen
import com.personal.fitlog.ui.plugins.ToolboxScreen
import com.personal.fitlog.ui.plugins.PluginMarketScreen
import com.personal.fitlog.ui.train.PlanEditorScreen
import com.personal.fitlog.ui.train.FitnessAcademyView
import com.personal.fitlog.ui.home.SmartAiMealDialog
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.foundation.layout.statusBarsPadding
import com.personal.fitlog.ui.theme.*
import com.personal.fitlog.ui.train.TrainScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Ensure reminders scheduled if enabled
        val app = application as FitApplication
        runCatching { ReminderScheduler.schedule(this, app.repo.state.value.settings.reminders) }

        setContent {
            val repo = app.repo
            val state by repo.state.collectAsState()
            val scope = rememberCoroutineScope()
            val snackbarHostState = remember { SnackbarHostState() }
            val context = LocalContext.current

            val toast: (String) -> Unit = { msg ->
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message = msg, withDismissAction = true, duration = SnackbarDuration.Short)
                }
            }

            val actionSnackImpl: (SnackActionRequest) -> Unit = { req ->
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val res = snackbarHostState.showSnackbar(
                        message = req.message,
                        actionLabel = req.actionLabel.ifBlank { null },
                        withDismissAction = true,
                        duration = if (req.longDuration) SnackbarDuration.Long else SnackbarDuration.Short
                    )
                    if (res == SnackbarResult.ActionPerformed) req.onAction() else req.onDismissed?.invoke()
                }
            }

            FitLogTheme(themeSkin = state.settings.themeSkin, pluginTheme = state.settings.themeSkin.let { sk -> if (sk.startsWith("plugin:")) state.installedPlugins.firstOrNull { p -> p.id == sk.removePrefix("plugin:") && p.kind == "theme_pack" && p.enabled && state.settings.enabledPlugins[p.id] != false } else null }) {
              CompositionLocalProvider(LocalSnackAction provides actionSnackImpl) {
                com.personal.fitlog.ui.update.UpdateHost(app = app)
                val palette = LocalFitPalette.current
                var tab by rememberSaveable { mutableIntStateOf(0) } // 0 首页, 1 训练, 2 饮食, 3 汇报, 4 我的
                var trainSubTab by rememberSaveable { mutableIntStateOf(0) } // 0 今日训练, 1 训练日, 2 动作库, 3 训练记录
                var sessionMode by rememberSaveable { mutableStateOf(false) } // Focused workout session UI
                var overlayStack by rememberSaveable { mutableStateOf(listOf<String>()) } // Secondary full-screen pages stack
    var pluginOverlayId by remember { mutableStateOf<String?>(null) }
                var showOnboardingReplay by rememberSaveable { mutableStateOf(false) }
                var editingPlanId by rememberSaveable { mutableStateOf<String?>(null) } // null means create new plan
    // V2.14.0: each open of the plan editor gets a fresh saveable-state key; otherwise reopening "planEditor"
    // restores the previous plan's rememberSaveable draft (clicking different 训练日 always edited the first one).
    var planEditorNonce by rememberSaveable { mutableStateOf(0) }
                var aiConfigRequestNonce by rememberSaveable { mutableStateOf(0) }
                val saveErrorMsg by repo.saveError.collectAsState()
                var showGlobalAiMeal by remember { mutableStateOf(false) }
                val saveableStateHolder = rememberSaveableStateHolder()
                val loadErrorMsg by repo.loadError.collectAsState()
                var showLoadErrorDialog by remember(loadErrorMsg) { mutableStateOf(loadErrorMsg != null) }
                val navPrefs = remember { context.getSharedPreferences("fitlog_ui_prefs", android.content.Context.MODE_PRIVATE) }
                var coachFloatOpen by rememberSaveable { mutableStateOf(false) }
                var coachPanelLoaded by remember { mutableStateOf(false) }
                // V2.4: 数据洞察深链「问私教」预填的提问（由 AiCoachScreen 首次消费后清空）
                var coachDraftPrompt by remember { mutableStateOf("") }
                LaunchedEffect(coachFloatOpen) { if (coachFloatOpen) coachPanelLoaded = true }
                var coachBubbleYFrac by remember { mutableFloatStateOf(navPrefs.getFloat("coach_bubble_y", 0.60f).coerceIn(0.06f, 0.88f)) }

                // V2.7.0: public trial is enabled by default; sync remaining quota / optional Baidu quota quietly on launch.
                LaunchedEffect(Unit) {
                    if (repo.state.value.settings.aiTrialMode) {
                        runCatching {
                            val iid = repo.ensureTrialInstallId()
                            val s0 = repo.state.value.settings
                            val st = withContext(Dispatchers.IO) { com.personal.fitlog.ai.AiClient().fetchTrialStatus(s0, iid) }
                            repo.update { st0 ->
                                st0.copy(settings = st0.settings.copy(
                                    aiTrialRemainingFen = st.remainingFen,
                                    aiTrialBaiduLimit = st.baiduLimit,
                                    aiTrialBaiduRemaining = if (st.baiduConfigured) st.baiduRemaining else -1
                                ))
                            }
                        }
                    }
                }

                var pendingStartPlanId by remember { mutableStateOf<String?>(null) }

                fun performStartSessionForPlan(pid: String) {
                    repo.selectPlan(pid, discardDraft = true)
                    sessionMode = true
                    tab = 1
                    trainSubTab = 0
                }

                fun startSessionForPlan(pid: String) {
                    val curD = state.draft
                    if (curD != null && curD.planId == pid) {
                        // Same plan as current draft: never reset progress, just enter focus view
                        repo.selectPlan(pid, discardDraft = false)
                        sessionMode = true
                        tab = 1
                        trainSubTab = 0
                    } else if (state.draft?.exercises?.any { e -> e.sets.any { it.done } } == true) {
                        pendingStartPlanId = pid // Ask BEFORE discarding unarchived checked sets
                    } else {
                        performStartSessionForPlan(pid)
                    }
                }

                fun selectBottomTab(idx: Int) {
                    sessionMode = false
                    tab = idx
                }

                BackHandler(enabled = overlayStack.isNotEmpty() || sessionMode || tab != 0) {
                    when {
                        overlayStack.isNotEmpty() -> overlayStack = overlayStack.dropLast(1)
                        sessionMode -> sessionMode = false
                        tab != 0 -> { tab = 0; trainSubTab = 0 }
                    }
                }
                var healthSyncing by remember { mutableStateOf(false) }
                var pendingSyncAfterGrant by remember { mutableStateOf(false) }
                // V2.7.1: top-level dialog so unsupported Health Connect guidance is never hidden behind snackbar/card/dialog
                var hcUnsupportedDialog by remember { mutableStateOf(false) }

                // Global poster host (can be triggered from Train summary, Body, Home, etc.)
                var globalPosterItem by remember { mutableStateOf<CheckInItem?>(null) }
                var globalPosterBmp by remember { mutableStateOf<Bitmap?>(null) }
                var globalPosterLoading by remember { mutableStateOf(false) }

                LaunchedEffect(globalPosterItem) {
                    val item = globalPosterItem
                    if (item != null) {
                        globalPosterLoading = true
                        globalPosterBmp = null
                        globalPosterBmp = withContext(Dispatchers.IO) {
                            // V2.11.0: honor the selected poster palette (Settings / Report picker, incl. plugin skins)
                            val sNow = repo.state.value
                            val themes = PosterRenderer.themesFor(sNow.installedPlugins)
                            val th = themes.firstOrNull { it.id == sNow.settings.posterThemeId } ?: themes.first()
                            PosterRenderer.renderCheckInPoster(context, item, th)
                        }
                        globalPosterLoading = false
                    }
                }

                val notifPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

                val hcPermissionLauncher = rememberLauncherForActivityResult(
                    PermissionController.createRequestPermissionResultContract()
                ) { granted ->
                    scope.launch {
                        val readOk = granted.any { it in app.healthHelper.readPermissions }
                        val total = app.healthHelper.allPermissions.size
                        val miss = (total - granted.size).coerceAtLeast(0)
                        toast(
                            if (miss == 0) "已授权全部 $total 项健康权限"
                            else "已授权 ${granted.size}/$total 项健康权限，剩余 $miss 项可在 Health Connect → 应用 → FitLog 逐项开启"
                        )
                        if (pendingSyncAfterGrant && readOk) {
                            pendingSyncAfterGrant = false
                            healthSyncing = true
                            app.healthHelper.readDailySummary(LocalDate.now().toString())
                                .onSuccess { cache ->
                                    repo.updateHealthCache(cache)
                                    val hr = cache.heartRateAvg?.let { " · 心率 ${it}bpm" } ?: ""
                                    toast("已同步健康数据：活动 ${cache.activeKcal?.toInt() ?: 0}kcal · 步数 ${cache.steps ?: 0} · 睡眠 ${cache.sleepHours?.let { "${it}h" } ?: "—"}$hr")
                                }
                                .onFailure { e -> toast("同步失败：${e.message}") }
                            healthSyncing = false
                        }
                    }
                }

                fun requestHcPermissions() {
                    if (!app.healthHelper.isAvailable()) {
                        hcUnsupportedDialog = true
                        return
                    }
                    pendingSyncAfterGrant = true
                    runCatching { hcPermissionLauncher.launch(app.healthHelper.allPermissions) }
                        .onFailure {
                            val opened = app.healthHelper.openHealthConnectSettings()
                            toast("无法直接打开授权页：${it.message}" + if (opened) "；已打开系统健康设置" else "；请手动打开系统健康设置")
                        }
                }

                fun syncHealthNow() {
                    if (healthSyncing) return
                    if (!app.healthHelper.isAvailable()) {
                        hcUnsupportedDialog = true
                        return
                    }
                    healthSyncing = true
                    scope.launch {
                        val granted = app.healthHelper.grantedPermissions()
                        if (granted.none { it in app.healthHelper.readPermissions }) {
                            healthSyncing = false
                            pendingSyncAfterGrant = true
                            requestHcPermissions()
                            return@launch
                        }
                        app.healthHelper.readDailySummary(LocalDate.now().toString())
                            .onSuccess { cache ->
                                repo.updateHealthCache(cache)
                                val extras = buildList {
                                    cache.heartRateAvg?.let { add("心率 ${it}bpm") }
                                    cache.restingHeartRate?.let { add("静息 $it") }
                                    cache.hrvRmssd?.let { add("HRV ${it}ms") }
                                    cache.spo2Avg?.let { add("血氧 ${it}%") }
                                    cache.distanceKm?.let { add("距离 ${it}km") }
                                    cache.exerciseMin?.let { add("运动 $it 分钟") }
                                }.joinToString(" · ")
                                toast("已同步：活动 ${cache.activeKcal?.toInt() ?: 0}kcal · ${cache.steps ?: 0} 步 · 睡眠 ${cache.sleepHours?.let { "${it}h" } ?: "未记录"}" + if (extras.isNotBlank()) " · $extras" else "")
                            }
                            .onFailure { e -> toast("读取失败：${e.message}") }
                        healthSyncing = false
                    }
                }

                fun startTimer(seconds: Int, label: String) {
                    if (seconds <= 0) {
                        toast("该动作不设组间休息")
                        return
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                        if (!granted && !navPrefs.getBoolean("notif_perm_asked", false)) {
                            navPrefs.edit().putBoolean("notif_perm_asked", true).apply()
                            runCatching { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                            toast("允许通知后，锁屏和手表也能收到组间休息结束提醒（只提示这一次）")
                        }
                    }
                    runCatching {
                        RestTimerService.start(this@MainActivity, seconds, label)
                    }.onFailure { e -> toast("启动后台计时失败：${e.message}") }
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                val currentState by rememberUpdatedState(state)
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> {
                                // V2.7.1: if Android froze the background app mid-download, resume quietly when user returns
                                runCatching { app.updateManager.onAppForeground() }
                                // V2.23: periodic plugin revocation refresh (throttled to once per 6h) so blocked plugin versions
                                // are disabled even if the user never opens the plugin market.
                                scope.launch(Dispatchers.IO) {
                                    runCatching {
                                        val prefs = getSharedPreferences("fitlog_ui_prefs", MODE_PRIVATE)
                                        val now = System.currentTimeMillis()
                                        if (now - prefs.getLong("last_revocation_check", 0L) < 6L * 3600_000L) return@launch
                                        val conn = (java.net.URL("https://ybxs887.cn/fitlog/market/revocations.json").openConnection() as java.net.HttpURLConnection).apply {
                                            connectTimeout = 8000; readTimeout = 8000; requestMethod = "GET"
                                        }
                                        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                                        conn.disconnect()
                                        val list = com.personal.fitlog.core.plugin.PluginRevocationPolicy.parse(body)
                                        if (list.schema == com.personal.fitlog.core.plugin.PluginRevocationPolicy.SCHEMA) {
                                            val clean = com.personal.fitlog.core.plugin.PluginRevocationPolicy.sanitizeEntries(list.entries)
                                            if (com.personal.fitlog.core.plugin.PluginRevocationPolicy.validateEntries(clean).isEmpty()) {
                                                repo.setPluginRevocations(clean)
                                            }
                                        }
                                        prefs.edit().putLong("last_revocation_check", now).apply()
                                    }
                                }
                                if (currentState.settings.autoReadHealthConnect && app.healthHelper.isAvailable()) {
                                    scope.launch {
                                        val granted = app.healthHelper.grantedPermissions()
                                        if (granted.any { it in app.healthHelper.readPermissions }) {
                                            app.healthHelper.readDailySummary(LocalDate.now().toString()).onSuccess { cache ->
                                                repo.updateHealthCache(cache)
                                            }
                                        }
                                    }
                                }
                            }
                            else -> {}
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                // V2.7.1: root Box hosts Scaffold + floating AI overlay as siblings (avoids Scaffold bottomBar padding gap above IME)
                Box(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = palette.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        // Single root Column inside Scaffold.bottomBar: M3 Scaffold overlaps multiple root children at the same bottom slot!
                        // Stacking timer banner + 5-tab NavigationBar in ONE Column + outer navigationBarsPadding keeps them stacked AND above 3-button nav / gesture bar on every page.
                        Column(modifier = Modifier.fillMaxWidth().background(palette.background).navigationBarsPadding()) {
                        RestTimerBanner(
                            onAddSec = { d -> RestTimerService.addTime(this@MainActivity, d) },
                            onSkip = { RestTimerService.skip(this@MainActivity) },
                            soundEnabled = state.settings.soundFeedback,
                            hapticEnabled = state.settings.hapticFeedback,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
                        )
                        if (overlayStack.isEmpty() && !sessionMode) {
                            val selColor = if (palette.isDark) palette.accent else palette.buttonBg
                            val navItemColors = NavigationBarItemDefaults.colors(
                                selectedIconColor = selColor,
                                selectedTextColor = selColor,
                                indicatorColor = palette.accentSoft,
                                unselectedIconColor = palette.onSurfaceVariant.copy(alpha = 0.75f),
                                unselectedTextColor = palette.onSurfaceVariant.copy(alpha = 0.85f)
                            )
                            NavigationBar(containerColor = palette.surface, tonalElevation = 0.dp, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)) {
                                NavigationBarItem(
                                    colors = navItemColors, selected = tab == 0 && overlayStack.isEmpty(), onClick = { selectBottomTab(0) },
                                    icon = { Icon(if (tab == 0) Icons.Rounded.Home else Icons.Outlined.Home, contentDescription = "首页", modifier = Modifier.size(22.dp)) },
                                    label = { Text("首页", fontSize = 11.sp, fontWeight = if (tab == 0) FontWeight.SemiBold else FontWeight.Normal) }
                                )
                                NavigationBarItem(
                                    colors = navItemColors, selected = tab == 1 && overlayStack.isEmpty(), onClick = { sessionMode = false; tab = 1 },
                                    icon = { Icon(if (tab == 1) Icons.Rounded.FitnessCenter else Icons.Outlined.FitnessCenter, contentDescription = "训练", modifier = Modifier.size(22.dp)) },
                                    label = { Text("训练", fontSize = 11.sp, fontWeight = if (tab == 1) FontWeight.SemiBold else FontWeight.Normal) }
                                )
                                NavigationBarItem(
                                    colors = navItemColors, selected = tab == 2 && overlayStack.isEmpty(), onClick = { selectBottomTab(2) },
                                    icon = { Icon(if (tab == 2) Icons.Rounded.Restaurant else Icons.Outlined.Restaurant, contentDescription = "饮食", modifier = Modifier.size(22.dp)) },
                                    label = { Text("饮食", fontSize = 11.sp, fontWeight = if (tab == 2) FontWeight.SemiBold else FontWeight.Normal) }
                                )
                                NavigationBarItem(
                                    colors = navItemColors, selected = tab == 3 && overlayStack.isEmpty(), onClick = { selectBottomTab(3) },
                                    icon = { Icon(if (tab == 3) Icons.Rounded.Assessment else Icons.Outlined.Assessment, contentDescription = "汇报", modifier = Modifier.size(21.dp)) },
                                    label = { Text("汇报", fontSize = 11.sp, fontWeight = if (tab == 3) FontWeight.SemiBold else FontWeight.Normal) }
                                )
                                NavigationBarItem(
                                    colors = navItemColors, selected = tab == 4 && overlayStack.isEmpty(), onClick = { selectBottomTab(4) },
                                    icon = { Icon(if (tab == 4) Icons.Rounded.Person else Icons.Outlined.Person, contentDescription = "我的", modifier = Modifier.size(22.dp)) },
                                    label = { Text("我的", fontSize = 11.sp, fontWeight = if (tab == 4) FontWeight.SemiBold else FontWeight.Normal) }
                                )
                            }
                        }
                        }
                    }
                ) { innerPadding ->
                    // background BEFORE padding(innerPadding) so system bar / nav-bar inset areas are filled with palette.background (no black bands)
                    Box(modifier = Modifier.fillMaxSize().background(palette.background).padding(innerPadding)) {
                        Box(modifier = Modifier.widthIn(max = 680.dp).fillMaxSize().align(Alignment.TopCenter)) {
                        if (overlayStack.isNotEmpty()) {
                            val currentOverlay = overlayStack.last()
                            val overlayStateKey = if (currentOverlay == "planEditor") {
                                "overlay_${overlayStack.size - 1}_planEditor_${editingPlanId ?: "new"}_$planEditorNonce"
                            } else "overlay_${overlayStack.size - 1}_$currentOverlay"
                            saveableStateHolder.SaveableStateProvider(key = overlayStateKey) {
                                when (currentOverlay) {
                                    "body" -> Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(onClick = { overlayStack = overlayStack.dropLast(1) }) {
                                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface)
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("身体数据与体测", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                                                Text("体重、围度、体脂与体态变化记录", fontSize = 11.sp, color = palette.onSurfaceVariant)
                                            }
                                        }
                                        Box(modifier = Modifier.weight(1f)) {
                                            BodyScreen(state = state, app = app, toast = toast)
                                        }
                                    }
                                    "toolbox" -> ToolboxScreen(
                                        state = state, app = app,
                                        onBack = { overlayStack = overlayStack.dropLast(1) },
                                        onOpenMarket = { overlayStack = overlayStack + "market" },
                                        toast = toast
                                    )
                                    "market" -> PluginMarketScreen(
                                        state = state, app = app,
                                        onBack = { overlayStack = overlayStack.dropLast(1) },
                                        toast = toast
                                    )
                                    "starterTemplates" -> com.personal.fitlog.ui.train.StarterTemplatesScreen(
                                        state = state, app = app,
                                        onBack = { overlayStack = overlayStack.dropLast(1) },
                                        toast = toast
                                    )
                                    "academy" -> com.personal.fitlog.ui.knowledge.KnowledgeCenterScreen(
                                        state = state, app = app,
                                        onBack = { overlayStack = overlayStack.dropLast(1) },
                                        onAskCoach = { q ->
                                            coachDraftPrompt = q
                                            // keep knowledge center underneath so Back returns to the same tab/search state
                                            overlayStack = overlayStack + "aiCoach"
                                        },
                                        toast = toast
                                    )
                                    "planEditor" -> {
                                        val initialPlan = editingPlanId?.let { id -> state.plans.firstOrNull { it.id == id } }
                                        if (initialPlan == null && editingPlanId != null) {
                                            // Target plan was deleted while editor was open/stale: fail safe, never silently create a blank plan.
                                            LaunchedEffect(editingPlanId, planEditorNonce) { overlayStack = overlayStack.dropLast(1); editingPlanId = null }
                                        } else {
                                            PlanEditorScreen(
                                                state = state, app = app, initialPlan = initialPlan,
                                                onDismiss = { overlayStack = overlayStack.dropLast(1); editingPlanId = null },
                                                onSaved = { saved ->
                                                    repo.savePlanTemplate(saved)
                                                    overlayStack = overlayStack.dropLast(1)
                                                    editingPlanId = null
                                                    toast("训练日「${saved.name}」已保存")
                                                },
                                                toast = toast
                                            )
                                        }
                                    }
                                    "assessment" -> {
                                        com.personal.fitlog.ui.settings.AiAssessmentScreen(
                                            state = state,
                                            onBack = { overlayStack = overlayStack.dropLast(1) },
                                            onSaved = { updatedProfile -> repo.updateProfile { updatedProfile } },
                                            onApplyTargets = { tk, rk, tp, rp ->
                                                repo.updateSettings { it.copy(trainDayTargetKcal = tk, restDayTargetKcal = rk, trainDayProteinG = tp, restDayProteinG = rp) }
                                            },
                                            toast = toast
                                        )
                                    }
                                    "aiHub" -> com.personal.fitlog.ui.settings.AiHubScreen(
                                        state = state,
                                        onBack = { overlayStack = overlayStack.dropLast(1) },
                                        onOpenAiCoach = { overlayStack = overlayStack + "aiCoach" },
                                        onOpenAiConfig = { overlayStack = emptyList(); tab = 4; aiConfigRequestNonce += 1 },
                                        onOpenAssessment = { overlayStack = overlayStack + "assessment" },
                                        onOpenAiMemory = { overlayStack = overlayStack + "aiMemory" }
                                    )
                                    "settingsCenter" -> {
                                        com.personal.fitlog.ui.settings.SettingsScreen(
                                            state = state, app = app, healthSyncing = healthSyncing,
                                            onRequestHcPermissions = { requestHcPermissions() },
                                            onSyncHealth = { syncHealthNow() }, toast = toast,
                                            onOpenBody = { overlayStack = overlayStack.dropLast(1) + listOf("body") },
                                            onOpenToolbox = { overlayStack = overlayStack + "toolbox" },
                                            onOpenMarket = { overlayStack = overlayStack + "market" },
                                            onOpenAcademy = { overlayStack = overlayStack + "academy" },
                                            onOpenAiCoach = { overlayStack = overlayStack + "aiCoach" },
                                            viewMode = "detail",
                                            onBackFromDetail = { overlayStack = overlayStack.dropLast(1) },
                                            onOpenAssessment = { overlayStack = overlayStack + "assessment" },
                                            onOpenAiMemory = { overlayStack = overlayStack + "aiMemory" },
                                            onOpenAiHub = { overlayStack = overlayStack + "aiHub" },
                                            onOpenOnboarding = { showOnboardingReplay = true },
                                            onOpenPlugin = { id -> pluginOverlayId = id; overlayStack = overlayStack + "plugin" }
                                        )
                                    }
                                    "aiMemory" -> com.personal.fitlog.ui.settings.AiMemoryScreen(
                                        state = state,
                                        onBack = { overlayStack = overlayStack.dropLast(1) },
                                        onAdd = { text, tag ->
                                            repo.update { st ->
                                                st.copy(aiMemories = (st.aiMemories + com.personal.fitlog.model.AiMemoryItem(
                                                    id = "mem_${System.currentTimeMillis()}_${(100..999).random()}",
                                                    text = text.trim().take(100), tag = tag.take(16),
                                                    createdAtMs = System.currentTimeMillis()
                                                )).takeLast(30))
                                            }
                                        },
                                        onDelete = { id -> repo.update { st -> st.copy(aiMemories = st.aiMemories.filterNot { it.id == id }) } },
                                        toast = toast
                                    )
                                    "plugin" -> {
                                        com.personal.fitlog.ui.plugins.PluginScreenHost(
                                            pluginId = pluginOverlayId.orEmpty(),
                                            state = state, app = app,
                                            onBack = { overlayStack = overlayStack.dropLast(1); pluginOverlayId = null },
                                            toast = toast
                                        )
                                    }
                                    "aiCoach" -> {
                                        com.personal.fitlog.ui.coach.AiCoachScreen(
                                            state = state, app = app,
                                            onBack = { overlayStack = overlayStack.dropLast(1) },
                                            onOpenAiConfig = { overlayStack = emptyList(); tab = 4; aiConfigRequestNonce += 1 },
                                            toast = toast,
                                            onGoPlans = { overlayStack = emptyList(); sessionMode = false; tab = 1; trainSubTab = 1 },
                                            onStartPlanNow = { pid -> overlayStack = emptyList(); startSessionForPlan(pid) },
                                            initialPrompt = coachDraftPrompt,
                                            onInitialPromptConsumed = { coachDraftPrompt = "" }
                                        )
                                    }
                                }
                            }
                        } else {
                            AnimatedContent(
                                targetState = tab,
                                transitionSpec = {
                                    (fadeIn(tween(FitMotion.STATE_MS)) + slideInHorizontally(tween(FitMotion.PAGE_MS, easing = FitMotion.EASE)) { if (targetState > initialState) it / 10 else -it / 10 }) togetherWith
                                        fadeOut(tween(140))
                                },
                                label = "mainTabTransition"
                            ) { targetTab ->
                                saveableStateHolder.SaveableStateProvider(key = "main_tab_$targetTab") {
                                    when (targetTab) {
                                        0 -> HomeScreen(
                                            state = state, app = app, healthSyncing = healthSyncing,
                                            onStartWorkout = { pid -> startSessionForPlan(pid) },
                                            onOpenTrain = { sessionMode = false; tab = 1; trainSubTab = 0 },
                                            onSyncHealth = { syncHealthNow() },
                                            onRequestHcPermissions = { requestHcPermissions() },
                                            toast = toast,
                                            onOpenSettings = { tab = 4 },
                                            onOpenAcademy = { overlayStack = overlayStack + "academy" },
                                            onOpenDiet = { tab = 2 },
                                            onOpenBody = { overlayStack = overlayStack + "body" },
                                            onOpenToolbox = { overlayStack = overlayStack + "toolbox" },
                                            onOpenMarket = { overlayStack = overlayStack + "market" },
                                            onOpenAiMeal = { showGlobalAiMeal = true },
                                            onOpenPlansLibrary = { sessionMode = false; tab = 1; trainSubTab = 1 },
                                            onOpenAiConfig = { tab = 4; aiConfigRequestNonce += 1 },
                                            onOpenStarterTemplates = { overlayStack = overlayStack + "starterTemplates" },
                                            onOpenAiCoach = { overlayStack = overlayStack + "aiCoach" },
                                            onOpenAssessment = { overlayStack = overlayStack + "assessment" }
                                        )
                                        1 -> TrainScreen(
                                            state = state, app = app, subTab = trainSubTab, onSubTabChange = { trainSubTab = it },
                                            onStartTimer = { sec, lbl -> startTimer(sec, lbl) }, toast = toast,
                                            onRequestPoster = { item -> globalPosterItem = item },
                                            sessionMode = sessionMode,
                                            onExitSessionMode = { sessionMode = false },
                                            onBackHome = { sessionMode = false; tab = 0 },
                                            onEditPlan = { pid ->
                                                editingPlanId = pid
                                                planEditorNonce += 1
                                                // Never stack duplicate planEditor entries on fast double-taps.
                                                overlayStack = if (overlayStack.lastOrNull() == "planEditor") overlayStack.dropLast(1) + "planEditor" else overlayStack + "planEditor"
                                            },
                                            onStartPlanSession = { pid -> startSessionForPlan(pid) },
                                            onEnterFocusMode = { sessionMode = true },
                                            onOpenTemplateLibrary = { overlayStack = overlayStack + "starterTemplates" },
                                            onOpenMarket = { overlayStack = overlayStack + "market" },
                                            onOpenAcademy = { overlayStack = overlayStack + "academy" },
                                            onOpenDiet = { tab = 2 },
                                            onOpenAiCoachPrompt = { prompt -> coachDraftPrompt = prompt; overlayStack = overlayStack + "aiCoach" }
                                        )
                                        2 -> DietScreen(
                                            state = state, app = app, healthSyncing = healthSyncing,
                                            onSyncHealth = { syncHealthNow() },
                                            onRequestHcPermissions = { requestHcPermissions() },
                                            toast = toast,
                                            onOpenAiMeal = { showGlobalAiMeal = true },
                                            onOpenAiConfig = { tab = 4; aiConfigRequestNonce += 1 },
                                            onOpenAiCoachPrompt = { prompt -> coachDraftPrompt = prompt; overlayStack = overlayStack + "aiCoach" }
                                        )
                                        3 -> CheckInScreen(state = state, app = app, toast = toast)
                                        4 -> SettingsScreen(
                                            state = state, app = app, healthSyncing = healthSyncing,
                                            onRequestHcPermissions = { requestHcPermissions() },
                                            onSyncHealth = { syncHealthNow() }, toast = toast,
                                            onOpenBody = { overlayStack = overlayStack + "body" },
                                            onOpenToolbox = { overlayStack = overlayStack + "toolbox" },
                                            onOpenMarket = { overlayStack = overlayStack + "market" },
                                            onOpenAcademy = { overlayStack = overlayStack + "academy" },
                                            aiConfigRequestNonce = aiConfigRequestNonce,
                                            viewMode = "hub",
                                            onOpenSettingsCenter = { overlayStack = overlayStack + "settingsCenter" },
                                            onOpenAiCoach = { overlayStack = overlayStack + "aiCoach" },
                                            onOpenAssessment = { overlayStack = overlayStack + "assessment" },
                                            onOpenAiMemory = { overlayStack = overlayStack + "aiMemory" },
                                            onOpenAiHub = { overlayStack = overlayStack + "aiHub" },
                                            onOpenOnboarding = { showOnboardingReplay = true },
                                            onOpenPlugin = { id -> pluginOverlayId = id; overlayStack = overlayStack + "plugin" }
                                        )
                                    }
                                }
                            }
                        }

                        // Non-dismissible save failure warning banner (retry on tap)
                        if (saveErrorMsg != null) {
                            Surface(
                                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(10.dp)
                                    .clip(RoundedCornerShape(12.dp)).clickable {
                                        scope.launch(Dispatchers.IO) {
                                            val ok = repo.flushNow()
                                            if (ok) toast("重试保存成功，数据已落盘") else toast("保存仍然失败，请检查手机存储空间")
                                        }
                                    },
                                color = Color(0xFFB91C1C), shape = RoundedCornerShape(12.dp), shadowElevation = 8.dp
                            ) {
                                Text("⚠ " + (saveErrorMsg ?: ""), color = Color.White, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(12.dp))
                            }
                        }
                    
                        }

                    }
                }

                        val onFullCoachPage = overlayStack.lastOrNull() == "aiCoach"
                        if (state.settings.coachBubbleEnabled && !coachFloatOpen && !onFullCoachPage && state.onboardingDone && overlayStack.isEmpty()) {
                            // V2.26: draggable AI button. Default sits at the bottom-right but ABOVE the bottom navigation bar
                            // (the V2.25 pinned FAB overlapped the nav bar and could not be moved). Dragging clamps inside the
                            // safe area (status bar top .. nav bar top; right side avoids a landscape system nav bar) and snaps to the nearest side
                            // edge when released. Default y=1 sits at the bottom-right just above the bottom navigation bar.
                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val density = androidx.compose.ui.platform.LocalDensity.current
                                val navBottomPx = androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(density)
                                val navRightPx = androidx.compose.foundation.layout.WindowInsets.navigationBars.getRight(density, androidx.compose.ui.platform.LocalLayoutDirection.current)
                                val statusTopPx = androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(density)
                                val imeBottomPx = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density)
                                val bubbleSize = 48.dp
                                val edgeMargin = 10.dp
                                val bottomBarReserve = with(density) { navBottomPx.toDp() + 88.dp + imeBottomPx.toDp() } // 80dp NavigationBar + bottom margin
                                val rightReserve = with(density) { navRightPx.toDp() }
                                val minX = edgeMargin
                                val maxX = (maxWidth - bubbleSize - edgeMargin - rightReserve).coerceAtLeast(minX)
                                val minY = with(density) { statusTopPx.toDp() + 8.dp }
                                val maxY = (maxHeight - bottomBarReserve - bubbleSize).coerceAtLeast(minY)
                                var bubbleX by remember { mutableFloatStateOf(navPrefs.getFloat("coach_bubble_x", 1f).coerceIn(0f, 1f)) }
                                var bubbleY by remember { mutableFloatStateOf(navPrefs.getFloat("coach_bubble_y2", 1f).coerceIn(0f, 1f)) }
                                val xDp = minX + (maxX - minX) * bubbleX
                                val yDp = minY + (maxY - minY) * bubbleY
                                Surface(
                                    modifier = Modifier
                                        .offset(x = xDp, y = yDp)
                                        .size(bubbleSize)
                                        .clip(RoundedCornerShape(50))
                                        .clickable { coachFloatOpen = true }
                                        .pointerInput(maxX, maxY, minX, minY) {
                                            detectDragGestures(
                                                onDragEnd = {
                                                    bubbleX = if (bubbleX < 0.5f) 0f else 1f
                                                    navPrefs.edit().putFloat("coach_bubble_x", bubbleX).putFloat("coach_bubble_y2", bubbleY).apply()
                                                }
                                            ) { change, dragAmount ->
                                                change.consume()
                                                val wPx = (maxX - minX).toPx().coerceAtLeast(1f)
                                                val hPx = (maxY - minY).toPx().coerceAtLeast(1f)
                                                bubbleX = (bubbleX + dragAmount.x / wPx).coerceIn(0f, 1f)
                                                bubbleY = (bubbleY + dragAmount.y / hPx).coerceIn(0f, 1f)
                                            }
                                        },
                                    shape = RoundedCornerShape(50), color = palette.buttonBg.copy(alpha = 0.92f), shadowElevation = 6.dp,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = "AI 私教悬浮按钮：点按打开，可拖动到屏幕任意位置", tint = palette.buttonText, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }

                        // Floating AI Coach window: minimized state keeps composable & ongoing jobs alive via unplaced 0-size layout
                        if (coachPanelLoaded || coachFloatOpen) {
                            val panelOpen = coachFloatOpen
                            if (panelOpen) {
                                BackHandler { coachFloatOpen = false }
                                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)).clickable { coachFloatOpen = false })
                            }
                            // V2.7.1: anchor panel to bottom of safe area (system bars ∪ IME). Input bar sits directly on the keyboard,
                            // no Scaffold bottomBar double padding / no blank gap below the panel.
                            Box(
                                modifier = Modifier.fillMaxSize().then(
                                    if (panelOpen) Modifier.windowInsetsPadding(
                                        androidx.compose.foundation.layout.WindowInsets.systemBars.union(androidx.compose.foundation.layout.WindowInsets.ime)
                                    ) else Modifier
                                )
                            ) {
                                Box(
                                    modifier = Modifier.align(Alignment.BottomCenter)
                                        .fillMaxWidth(0.94f).widthIn(max = 680.dp)
                                        .fillMaxHeight(0.92f)
                                        .then(
                                            if (panelOpen) Modifier
                                            else Modifier.layout { measurable, constraints ->
                                                measurable.measure(constraints)
                                                layout(0, 0) { }
                                            }
                                        )
                                        .alpha(if (panelOpen) 1f else 0f)
                                        .clip(RoundedCornerShape(22.dp))
                                        .shadow(if (panelOpen) 16.dp else 0.dp, RoundedCornerShape(22.dp))
                                        .clickable(enabled = panelOpen, onClick = { })
                                ) {
                                    Surface(color = palette.surface, modifier = Modifier.fillMaxSize()) {
                                        com.personal.fitlog.ui.coach.AiCoachScreen(
                                            state = state, app = app,
                                            onBack = { coachFloatOpen = false },
                                            onOpenAiConfig = { coachFloatOpen = false; tab = 4; aiConfigRequestNonce += 1 },
                                            toast = toast,
                                            isFloating = true,
                                            onGoPlans = { coachFloatOpen = false; sessionMode = false; tab = 1; trainSubTab = 1 },
                                            onStartPlanNow = { pid -> coachFloatOpen = false; overlayStack = emptyList(); startSessionForPlan(pid) },
                                            isActive = panelOpen,
                                            initialPrompt = coachDraftPrompt,
                                            onInitialPromptConsumed = { coachDraftPrompt = "" }
                                        )
                                    }
                                }
                            }
                        }
                }

                if (showGlobalAiMeal) {
                    SmartAiMealDialog(
                        state = state, slots = state.settings.mealSlots,
                        onOpenAiConfig = { showGlobalAiMeal = false; tab = 4; aiConfigRequestNonce += 1 },
                        ensureTrialInstallId = { repo.ensureTrialInstallId() },
                        onTrialRemaining = { fen -> repo.update { st -> st.copy(settings = st.settings.copy(aiTrialRemainingFen = fen)) } },
                        onBaiduRemaining = { rem -> repo.update { st -> st.copy(settings = st.settings.copy(aiTrialBaiduRemaining = rem)) } },
                        onDismiss = { showGlobalAiMeal = false },
                        onSaved = { name, slotId, kcal, pro, carb, fat, photoNames, aiDetail ->
                            repo.addMealWithPhotos(LocalDate.now().toString(), slotId, name, kcal, pro, carb, fat, savePreset = false, photoNames = photoNames.take(2), aiDetail = aiDetail)
                            toast("已记入今日饮食账本")
                            showGlobalAiMeal = false
                        }
                    )
                }

                // Global poster preview
                if (globalPosterItem != null) {
                    PosterPreviewDialog(
                        bitmap = globalPosterBmp,
                        loading = globalPosterLoading,
                        title = "训练打卡海报",
                        shareTextContent = globalPosterItem?.let { ci -> "教练好！今日打卡：${ci.title}（${ci.date}）" + (ci.kcal?.let { " 约${it}kcal" } ?: "") + (ci.proteinG?.let { " 蛋白${it}g" } ?: "") } ?: "",
                        onDismiss = { globalPosterItem = null },
                        toast = toast
                    )
                }

                // First-install welcome wizard (NEVER shown to existing users upgrading with data!)
                if (!state.onboardingDone) {
                    OnboardingDialog { mode, nick, h, age, gender, weightKg, bedTime, wakeTime, workoutTime, mealCount, mealRhythmNote, eveningSnack ->
                        repo.completeOnboarding(mode, nick, h, age, gender, weightKg, bedTime, wakeTime, workoutTime, mealCount, mealRhythmNote, eveningSnack)
                        toast("欢迎加入 FitLog，$nick！已根据你的档案与节律生成专属参考目标 🎉")
                    }
                }
                // Exposed onboarding replay from 我的/设置中心: prefilled, profile-only update, never wipes plans/history/diet/AI settings
                if (state.onboardingDone && showOnboardingReplay) {
                    val replayWeight = state.bodyScans.filter { it.weightKg != null }.maxByOrNull { it.date }?.weightKg
                    OnboardingDialog(
                        initialProfile = state.userProfile,
                        initialWeightKg = replayWeight,
                        replay = true,
                        onCancel = { showOnboardingReplay = false },
                        onComplete = { _, nick, h, age, gender, weightKg, bed, wake, workout, mealCount, rhythm, snack ->
                            repo.updateProfile { cur ->
                                cur.copy(
                                    nickname = nick.trim().ifBlank { "朋友" },
                                    heightCm = h.coerceIn(120.0, 230.0),
                                    age = age.coerceIn(12, 100),
                                    gender = if (gender == "female") "female" else "male",
                                    bedTime = bed, wakeTime = wake, workoutTime = workout,
                                    mealCount = mealCount.coerceIn(1, 6),
                                    mealRhythmNote = rhythm.trim().take(160),
                                    eveningSnack = snack.trim().take(30)
                                )
                            }
                            if (weightKg != null && weightKg.isFinite() && weightKg in 25.0..250.0) {
                                val todayStr = java.time.LocalDate.now().toString()
                                val existing = state.bodyScans.firstOrNull { it.date == todayStr && it.source == "manual" }
                                repo.upsertScan(
                                    existing?.copy(weightKg = weightKg)
                                        ?: com.personal.fitlog.model.BodyScan(
                                            id = "scan_${System.currentTimeMillis()}", date = todayStr,
                                            source = "manual", updatedAt = System.currentTimeMillis(), weightKg = weightKg
                                        )
                                )
                            }
                            showOnboardingReplay = false
                            toast("新手引导已重新查看，基础资料已更新（训练/饮食/课表与 AI 设置保持不变）")
                        }
                    )
                }

                pendingStartPlanId?.let { targetPid ->
                    AlertDialog(
                        onDismissRequest = { pendingStartPlanId = null },
                        title = { Text("切换并开始另一套训练？") },
                        text = { Text("当前课表有尚未归档的勾组进度，切换后将清空未归档勾选（已归档历史不受影响）。若需保留当前进度，请先取消并去「完成训练」归档。") },
                        confirmButton = {
                            PrimaryButton(onClick = {
                                pendingStartPlanId = null
                                performStartSessionForPlan(targetPid)
                            }) { Text("清空勾选并开始") }
                        },
                        dismissButton = { TextButton(onClick = { pendingStartPlanId = null }) { Text("取消保留进度") } }
                    )
                }

                LaunchedEffect(Unit) {
                    withContext(Dispatchers.IO) {
                        runCatching { com.personal.fitlog.core.muscle.MuscleCatalogRepo.ensureLoaded(context) }
                    }
                }

                if (hcUnsupportedDialog) {
                    AlertDialog(
                        onDismissRequest = { hcUnsupportedDialog = false },
                        title = { Text("当前设备暂不支持 Health Connect", fontWeight = FontWeight.ExtraBold) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("这台设备未安装或未启用系统「健康连接 / Health Connect」，所以无法自动同步手表健康数据。", fontSize = 13.sp, lineHeight = 19.sp)
                                Text("• 先在系统设置或应用商店启用 / 更新 Health Connect", fontSize = 12.sp, lineHeight = 18.sp)
                                Text("• 三星手表：在 Samsung Health 中开启「与 Health Connect 同步」", fontSize = 12.sp, lineHeight = 18.sp)
                                Text("• 也可以回到「饮食 → 手表/同步」手动填写今日活动消耗、步数与睡眠", fontSize = 12.sp, lineHeight = 18.sp)
                            }
                        },
                        confirmButton = {
                            PrimaryButton(onClick = {
                                hcUnsupportedDialog = false
                                val opened = app.healthHelper.openHealthConnectSettings()
                                if (!opened) toast("未能打开系统健康设置，请手动打开：设置 → 安全与隐私 → 健康连接 / Health Connect")
                            }) { Text("打开健康设置", fontSize = 12.5.sp) }
                        },
                        dismissButton = {
                            TextButton(onClick = { hcUnsupportedDialog = false }) { Text("知道了") }
                        }
                    )
                }

                if (showLoadErrorDialog && loadErrorMsg != null) {
                    AlertDialog(
                        onDismissRequest = { showLoadErrorDialog = false },
                        title = { Text("数据保护模式", fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.error) },
                        text = { Text(loadErrorMsg ?: "") },
                        confirmButton = {
                            Button(onClick = { showLoadErrorDialog = false; tab = 4 }) { Text("去导入备份恢复") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showLoadErrorDialog = false }) { Text("稍后处理") }
                        }
                    )
                }
              }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        runCatching { (application as FitApplication).repo.flushNow() }
    }
}

@Composable
private fun RestTimerBanner(
    onAddSec: (Int) -> Unit,
    onSkip: () -> Unit,
    soundEnabled: Boolean = true,
    hapticEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val timer by RestTimerHub.state.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(timer.running, timer.endAtMs) {
        while (timer.running) {
            nowMs = System.currentTimeMillis()
            delay(100)
        }
    }

    val remainMs = timer.endAtMs - nowMs
    val remainSec = if (remainMs > 0) (remainMs + 999) / 1000L else 0L
    var lastTickSec by remember(timer.endAtMs) { mutableStateOf(-1L) }

    // Last 5 seconds audible/visual/haptic urgency ticks (respect user's sound/haptic settings)
    LaunchedEffect(remainSec, timer.endAtMs) {
        if (timer.running && remainSec in 1L..5L && remainSec != lastTickSec) {
            lastTickSec = remainSec
            if (hapticEnabled) com.personal.fitlog.ui.common.FeedbackFx.tick(context, true)
            if (soundEnabled) {
                runCatching {
                    val tg = android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 75)
                    tg.startTone(android.media.ToneGenerator.TONE_CDMA_PIP, 120)
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runCatching { tg.release() } }, 350L)
                }
            }
        }
    }

    if (!timer.running || remainMs <= 0) return

    val timeStr = String.format(Locale.US, "%02d:%02d", remainSec / 60, remainSec % 60)
    val pct = (remainMs.toFloat() / (timer.totalSec.coerceAtLeast(1) * 1000f)).coerceIn(0f, 1f)
    val urgent = remainSec <= 5L
    val bg = if (urgent) Color(0xFF3B1216) else HeroDark
    val accent = if (urgent) Color(0xFFFCA5A5) else FitGreen

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = bg, shape = RoundedCornerShape(20.dp),
        shadowElevation = 12.dp, tonalElevation = 4.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Timer, contentDescription = "组间计时中", tint = accent, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(timer.label, color = Color(0xFFE5E7EB), fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(
                        timeStr, color = accent, fontSize = 32.sp, fontWeight = FontWeight.Black,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        modifier = Modifier.graphicsLayer { alpha = 0.99f }
                    )
                }
                Button(
                    onClick = { onSkip() },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = if (urgent) Color(0xFF450A0A) else Color(0xFF042F22)),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.height(44.dp), shape = RoundedCornerShape(12.dp)
                ) { Text("跳过 ›", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold) }
            }
            Spacer(Modifier.height(8.dp))
            RoundedProgressBar(pct = pct, color = accent, trackColor = Color(0xFF2A2C33), height = 6.dp)
            Spacer(Modifier.height(9.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-15 to "−15s", 15 to "+15s", 30 to "+30s").forEach { (delta, lbl) ->
                    Surface(
                        modifier = Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(10.dp)).clickable { onAddSec(delta) },
                        color = Color(0xFF2A2C33).let { if (urgent) Color(0xFF531B21) else it }, shape = RoundedCornerShape(10.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(lbl, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Text(
                "加减时只影响本次休息，不会改动课表默认时间",
                color = Color(0xFF9CA3AF), fontSize = 10.5.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}
