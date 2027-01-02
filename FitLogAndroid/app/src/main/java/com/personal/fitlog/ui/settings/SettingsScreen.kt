package com.personal.fitlog.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.ai.AiUrls
import com.personal.fitlog.ai.AiClient
import com.personal.fitlog.ai.AiUsageMath
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.coach.AiTargetAdvisor
import com.personal.fitlog.core.plugin.PluginRegistry
import com.personal.fitlog.BuildConfig
import com.personal.fitlog.data.BackupManager
import com.personal.fitlog.data.PhotoStorage
import com.personal.fitlog.data.exportWorkoutsAndScansCsv
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.ReminderConfig
import com.personal.fitlog.model.UserProfile
import com.personal.fitlog.reminder.ReminderScheduler
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import androidx.compose.ui.focus.focusRequester

@Composable
fun SettingsScreen(
    state: AppState,
    app: FitApplication,
    healthSyncing: Boolean,
    onRequestHcPermissions: () -> Unit,
    onSyncHealth: () -> Unit,
    toast: (String) -> Unit,
    onOpenBody: () -> Unit = {},
    onOpenToolbox: () -> Unit = {},
    onOpenMarket: () -> Unit = {},
    onOpenAcademy: () -> Unit = {},
    onOpenAiCoach: () -> Unit = {},
    aiConfigRequestNonce: Int = 0,
    viewMode: String = "detail",
    onOpenSettingsCenter: () -> Unit = {},
    onBackFromDetail: () -> Unit = {},
    onOpenAssessment: () -> Unit = {},
    onOpenAiMemory: () -> Unit = {},
    onOpenAiHub: () -> Unit = {},
    onOpenOnboarding: () -> Unit = {},
    onOpenPlugin: (String) -> Unit = {}
) {
    val repo = app.repo
    val settings = state.settings
    val assessmentMissing = remember(state.userProfile, state.bodyScans) { AiTargetAdvisor.missingInputs(state) }
    val settingsAssessmentDone = assessmentMissing.isEmpty()
    val aiCenterSummary = (if (settings.aiTrialMode) "AI 体验额度" else "已连接 AI 模型") +
       " · 评估" + (if (settingsAssessmentDone) "已完善" else "还差 ${assessmentMissing.size} 项") +
       " · 记忆 ${state.aiMemories.size} 条"
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var grantedSet by remember { mutableStateOf<Set<String>>(emptySet()) }
    var refreshTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(refreshTick) { grantedSet = app.healthHelper.grantedPermissions() }

    var showProfileEdit by remember { mutableStateOf(false) }
    var showAiConfig by remember { mutableStateOf(false) }
    var showFeedback by remember { mutableStateOf(false) }
    var pendingUninstallPlugin by remember { mutableStateOf<com.personal.fitlog.model.PluginPackage?>(null) }
    val aiNoncePrefs = remember { context.getSharedPreferences("fitlog_ui_prefs", android.content.Context.MODE_PRIVATE) }
    LaunchedEffect(aiConfigRequestNonce) {
        val lastDone = aiNoncePrefs.getInt("ai_config_handled_nonce", 0)
        if (aiConfigRequestNonce > lastDone) {
            aiNoncePrefs.edit().putInt("ai_config_handled_nonce", aiConfigRequestNonce).apply()
            showAiConfig = true
        }
    }
    var showGoals by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showCleanSwitchConfirm by remember { mutableStateOf(false) }
    var showNotices by remember { mutableStateOf(false) }
    // V2.8.0: two-level Settings Center (category dashboard -> focused section page)
    // V2.10.2: saveable so returning from child pages keeps the current section; system back first returns to the settings dashboard.
    var settingsSection by rememberSaveable { mutableStateOf("") }
    androidx.activity.compose.BackHandler(enabled = viewMode == "detail" && settingsSection.isNotEmpty()) {
        settingsSection = ""
    }

    // Backup/Restore V2 states
    var pendingRestoreFile by remember { mutableStateOf<java.io.File?>(null) }
    var showRestoreDefaultConfirm by remember { mutableStateOf(false) }
    var pendingRestoreName by remember { mutableStateOf("") }
    var backupBusy by remember { mutableStateOf(false) }
    var showQuickBackupList by remember { mutableStateOf(false) }
    var exportIncludeKeys by remember { mutableStateOf(false) }
    var showSafetySnapshotDialog by remember { mutableStateOf(false) }

    // SAF export zip
    val saveZipSafLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            scope.launch {
                backupBusy = true
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        BackupManager.exportZipToUri(context, uri, repo.state.value, exportIncludeKeys)
                        true
                    }.getOrDefault(false)
                }
                toast(if (ok) "全量备份包（含照片）已导出成功！" else "导出失败，请重试")
                backupBusy = false
            }
        }
    }

    // SAF export CSV
    val saveCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            runCatching {
                val csv = exportWorkoutsAndScansCsv(state)
                (context.contentResolver.openOutputStream(uri) ?: throw java.io.IOException("无法写入 CSV")).use { it.write(("\uFEFF" + csv).toByteArray(Charsets.UTF_8)) }
                toast("表格 CSV 已导出，可用 Excel 打开")
            }.onFailure { toast("导出失败") }
        }
    }

    // Open backup file (zip or json)
    val openBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val bf = withContext(Dispatchers.IO) { runCatching { BackupManager.cacheUriToFile(context, uri) }.getOrNull() }
                if (bf == null || !bf.exists() || bf.length() == 0L) toast("读取备份文件失败或为空")
                else {
                    pendingRestoreFile = bf
                    val realName = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                                if (c.moveToFirst()) c.getString(0) else null
                            }
                        }.getOrNull()
                    }
                    pendingRestoreName = realName ?: uri.lastPathSegment ?: "备份文件"
                }
            }
        }
    }

    // Avatar picker for profile
    val avatarPicker = rememberGalleryMultiPicker(maxCount = 1) { uris ->
        scope.launch {
            val name = withContext(Dispatchers.IO) { uris.firstOrNull()?.let { u -> runCatching { PhotoStorage.importImage(context, u, maxDimension = 512) }.getOrNull() } }
            if (name != null) repo.updateProfile { it.copy(avatarPhotoName = name) }
        }
    }

    if (viewMode == "detail") {
        val headerTitle = when (settingsSection) {
           "" -> "设置中心"
           "appearance" -> "外观与主题"
           "ai" -> "AI 与识菜"
           "health" -> "健康与手表"
           "training" -> "训练与提醒"
           "data" -> "数据与备份"
            else -> "插件与扩展"
        }
        val headerSubtitle = when (settingsSection) {
           "" -> "外观、AI、健康、训练、数据与插件分区管理"
           "appearance" -> "界面皮肤 · 海报配色（含插件海报皮肤）"
           "ai" -> "公共额度 · 模型接口 · 拍照识菜"
           "health" -> "Health Connect · 多品牌手表 · 硬件计步"
           "training" -> "每日营养目标 · 作息提醒"
           "data" -> "备份恢复 · 清理重置 · 检查更新"
            else -> "插件市场 · 工具箱 · 功能模块开关"
        }
        Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (settingsSection.isNotEmpty()) settingsSection = "" else onBackFromDetail() }) {
                    Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = if (settingsSection.isEmpty()) "返回我的" else "返回设置中心", tint = LocalFitPalette.current.onSurface)
                }
                Column {
                    Text(headerTitle, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = LocalFitPalette.current.onSurface)
                    Text(headerSubtitle, fontSize = 11.sp, color = LocalFitPalette.current.onSurfaceVariant)
                }
            }
    LazyColumn(
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (settingsSection.isEmpty()) {
            item {
                val posterThemes = com.personal.fitlog.share.PosterRenderer.themesFor(state.installedPlugins)
                val curPoster = posterThemes.firstOrNull { it.id == settings.posterThemeId } ?: posterThemes.firstOrNull()
                val appThemeLabel = if (settings.themeSkin.startsWith("plugin:")) {
                    state.installedPlugins.firstOrNull { it.id == settings.themeSkin.removePrefix("plugin:") }?.name ?: "插件界面主题"
                } else FitPalettes.get(settings.themeSkin).label
                val posterPluginCount = posterThemes.size - com.personal.fitlog.share.PosterRenderer.THEMES.size
                val currentPalette = LocalFitPalette.current
                Surface(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable { settingsSection = "appearance" },
                    color = currentPalette.surface, shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, currentPalette.outline.copy(alpha = 0.6f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("外观与主题", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = currentPalette.accentSoftText)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    if (curPoster != null) "$appThemeLabel · 海报 ${curPoster.label}" else appThemeLabel,
                                    fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = currentPalette.onSurface, maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    if (posterPluginCount > 0) "已装 ${posterPluginCount} 个海报皮肤 · 点击切换界面皮肤 / 海报配色"
                                    else "点击切换界面皮肤 / 海报配色；去插件市场安装海报皮肤（如晨雾薄荷）后会自动出现在这里",
                                    fontSize = 11.sp, color = currentPalette.onSurfaceVariant, lineHeight = 15.sp
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("›", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = currentPalette.accentSoftText)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(20.dp).clip(CircleShape).background(currentPalette.heroBg))
                            Box(modifier = Modifier.size(20.dp).clip(CircleShape).background(currentPalette.accent))
                            Box(modifier = Modifier.size(20.dp).clip(CircleShape).background(currentPalette.background).border(1.dp, currentPalette.outline, CircleShape))
                            Spacer(Modifier.width(4.dp))
                            if (curPoster != null) {
                                Box(modifier = Modifier.size(20.dp).clip(CircleShape).background(Color(curPoster.bgStart)).border(1.dp, currentPalette.outline, CircleShape))
                                Box(modifier = Modifier.size(20.dp).clip(CircleShape).background(Color(curPoster.accent)))
                            }
                            Spacer(Modifier.weight(1f))
                            Text("界面 + 海报", fontSize = 11.5.sp, color = currentPalette.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                val hcOk = runCatching { app.healthHelper.isAvailable() }.getOrDefault(false)
                val posterPluginCount = state.installedPlugins.count { it.kind == "poster_theme" && it.enabled }
                SectionCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                    SettingsMenuRow("", "外观与主题", "界面皮肤 · 海报配色 · 插件皮肤", if (posterPluginCount > 0) "$posterPluginCount 个海报皮肤 ›" else "去选择 ›") { settingsSection = "appearance" }
                    HubDivider()
                    SettingsMenuRow("", "AI 中心", aiCenterSummary, "进入 ›") { onOpenAiHub() }
                    HubDivider()
                    SettingsMenuRow("⌚", "健康与手表", if (hcOk) "Health Connect 可用 · 已授权 ${grantedSet.size}/${app.healthHelper.allPermissions.size} · 多品牌与硬件计步" else "Health Connect 不可用 · 支持手动填写与硬件计步", "管理 ›") { settingsSection = "health" }
                    HubDivider()
                    SettingsMenuRow("", "训练与提醒", "每日营养目标 · 作息提醒", "›") { settingsSection = "training" }
                    HubDivider()
                    SettingsMenuRow("", "数据与备份", "本地备份/恢复 · 安全快照 · 清理重置 · 检查更新", "›") { settingsSection = "data" }
                    HubDivider()
                    SettingsMenuRow("", "插件与扩展", "插件市场 · 工具箱 · 功能模块开关 · 插件说明", "已装 ${state.installedPlugins.size} ›") { settingsSection = "plugins" }
                    HubDivider()
                    SettingsMenuRow("", "健身知识中心", "系统课程 · 专业知识库 · 教程笔记", "进入 ›") { onOpenAcademy() }
                    HubDivider()
                    SettingsMenuRow("", "问题反馈", "Bug / 建议 / 内容纠错，直接发送给作者（可匿名）", "去反馈 ›") { showFeedback = true }
                }
            }
        } else {
            item {
                val sectionDesc = when (settingsSection) {
                   "appearance" -> "界面皮肤与海报配色分开管理；已安装的海报皮肤会出现在下方「海报配色」。"
                   "ai" -> "公共额度默认开启，AI 私教与识菜共用；也可以关闭公共试用，改填自己的主模型 Key（仅存本机）。"
                   "health" -> "Health Connect 授权、多品牌手表说明、本机硬件计步传感器。"
                   "training" -> "每日营养目标与作息提醒。"
                   "data" -> "备份、恢复、清理重置与检查更新。"
                    else -> "插件入口、功能模块开关与安全说明。"
                }
                Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { settingsSection = "" }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("‹ 返回设置中心", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = LocalFitPalette.current.accentSoftText)
                }
                Text(sectionDesc, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }

        if (settingsSection == "plugins") {
            item {
                val runnableNow = com.personal.fitlog.ui.plugins.PluginEntries.installedRunnable(state.installedPlugins)
                SectionCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                    HubRow("插件市场", "工具、课表、饮食包、海报皮肤、界面主题与 AI 风格插件", "已装 ${state.installedPlugins.size} ›", onOpenMarket)
                    HubDivider()
                    HubRow("工具与插件", "已装功能插件（周期记录、习惯、计时、放松、食谱）与计算工具", "进入 ›", onOpenToolbox)
                    runnableNow.forEach { rp ->
                        HubDivider()
                        HubRow(rp.name, rp.summary, "打开 ›") { onOpenPlugin(rp.id) }
                    }
                }
            }
        }

        if (settingsSection == "appearance") {
        // Theme skins picker (5 curated palettes)
        item {
            SectionCard {
                SectionTitle("界面皮肤", subtitle = "切换整个 App 的配色，与海报配色分开管理")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FitPalettes.map.values.toList().chunked(2).forEach { rowItems ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowItems.forEach { p ->
                                val sel = settings.themeSkin == p.id
                                Surface(
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).bounceClick { repo.updateSettings { it.copy(themeSkin = p.id) } },
                                    color = LocalFitPalette.current.surface,
                                    border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) p.accent else LocalFitPalette.current.outline),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Box(modifier = Modifier.size(18.dp).clip(CircleShape).background(p.heroBg))
                                            Box(modifier = Modifier.size(18.dp).clip(CircleShape).background(p.accent))
                                            Box(modifier = Modifier.size(18.dp).clip(CircleShape).background(p.background).border(1.dp, LocalFitPalette.current.outline, CircleShape))
                                        }
                                        Spacer(Modifier.height(7.dp))
                                        Text(p.label + if (sel) " ✓" else "", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface)
                                        Text(p.desc, fontSize = 11.5.sp, color = LocalFitPalette.current.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }

                    val pluginThemes = state.installedPlugins.filter { it.kind == "theme_pack" && it.enabled && settings.enabledPlugins[it.id] != false }
                    if (pluginThemes.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text("插件界面皮肤（来自插件市场 · 切换整个 App 配色）：", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = LocalFitPalette.current.onSurfaceVariant)
                        pluginThemes.chunked(2).forEach { rowItems ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowItems.forEach { pt ->
                                    val p = FitPalettes.fromPluginTheme(pt)
                                    val sel = settings.themeSkin == "plugin:${pt.id}"
                                    Surface(
                                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).bounceClick {
                                            repo.update { s -> com.personal.fitlog.core.plugin.PluginLifecycle.setEnabled(s, pt.id, true).copy(settings = s.settings.copy(themeSkin = "plugin:${pt.id}")) }
                                        },
                                        color = LocalFitPalette.current.surface,
                                        border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) p.accent else LocalFitPalette.current.outline),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Box(modifier = Modifier.size(18.dp).clip(CircleShape).background(p.heroBg))
                                                Box(modifier = Modifier.size(18.dp).clip(CircleShape).background(p.accent))
                                                Box(modifier = Modifier.size(18.dp).clip(CircleShape).background(p.background).border(1.dp, LocalFitPalette.current.outline, CircleShape))
                                            }
                                            Spacer(Modifier.height(7.dp))
                                            Text(p.label + if (sel) " ✓" else "", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                            Text("插件主题", fontSize = 11.sp, color = LocalFitPalette.current.onSurfaceVariant)
                                        }
                                    }
                                }
                                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = LocalFitPalette.current.outline.copy(alpha = 0.5f))
                    Spacer(Modifier.height(8.dp))
                    val posterThemes = com.personal.fitlog.share.PosterRenderer.themesFor(state.installedPlugins)
                    val builtinPosterIds = remember { com.personal.fitlog.share.PosterRenderer.THEMES.map { it.id }.toSet() }
                    val selectedPosterId = settings.posterThemeId.ifBlank { posterThemes.firstOrNull()?.id ?: "" }
                    Text("海报配色（打卡 / 训练 / 周报海报）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface)
                    Text("只改变生成海报的配色，不影响 App 界面；已安装的海报皮肤会出现在这里，点一下立即生效并保存。", fontSize = 11.5.sp, color = LocalFitPalette.current.onSurfaceVariant, lineHeight = 15.sp, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
                    posterThemes.chunked(2).forEach { rowItems ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowItems.forEach { th ->
                                val psel = th.id == selectedPosterId
                                val isPluginPoster = th.id !in builtinPosterIds
                                Surface(
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).bounceClick {
                                        repo.updateSettings { it.copy(posterThemeId = th.id) }
                                        toast("已切换海报配色：${th.label}" + if (isPluginPoster) "（插件皮肤）" else "")
                                    },
                                    color = LocalFitPalette.current.surface,
                                    border = BorderStroke(if (psel) 2.dp else 1.dp, if (psel) LocalFitPalette.current.accent else LocalFitPalette.current.outline),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Box(modifier = Modifier.size(18.dp).clip(CircleShape).background(Color(th.bgStart)).border(1.dp, LocalFitPalette.current.outline, CircleShape))
                                            Box(modifier = Modifier.size(18.dp).clip(CircleShape).background(Color(th.bgEnd)))
                                            Box(modifier = Modifier.size(18.dp).clip(CircleShape).background(Color(th.accent)))
                                        }
                                        Spacer(Modifier.height(7.dp))
                                        Text(th.label + if (psel) " ✓" else "", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                        Text(
                                            when {
                                                psel && isPluginPoster -> "插件海报皮肤 · 当前使用"
                                                isPluginPoster -> "插件海报皮肤 · 点击选用"
                                                psel -> "内置海报配色 · 当前使用"
                                                else -> "内置海报配色 · 点击选用"
                                            },
                                            fontSize = 11.sp, color = if (psel) LocalFitPalette.current.accentSoftText else LocalFitPalette.current.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    TextButton(onClick = onOpenMarket, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)) {
                        Text("去插件市场安装更多界面皮肤 / 海报皮肤 ›", fontSize = 12.sp, color = LocalFitPalette.current.accentSoftText)
                    }
                }
            }
        }
        }

        if (settingsSection == "data") {
        // Data Backup & Seamless Update Center
        item {
            SectionCard {
                SectionTitle("备份与升级", subtitle = "同证书覆盖安装自动保留数据")
                var showBackupInfo by remember { mutableStateOf(false) }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("默认脱敏不含 Key · 只打包引用照片", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("备份指南 ⓘ", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = LocalFitPalette.current.accentSoftText, modifier = Modifier.clickable { showBackupInfo = true }.padding(4.dp))
                }
                if (showBackupInfo) {
                    AlertDialog(
                        onDismissRequest = { showBackupInfo = false },
                        shape = RoundedCornerShape(24.dp),
                        title = { Text("备份与升级说明", fontSize = 17.sp, fontWeight = FontWeight.Bold) },
                        text = {
                            Text("• 同证书覆盖安装：直接把新 APK 覆盖安装，数据自动保留，不会弹新手向导；首次升级还会留存旧数据快照。\n\n• 隐私保护：备份 ZIP 默认清空全部 API Key，且只打包你的记录引用到的照片。\n\n• 智能合并：保留手机当前数据，把备份去重合并进来（本机 Key 不变）。\n• 覆盖恢复：用备份替换全部记录，执行前会自动保存安全快照，可在「管理备份包 / 安全快照」里找回。\n\n• 系统文件选择器找不到下载目录的 zip 时：点左上角菜单进「下载 / Download → FitLog」手动选。", fontSize = 12.5.sp, lineHeight = 19.sp, modifier = Modifier.verticalScroll(rememberScrollState()))
                        },
                        confirmButton = { Button(onClick = { showBackupInfo = false }) { Text("知道了") } }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { exportIncludeKeys = !exportIncludeKeys }) {
                    Checkbox(checked = exportIncludeKeys, onCheckedChange = { exportIncludeKeys = it }, colors = CheckboxDefaults.colors(checkedColor = LocalFitPalette.current.buttonBg))
                    Text("ZIP 附带本机 API Key（自用换机再勾）", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                Button(
                    enabled = !backupBusy,
                    onClick = {
                        scope.launch {
                            backupBusy = true
                            val msg = withContext(Dispatchers.IO) {
                                runCatching {
                                    val zipFile = BackupManager.buildZipToTempFile(context, repo.state.value, exportIncludeKeys)
                                    val fname = BackupManager.backupFilePrefix() + "${LocalDate.now()}-${System.currentTimeMillis() % 100000}.zip"
                                    val where = BackupManager.saveZipFileToPublicDownloads(context, zipFile, fname)
                                   "已自动备份到：$where（约 ${zipFile.length() / 1024}KB）"
                                }.getOrElse { "自动保存失败：${it.message}，可改用下方「选位置存 ZIP」" }
                            }
                            toast(msg)
                            backupBusy = false
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LocalFitPalette.current.buttonBg, contentColor = LocalFitPalette.current.buttonText),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) { Text(if (backupBusy) "备份处理中..." else "一键自动备份到「下载/FitLog」", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp) }

                Spacer(Modifier.height(8.dp))
                Button(
                    enabled = !backupBusy,
                    onClick = { openBackupLauncher.launch(arrayOf("*/*")) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LocalFitPalette.current.accentSoft, contentColor = LocalFitPalette.current.accentSoftText),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) { Text("导入备份恢复（支持 ZIP / 旧版 JSON）", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp) }

                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TonalButton(onClick = { saveZipSafLauncher.launch(BackupManager.backupFilePrefix() + "backup-${LocalDate.now()}.zip") }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
                        Text("选位置存 ZIP", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    TonalButton(onClick = { saveCsvLauncher.launch("FitLog记录-${LocalDate.now()}.csv") }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
                        Text("导出表格 CSV", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { showQuickBackupList = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("管理备份包 / 恢复自动安全快照 ›", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Text("点「管理备份包」可找回恢复前的自动安全快照", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
        }

        if (settingsSection == "health") {
        // Health Connect card
        if (PluginRegistry.isEnabled(settings, "health_connect")) item {
            SectionCard {
                val available = app.healthHelper.isAvailable()
                SectionTitle("多品牌健康与手表联动（Health Connect）", subtitle = "支持三星/小米/华为/Garmin 等多品牌路径与全品牌传感器兜底") {
                    TagPill(if (!available) "HC不可用" else "已授权 ${grantedSet.size}/${app.healthHelper.allPermissions.size}", bg = if (available && grantedSet.size >= app.healthHelper.allPermissions.size) LocalFitPalette.current.accentSoft else MaterialTheme.colorScheme.surfaceVariant, fg = if (available && grantedSet.size >= app.healthHelper.allPermissions.size) LocalFitPalette.current.accentSoftText else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val hp = settings.healthProviderPref
                val guideText = when (hp) {
                   "samsung" -> "三星健康链路：三星健康 App → 设置 → Health Connect → 开启同步（手表 Galaxy Watch 数据先入三星健康再入 FitLog）。"
                   "xiaomi" -> "小米/红米链路：HyperOS 新版「小米运动健康」已支持写入 Health Connect（App 设置里开启数据共享，或在系统 Health Connect → 数据共享里允许小米运动健康写入）。部分旧机型国内版尚未开放，可用下方手动步数兜底。"
                   "huawei" -> "华为运动健康说明：国内版华为运动健康通常不走安卓 Health Connect 通道（鸿蒙私有链路）。建议在「手动步数」里记录每日步数与活动热量，体测体重可直接记进「身体数据与体测」。"
                   "garmin" -> "Garmin 链路：Garmin Connect → 设置 → 已连接的应用 → Health Connect → 授权写入步数/活动消耗/睡眠/体重，FitLog 即可从 Health Connect 读取。"
                   "manual" -> "纯手动模式：不依赖手表或 Health Connect，每天点「手动记今日步数/消耗」填入手机计步或估算值即可参与热量目标计算。"
                    else -> "通用 Health Connect 中枢：三星健康、小米运动健康（新版）、Garmin、华为部分海外版等只要写入系统 Health Connect，授权后就能同步；也可随时手动填步数。"
                }
                Text(guideText, fontSize = 11.5.sp, lineHeight = 17.sp, color = LocalFitPalette.current.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text("我的健康/穿戴来源：", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = LocalFitPalette.current.onSurface)
                HorizontalChipRow {
                    listOf("auto" to "自动/通用", "samsung" to "三星", "xiaomi" to "小米", "huawei" to "华为", "garmin" to "Garmin", "manual" to "纯手动").forEach { (k, lbl) ->
                        ChoiceChipSimple(lbl, hp == k, { repo.updateSettings { it.copy(healthProviderPref = k) } })
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TonalButton(onClick = { refreshTick++; onRequestHcPermissions() }, modifier = Modifier.weight(1f)) { Text("授权权限", fontSize = 12.sp) }
                    TonalButton(onClick = { onSyncHealth() }, enabled = !healthSyncing, modifier = Modifier.weight(1f)) { Text(if (healthSyncing) "同步中" else "同步今日", fontSize = 12.sp) }
                }
                Spacer(Modifier.height(10.dp))
                // Brand-agnostic hardware pedometer (works without GMS/Health Connect on Huawei/Xiaomi/OPPO/vivo/Samsung)
                val sensorSteps by app.stepSensor.todaySteps.collectAsState()
                val stepLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) {
                        app.stepSensor.start()
                        toast("已开启本机计步传感器（无需手表与健康服务）")
                    } else toast("未授予「身体活动」权限，仍可在饮食页手动记步数")
                }
                Surface(color = LocalFitPalette.current.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("本机硬件计步传感器（全品牌手机通用）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface)
                                Text(
                                    if (sensorSteps != null) "今日传感器累计：$sensorSteps 步（已自动参与饮食页步数与热量目标）"
                                    else if (!app.stepSensor.hasHardwareSensor) "本机未检测到计步硬件传感器，可手动记步数"
                                    else "未开启 · 不依赖三星健康/谷歌服务，华为/小米无 GMS 也可用",
                                    fontSize = 11.sp, color = LocalFitPalette.current.onSurfaceVariant, lineHeight = 16.sp
                                )
                            }
                            TonalButton(onClick = {
                                if (app.stepSensor.hasPermission()) {
                                    app.stepSensor.start()
                                    toast("已开启本机计步传感器，走动后自动更新")
                                } else if (android.os.Build.VERSION.SDK_INT >= 29) {
                                    stepLauncher.launch(android.Manifest.permission.ACTIVITY_RECOGNITION)
                                }
                            }) { Text(if (sensorSteps != null || app.stepSensor.hasPermission()) "开启" else "授权开启", fontSize = 11.5.sp) }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("多品牌手表说明：① 三星 Galaxy Watch、谷歌 Pixel Watch、TicWatch 等 Wear OS 手表配对手机后自动镜像倒计时卡片（同步走秒、延长手表亮屏时长），并可在手表上点「+15s / +30s / 跳过」直接控制本机计时；② 华为手表（华为运动健康）、小米手表/手环（小米运动健康）、华米 Amazfit（Zepp）在配套 App 开启「消息通知推送」并允许 FitLog 通知后，即可在手腕接收组间结束震动提醒与训练完成通知（非 Wear OS 手表是否支持通知按钮取决于各品牌系统）；③ Garmin 手表步数/消耗/心率写入 Health Connect 后自动同步活动目标，训练结束自动回填本课平均心率。原生手表独立表盘 App（Wear OS/watchOS/Garmin）为后续扩展项。", fontSize = 11.sp, color = LocalFitPalette.current.onSurfaceVariant, lineHeight = 17.sp)

                Spacer(Modifier.height(6.dp))
                TonalButton(
                    onClick = {
                        refreshTick++
                        if (!app.healthHelper.openHealthConnectSettings()) {
                            toast("未能打开系统健康设置，请手动打开：设置 → 安全与隐私 → 健康连接 / 三星健康 → 设置 → Health Connect")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Health Connect 设置 / 授权管理 ›", fontSize = 12.sp) }
            }
        }
        }

        if (settingsSection == "training") {
        // Reminders card
        item {
            val rem = settings.reminders
            SectionCard {
                SectionTitle("作息提醒", subtitle = "开启后可同步到手表震动")
                SwitchRow("开启本地提醒总开关", "重启手机后自动恢复调度", rem.enabled) { newVal ->
                    val next = rem.copy(enabled = newVal)
                    repo.updateSettings { it.copy(reminders = next) }
                    ReminderScheduler.schedule(context, next)
                    toast(if (newVal) "提醒已开启，到点通知栏和手表会提醒你" else "提醒已关闭")
                }
                if (rem.enabled) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))
                    ReminderTimeRow("起床补水提醒", rem.wakeWater, rem.wakeWaterTime, {
                        val next = rem.copy(wakeWater = !rem.wakeWater)
                        repo.updateSettings { it.copy(reminders = next) }
                        ReminderScheduler.schedule(context, next)
                    }, toast) { t ->
                        if (!ReminderScheduler.isValidHm(t)) { toast("时间格式须为 HH:mm（如 07:30）"); return@ReminderTimeRow }
                        val next = rem.copy(wakeWaterTime = t.trim())
                        repo.updateSettings { it.copy(reminders = next) }
                        ReminderScheduler.schedule(context, next)
                    }
                    ReminderTimeRow("练前加餐提醒", rem.preWorkoutMeal, rem.preWorkoutMealTime, {
                        val next = rem.copy(preWorkoutMeal = !rem.preWorkoutMeal)
                        repo.updateSettings { it.copy(reminders = next) }
                        ReminderScheduler.schedule(context, next)
                    }, toast) { t ->
                        if (!ReminderScheduler.isValidHm(t)) { toast("时间格式须为 HH:mm（如 15:30）"); return@ReminderTimeRow }
                        val next = rem.copy(preWorkoutMealTime = t.trim())
                        repo.updateSettings { it.copy(reminders = next) }
                        ReminderScheduler.schedule(context, next)
                    }
                    ReminderTimeRow("晚间蛋白饮水检查", rem.eveningProtein, rem.eveningProteinTime, {
                        val next = rem.copy(eveningProtein = !rem.eveningProtein)
                        repo.updateSettings { it.copy(reminders = next) }
                        ReminderScheduler.schedule(context, next)
                    }, toast) { t ->
                        if (!ReminderScheduler.isValidHm(t)) { toast("时间格式须为 HH:mm（如 20:30）"); return@ReminderTimeRow }
                        val next = rem.copy(eveningProteinTime = t.trim())
                        repo.updateSettings { it.copy(reminders = next) }
                        ReminderScheduler.schedule(context, next)
                    }
                }
            }
        }
        }

        if (settingsSection == "plugins") {
        // Plugin Module Center (Stage-1 plugin architecture live toggle)
        item {
            SectionCard {
                var showPluginAbout by remember { mutableStateOf(false) }
    var confirmClearCoachHistory by remember { mutableStateOf(false) }
                SectionTitle("功能模块与插件", subtitle = "按需开关，界面更清爽") {
                    TextButton(onClick = { showPluginAbout = true }, contentPadding = PaddingValues(horizontal = 2.dp)) {
                        Text("关于扩展", fontSize = 11.5.sp, color = LocalFitPalette.current.accentSoftText)
                    }
                }
                val modules = remember { PluginRegistry.toggleableModules() }
                modules.forEachIndexed { idx, mf ->
                    val enabled = PluginRegistry.isEnabled(settings, mf.id)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(mf.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = LocalFitPalette.current.onSurface)
                            val shortSummary = when (mf.id) {
                               "nutrition" -> "热量环与营养配比"
                               "body" -> "指标曲线与体态照"
                               "supplements" -> "饮食页肌酸开关"
                               "tools" -> "1RM 与挂片计算"
                               "health_connect" -> "手表数据同步"
                                else -> mf.summary.take(12)
                            }
                            Text(shortSummary, fontSize = 11.5.sp, color = LocalFitPalette.current.onSurfaceVariant, maxLines = 1)
                        }
                        Switch(
                            checked = enabled, onCheckedChange = { on ->
                                repo.setPluginEnabled(mf.id, on)
                                if (mf.id == "health_connect" && !on) {
                                    repo.updateSettings { st -> st.copy(autoReadHealthConnect = false, autoWriteHealthConnect = false) }
                                }
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = LocalFitPalette.current.buttonBg, checkedThumbColor = LocalFitPalette.current.buttonText)
                        )
                    }
                    if (idx < modules.lastIndex) HorizontalDivider(color = LocalFitPalette.current.outline.copy(alpha = 0.45f), thickness = 0.5.dp)
                }

                HorizontalDivider(color = LocalFitPalette.current.outline.copy(alpha = 0.45f), thickness = 0.5.dp, modifier = Modifier.padding(vertical = 6.dp))
                if (PluginRegistry.isEnabled(settings, "health_connect")) {
                    SwitchRow("自动读取健康数据", "回到 App 时自动同步步数与活动", settings.autoReadHealthConnect) { repo.updateSettings { it.copy(autoReadHealthConnect = !it.autoReadHealthConnect) } }
                    SwitchRow("自动写入训练到健康", "归档训练自动写入 Health Connect（再由各品牌 App 同步）", settings.autoWriteHealthConnect) { repo.updateSettings { it.copy(autoWriteHealthConnect = !it.autoWriteHealthConnect) } }
                }

                HorizontalDivider(color = LocalFitPalette.current.outline.copy(alpha = 0.45f), thickness = 0.5.dp, modifier = Modifier.padding(vertical = 6.dp))
                Text("触感震动与提示音", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = LocalFitPalette.current.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                SwitchRow("震动触感反馈", "勾组、喝水、记餐、打卡时轻震（健身房静音不扰人）", settings.hapticFeedback) { newVal ->
                    repo.updateSettings { it.copy(hapticFeedback = newVal) }
                    com.personal.fitlog.ui.common.FeedbackFx.tick(context, newVal)
                }
                SwitchRow("完成提示音", "训练完成归档时的清脆双音提示（组间铃声单独由系统管理）", settings.soundFeedback) { newVal ->
                    repo.updateSettings { it.copy(soundFeedback = newVal) }
                    if (newVal) com.personal.fitlog.ui.common.FeedbackFx.success(context, false, true)
                }

                HorizontalDivider(color = LocalFitPalette.current.outline.copy(alpha = 0.45f), thickness = 0.5.dp, modifier = Modifier.padding(vertical = 6.dp))
                Text("AI 私教快捷入口与会话记录", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = LocalFitPalette.current.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                SwitchRow("显示 AI 私教悬浮小把手", "贴在屏幕左边缘的小图标（可上下拖动、只占极小一条），点一下在当前页上方唤出私教浮窗；收起后对话不丢", settings.coachBubbleEnabled) { newVal ->
                    repo.updateSettings { it.copy(coachBubbleEnabled = newVal) }
                }
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("本机 AI 私教会话记录", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = LocalFitPalette.current.onSurface)
                        Text("对话自动保存在本机（最多 20 段），在私教页点「历史对话」可查看恢复", fontSize = 11.sp, color = LocalFitPalette.current.onSurfaceVariant, lineHeight = 15.sp)
                    }
                    TextButton(onClick = { confirmClearCoachHistory = true }) { Text("清空", color = FitRed, fontSize = 12.sp) }
                }

                if (confirmClearCoachHistory) {
                    AlertDialog(
                        onDismissRequest = { confirmClearCoachHistory = false },
                        title = { Text("清空本机 AI 私教会话记录？", fontWeight = FontWeight.Bold) },
                        text = { Text("只删除保存的聊天对话，不影响你的训练日模板、历史训练、体测或饮食记录。") },
                        confirmButton = {
                            Button(onClick = {
                                app.coachHistory.clearAll()
                                confirmClearCoachHistory = false
                                toast("已清空本机 AI 私教会话记录")
                            }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("确认清空") }
                        },
                        dismissButton = { TextButton(onClick = { confirmClearCoachHistory = false }) { Text("取消") } }
                    )
                }

                if (showPluginAbout) {
                    AlertDialog(
                        onDismissRequest = { showPluginAbout = false },
                        shape = RoundedCornerShape(24.dp),
                        title = { Text("插件化架构说明", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
                        text = {
                            Text(
                               "当前版本已上线完整的「声明式沙箱」插件市场（插件市场入口或本页上方「插件市场」即可进入）：\n\n1. 六类插件真实可用：计算工具（进工具箱实时算）、训练课表包（进训练日）、饮食搭配包（进常吃搭配）、海报皮肤（进海报配色）、应用皮肤主题包（进主题皮肤选择）、AI 分析风格（进识菜面板）；\n2. 安装方式：内置 40 个官方离线插件直接装、SAF 导入 .json 插件文件与朋友互传、自定义 https:// 插件源在线拉取；\n3. 安全底线：插件只是纯数据声明（公式、模板、色板、提示词），不下载执行任何代码，读不到你的 API Key，也不会改动你的历史训练记录；AI 风格提示词末尾始终由宿主追加营养安全底线。",
                                fontSize = 12.5.sp, lineHeight = 19.sp, modifier = Modifier.verticalScroll(rememberScrollState())
                            )
                        },
                        confirmButton = { Button(onClick = { showPluginAbout = false; onOpenMarket() }) { Text("去插件市场") } },
                        dismissButton = { TonalButton(onClick = { showPluginAbout = false }) { Text("知道了") } }
                    )
                }
            }
        }
        }

        if (settingsSection == "training") {
        // Goals & 1RM tools
        item {
            SectionCard {
                SectionTitle("每日营养目标", subtitle = "训练日 ${settings.trainDayTargetKcal}kcal / 蛋白${settings.trainDayProteinG}g，休息日 ${settings.restDayTargetKcal}kcal / 蛋白${settings.restDayProteinG}g") {
                    TextButton(onClick = { showGoals = true }) { Text("修改", fontSize = 12.sp) }
                }
            }
        }
        }

        if (settingsSection == "ai") {
        item(key = "ai_profile_card") {
            SectionCard(contentPadding = PaddingValues(14.dp)) {
                SectionTitle("AI 个人画像（AI 回答会明确引用）")
                Text(
                    if (settingsAssessmentDone) assessmentSummaryText(state.userProfile) else "还没有完成 AI 个人评估。完成 2 分钟问卷后，AI 私教会按你的目标/经验/场地/伤病/饮食偏好/作息节律给建议。",
                    fontSize = 11.5.sp, color = LocalFitPalette.current.onSurfaceVariant, lineHeight = 17.sp
                )
                Spacer(Modifier.height(8.dp))
                TonalButton(onClick = onOpenAssessment, modifier = Modifier.fillMaxWidth().height(44.dp), containerColor = LocalFitPalette.current.accentSoft, contentColor = LocalFitPalette.current.accentSoftText) {
                    Text(if (settingsAssessmentDone) "更新 AI 个人评估 ›" else "开始 AI 个人评估 ›", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        // AI Settings card
        item {
            SectionCard {
                SectionTitle("AI 识菜与模型接口配置", subtitle = if (settings.visionChannel == "dedicated") "看图使用专用视觉接口，主模型独立配置" else "当前看图复用主模型接口、模型名与 Key") {
                    TagPill(when (settings.foodRecogMode) {
                       "vision_llm" -> "AI 看图"
                       "text_llm" -> "文字描述"
                        else -> "百度识菜"
                    }, bg = LocalFitPalette.current.accentSoft, fg = LocalFitPalette.current.accentSoftText)
                }
                Text(
                    if (settings.aiTrialMode) "公共额度试用中：约剩 ¥${com.personal.fitlog.core.Engine.formatNum(settings.aiTrialRemainingFen.coerceAtLeast(0.0), 2)}（AI 私教 + 识菜共用，默认开启）· 模型 deepseek-flash · 无需自己的 Key"
                    else "主模型(${settings.aiModel.ifBlank { "未命名" }})：${if (settings.aiKey.isBlank()) "未填Key" else "已配Key"} · 百度：${if (settings.baiduApiKey.isNotBlank()) "已填" else "未填"} · 看图(${if (settings.visionChannel == "dedicated") "专用视觉" else "主模型"})：${if (if (settings.visionChannel == "dedicated") settings.aiVisionKey.isNotBlank() else settings.aiKey.isNotBlank()) "可用" else "未配"}",
                    fontSize = 11.5.sp, lineHeight = 17.sp, color = if (settings.aiTrialMode) LocalFitPalette.current.accentSoftText else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2
                )
                Spacer(Modifier.height(8.dp))
                PrimaryButton(onClick = { showAiConfig = true }, modifier = Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(12.dp)) {
                    Text("配置识菜与 AI 接口", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        }

        if (settingsSection == "data") {
        // Maintenance & About
        item {
            SectionCard {
                SectionTitle("数据与分享维护")
                TextButton(onClick = { showRestoreDefaultConfirm = true }) {
                    Text("恢复默认训练日模板（保留自建课表）", fontSize = 12.sp, color = LocalFitPalette.current.onSurface)
                }
                TextButton(onClick = { showCleanSwitchConfirm = true }) {
                    Text(if (state.seededBaseline) "清空全部个人数据与 Key → 转为纯净模式" else "清空全部记录并重置（重新进入新手设置）", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp)
                }
                if (state.seededBaseline && com.personal.fitlog.BuildConfig.APP_EDITION == "owner") {
                    TextButton(onClick = { showResetConfirm = true }) {
                        Text("恢复本人专属初始基线（初始体测与种子课表）", color = FitRed, fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            SectionCard {
                Text("FitLog v${com.personal.fitlog.BuildConfig.VERSION_NAME}", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                Text("纯原生 Kotlin + Jetpack Compose · 记录默认保存在本机", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { showNotices = true }, contentPadding = PaddingValues(0.dp)) {
                    Text("开源与第三方版权说明", fontSize = 12.sp, color = LocalFitPalette.current.accentSoftText)
                }
                val updateApp = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.personal.fitlog.FitApplication
                TextButton(
                    onClick = { updateApp.updateManager.checkForUpdate(manual = true) },
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text("检查更新", fontSize = 12.sp, color = LocalFitPalette.current.accentSoftText)
                }
            }
        }
        }
    }
        }
    } else {
        SettingsHubView(
            state = state,
            onEditProfile = { showProfileEdit = true },
            onPickAvatar = avatarPicker,
            onOpenSettingsCenter = onOpenSettingsCenter,
            onOpenBody = onOpenBody, onOpenToolbox = onOpenToolbox, onOpenMarket = onOpenMarket,
            onOpenAiCoach = onOpenAiCoach, onOpenAcademy = onOpenAcademy,
            onOpenAiConfig = { showAiConfig = true },
            onOpenAssessment = onOpenAssessment,
            onOpenAiMemory = onOpenAiMemory,
            onOpenAiHub = onOpenAiHub,
            onOpenOnboarding = onOpenOnboarding,
            onOpenFeedback = { showFeedback = true },
            onOpenPlugin = onOpenPlugin,
            onUninstallRequest = { pendingUninstallPlugin = it }
        )
    }

    if (showProfileEdit) {
        ProfileEditDialog(
            state = state,
            onDismiss = { showProfileEdit = false },
            onOpenAssessment = { showProfileEdit = false; onOpenAssessment() },
            onSave = { updated ->
                repo.updateProfile { cur -> updated.copy(avatarPhotoName = cur.avatarPhotoName) }
                showProfileEdit = false
                toast("基本资料已更新；节律/训练与饮食画像请在「AI 个人评估」中修改")
            }
        )
    }

    if (showAiConfig) {
        AiConfigDialogV2(settings, onDismiss = { showAiConfig = false }, onSave = { updated ->
            repo.updateSettings { updated }
            showAiConfig = false
            toast("AI 与识菜配置已保存，立即生效！")
        })
    }

    pendingUninstallPlugin?.let { p ->
        AlertDialog(
            onDismissRequest = { pendingUninstallPlugin = null },
            title = { Text("卸载「${p.name}」？", fontWeight = FontWeight.Bold) },
            text = { Text("卸载后该插件的独立界面与入口会移除；训练、饮食、经期等已保存的本机数据不会被删除，之后可在插件市场重新安装。", fontSize = 12.5.sp, lineHeight = 18.sp) },
            confirmButton = {
                Button(onClick = {
                    val ok = repo.uninstallPluginPackage(p.id)
                    toast(if (ok) "已卸载「${p.name}」" else "卸载失败，请稍后重试")
                    pendingUninstallPlugin = null
                }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("确认卸载") }
            },
            dismissButton = { TextButton(onClick = { pendingUninstallPlugin = null }) { Text("取消") } }
        )
    }

    if (showFeedback) {
        FeedbackDialog(
            state = state,
            app = app,
            appVersion = com.personal.fitlog.BuildConfig.VERSION_NAME,
            onDismiss = { showFeedback = false },
            toast = toast
        )
    }

    if (showGoals) {
        GoalsDialog(state, settings, onDismiss = { showGoals = false }, onSave = { tk, rk, tp, rp, def, wt, wct ->
            val rawTk = tk; val rawRk = rk; val rawDef = def
            val ctk = tk.coerceIn(1200, 3500)
            val crk = rk.coerceIn(1200, 3500)
            val ctp = tp.coerceIn(40, 300)
            val crp = rp.coerceIn(40, 300)
            val cdef = def.coerceIn(0, 500)
            val cwt = wt.coerceIn(1000, 6000)
            val cwct = wct.coerceIn(1000, 6000)
            repo.updateSettings { it.copy(trainDayTargetKcal = ctk, restDayTargetKcal = crk, trainDayProteinG = ctp, restDayProteinG = crp, dailyDeficitKcal = cdef, waterTargetMl = cwt, waterCreatineTargetMl = cwct) }
            showGoals = false
            if (ctk != rawTk || crk != rawRk || cdef != rawDef) toast("部分数值超出安全区间，已自动调整到安全范围（热量 1200~3500、缺口 0~500）")
            else toast("营养目标已更新（热量目标仍会自动保底不低于你的 BMR）")
        })
    }

    if (showQuickBackupList) {
        var publicItems by remember { mutableStateOf<List<Pair<String, android.net.Uri>>>(emptyList()) }
        var safetyFiles by remember { mutableStateOf<List<java.io.File>>(emptyList()) }
        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) {
                publicItems = BackupManager.listPublicBackups(context)
                safetyFiles = BackupManager.listSafetyBackups(context)
            }
        }
        AlertDialog(
            onDismissRequest = { showQuickBackupList = false },
            title = { Text("备份包与安全快照", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Button(
                        onClick = {
                            showQuickBackupList = false
                            openBackupLauncher.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = LocalFitPalette.current.buttonBg, contentColor = LocalFitPalette.current.buttonText)
                    ) { Text(" 从文件管理器选择 ZIP（重装/换机必用）", fontSize = 12.sp) }
                    Text("小提示：在系统文件选择器里点左上角「☰ 菜单 → 下载/Download → FitLog」即可看到所有 zip 备份包（不受卸载重装归属影响）。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 15.sp, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("下载/FitLog 中属于本 App 的备份包（${publicItems.size}）", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    if (publicItems.isEmpty()) {
                        Text("列表为空不影响恢复——直接用上方按钮进 Download/FitLog 手动选 zip 即可。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        publicItems.forEach { (name, uri) ->
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable {
                                    showQuickBackupList = false
                                    scope.launch {
                                        val bf = withContext(Dispatchers.IO) { runCatching { BackupManager.cacheUriToFile(context, uri) }.getOrNull() }
                                        if (bf != null && bf.exists()) {
                                            pendingRestoreFile = bf
                                            pendingRestoreName = name
                                        } else toast("读取该备份包失败（可能被移动或权限受限），请改用上方文件管理器选择")
                                    }
                                },
                                color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(name, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(11.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(" 覆盖/合并前的自动安全快照（${safetyFiles.size}）", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText)
                    if (safetyFiles.isEmpty()) {
                        Text("每次恢复前都会自动保存一份旧数据快照到这里，万一恢复错包可在这里一键救回。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        safetyFiles.forEach { f ->
                            val sdf = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.getDefault())
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable {
                                    showQuickBackupList = false
                                    scope.launch {
                                        if (f.exists() && f.length() > 0L) {
                                            pendingRestoreFile = f
                                            pendingRestoreName = "安全快照-${sdf.format(java.util.Date(f.lastModified()))}.zip"
                                        } else toast("读取安全快照失败")
                                    }
                                },
                                color = LocalFitPalette.current.accentSoft, shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("恢复 ${sdf.format(java.util.Date(f.lastModified()))} 的快照", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText)
                                    Text("${f.length() / 1024}KB", fontSize = 11.5.sp, color = LocalFitPalette.current.accentSoftText)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showQuickBackupList = false }) { Text("关闭") } }
        )
    }

    // Restore mode chooser (Overwrite vs Merge) — sets backupBusy before closing dialog so modal lock engages immediately
    pendingRestoreFile?.let { fileObj ->
        val fToUse = fileObj
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { if (!backupBusy) pendingRestoreFile = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.9f),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("选择恢复方式", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text("已读取：$pendingRestoreName（约 ${fToUse.length() / 1024} KB）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    Spacer(Modifier.height(14.dp))

                    Surface(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(enabled = !backupBusy) {
                            backupBusy = true
                            pendingRestoreFile = null
                            scope.launch {
                                val msg = withContext(Dispatchers.IO) { BackupManager.restoreFromFile(context, fToUse, repo, merge = true) }
                                toast(msg.getOrElse { "合并失败：${it.message}" })
                                backupBusy = false
                            }
                        },
                        color = LocalFitPalette.current.accentSoft,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(15.dp)) {
                            Text("智能合并（推荐）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = LocalFitPalette.current.accentSoftText)
                            Spacer(Modifier.height(4.dp))
                            Text("保留当前手机数据，把备份内容去重合并进来；本机已填的 API Key 不受影响。合并可能带入对方插件（完成后提示数量）。", fontSize = 11.5.sp, color = LocalFitPalette.current.onSurfaceVariant, lineHeight = 17.sp)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(enabled = !backupBusy) {
                            backupBusy = true
                            pendingRestoreFile = null
                            scope.launch {
                                val msg = withContext(Dispatchers.IO) { BackupManager.restoreFromFile(context, fToUse, repo, merge = false) }
                                toast(msg.getOrElse { "恢复失败：${it.message}" })
                                backupBusy = false
                            }
                        },
                        color = LocalFitPalette.current.surfaceAlt,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(15.dp)) {
                            Text("覆盖恢复", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = FitRed)
                            Spacer(Modifier.height(4.dp))
                            Text("用备份完整替换当前全部记录（用于换新手机）。执行前会先自动原子写入安全快照，写快照失败会中止恢复以保护当前数据。", fontSize = 11.5.sp, color = LocalFitPalette.current.onSurfaceVariant, lineHeight = 17.sp)
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    TonalButton(onClick = { pendingRestoreFile = null }, enabled = !backupBusy, modifier = Modifier.fillMaxWidth()) {
                        Text("取消", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }

    if (showCleanSwitchConfirm) {
        AlertDialog(
            onDismissRequest = { showCleanSwitchConfirm = false },
            title = { Text("转为纯净全新模式？") },
            text = { Text("会彻底删除本机所有体测、训练历史、打卡、体态照片、备份快照、缓存 Token 及 API Key（不可撤销，建议先一键备份！），并立即弹出欢迎设置向导，让接手的朋友填自己的资料，完全看不到你的任何信息。") },
            confirmButton = {
                Button(onClick = { repo.resetAllToCleanSeed(); showCleanSwitchConfirm = false; toast("已切换为全新纯净模式，将显示欢迎向导") }, colors = ButtonDefaults.buttonColors(containerColor = FitAmber)) { Text("确认清空转为全新") }
            },
            dismissButton = { TextButton(onClick = { showCleanSwitchConfirm = false }) { Text("取消") } }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("恢复本人专属初始基线？", color = FitRed) },
            text = { Text("会清空当前记录并恢复你的专属初始体测基线、初始训练记录与专属课表。建议先做一次一键备份！") },
            confirmButton = {
                Button(onClick = { repo.resetAllToPersonalSeed(); showResetConfirm = false; toast("已恢复个人专属初始基线") }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("确认恢复") }
            },
            dismissButton = { TextButton(onClick = { showResetConfirm = false }) { Text("取消") } }
        )
    }

    if (backupBusy) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = {},
            properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
        ) {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth(0.85f)) {
                Row(modifier = Modifier.padding(22.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(30.dp), color = LocalFitPalette.current.accent)
                    Spacer(Modifier.width(14.dp))
                    Text("正在安全处理备份 / 恢复…\n完成前已锁定操作，防止新旧数据交错覆盖", fontSize = 13.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }

    if (showRestoreDefaultConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreDefaultConfirm = false },
            title = { Text("恢复默认训练日模板？", fontSize = 16.sp) },
            text = { Text("将把内置课表恢复为出厂版本（你对内置默认课表做过的名称/动作/重量修改会被重置为出厂内容）。\n\n你自建的训练日模板（无论在 P1/P2 还是自定义分组）和插件导入的课表都会完整保留，历史训练记录也不受影响。") },
            confirmButton = {
                PrimaryButton(onClick = { repo.restoreDefaultPlans(); showRestoreDefaultConfirm = false; toast("已恢复默认训练日模板（你的自建课表已完整保留）") }, shape = RoundedCornerShape(12.dp)) { Text("确认恢复内置模板") }
            },
            dismissButton = { TextButton(onClick = { showRestoreDefaultConfirm = false }) { Text("取消") } }
        )
    }

    if (showNotices) {
        val text = remember { runCatching { context.assets.open("THIRD_PARTY_NOTICES.txt").bufferedReader().use { it.readText() } }.getOrDefault("无") }
        AlertDialog(
            onDismissRequest = { showNotices = false },
            title = { Text("版权与开源许可说明", fontWeight = FontWeight.ExtraBold) },
            text = { Text(text, fontSize = 11.5.sp, lineHeight = 18.sp, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { showNotices = false }) { Text("知道了") } }
        )
    }
}

@Composable
private fun ReminderTimeRow(title: String, enabled: Boolean, time: String, onToggle: () -> Unit, toast: (String) -> Unit, onTimeChange: (String) -> Unit) {
    var editMode by remember { mutableStateOf(false) }
    var timeStr by remember(time) { mutableStateOf(time) }
    val fr = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(editMode) { if (editMode) runCatching { fr.requestFocus() } }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        if (editMode) {
            SoftTextField(value = timeStr, onValueChange = { timeStr = it }, singleLine = true, placeholder = { Text("HH:mm", fontSize = 11.sp) }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.width(92.dp).focusRequester(fr))
            TextButton(onClick = { if (ReminderScheduler.isValidHm(timeStr)) { onTimeChange(timeStr); editMode = false } else toast("请输入有效时间 HH:mm（00:00~23:59）") }) { Text("好", fontSize = 11.sp) }
        } else {
            TextButton(onClick = { editMode = true }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("$time ✎", fontSize = 12.sp) }
        }
        Switch(checked = enabled, onCheckedChange = { onToggle() }, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = LocalFitPalette.current.onSurface)
            if (subtitle.isNotBlank()) Text(subtitle, fontSize = 11.5.sp, color = LocalFitPalette.current.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = LocalFitPalette.current.buttonBg, checkedThumbColor = LocalFitPalette.current.buttonText)
        )
    }
}

@Composable
fun ProfileEditDialog(state: AppState, onDismiss: () -> Unit, onOpenAssessment: () -> Unit = {}, onSave: (UserProfile) -> Unit) {
    var nick by remember { mutableStateOf(state.userProfile.nickname) }
    var height by remember { mutableStateOf(state.userProfile.heightCm.toInt().toString()) }
    var age by remember { mutableStateOf(state.userProfile.age.toString()) }
    var gender by remember { mutableStateOf(state.userProfile.gender) }
    var bio by remember { mutableStateOf(state.userProfile.bioGoal) }
    var err by remember { mutableStateOf("") }
    val p = state.userProfile

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        title = { Text("编辑个人资料", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("基础身份信息（用于首页问候与热量估算）", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = LocalFitPalette.current.accentSoftText)
                Spacer(Modifier.height(6.dp))
                SoftTextField(value = nick, onValueChange = { nick = it.take(20) }, label = { Text("昵称（首页问候）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftTextField(value = height, onValueChange = { height = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("身高 cm") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    SoftTextField(value = age, onValueChange = { age = it.filter { c -> c.isDigit() } }, label = { Text("年龄") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                HorizontalChipRow {
                    ChoiceChipSimple("男", gender == "male", { gender = "male" })
                    ChoiceChipSimple("女", gender == "female", { gender = "female" })
                }
                Spacer(Modifier.height(8.dp))
                SoftTextField(value = bio, onValueChange = { bio = it.take(80) }, label = { Text("个人目标简述（首页展示；详细目标在 AI 个人评估）") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(10.dp))
                Text("AI 个人评估（只读摘要）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText)
                Spacer(Modifier.height(4.dp))
                Surface(color = LocalFitPalette.current.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (p.assessmentDone) assessmentSummaryText(p)
                            else "尚未完成 AI 个人评估。目标类型、训练经验、每周天数、场地、伤病、饮食偏好、作息与餐次节律统一在这里维护。",
                            fontSize = 11.5.sp, color = LocalFitPalette.current.onSurface, lineHeight = 16.sp
                        )
                        if (p.dailyActivity.isNotBlank() || p.sleepQuality.isNotBlank() || p.dietContext.isNotBlank()) {
                            Text(
                                listOfNotNull(
                                    p.dailyActivity.takeIf { it.isNotBlank() }?.let { "活动：$it" },
                                    p.sleepQuality.takeIf { it.isNotBlank() }?.let { "睡眠：$it" },
                                    p.dietContext.takeIf { it.isNotBlank() }?.let { "饮食场景：$it" }
                                ).joinToString(" · "),
                                fontSize = 11.5.sp, color = LocalFitPalette.current.onSurfaceVariant, lineHeight = 15.sp
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("为避免重复填写：作息/餐次、训练目标与经验、场地、伤病、饮食偏好、日常活动量等统一在「AI 个人评估」维护，这里仅展示摘要。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 15.sp)
                Spacer(Modifier.height(6.dp))
                TonalButton(onClick = onOpenAssessment, modifier = Modifier.fillMaxWidth().height(42.dp), containerColor = LocalFitPalette.current.accentSoft, contentColor = LocalFitPalette.current.accentSoftText) {
                    Text(if (p.assessmentDone) "去 AI 个人评估修改画像与节律 ›" else "去完成 AI 个人评估 ›", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                if (err.isNotBlank()) Text(err, color = FitRed, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = {
            Button(onClick = {
                val h = height.toDoubleOrNull()
                val a = age.toIntOrNull()
                if (h == null || !h.isFinite() || h !in 120.0..230.0) { err = "身高请填写 120~230 cm"; return@Button }
                if (a == null || a !in 12..100) { err = "年龄请填写 12~100 岁"; return@Button }
                onSave(p.copy(
                    nickname = nick.trim().ifBlank { "朋友" },
                    heightCm = h, age = a, gender = gender,
                    bioGoal = bio.trim().ifBlank { "科学增肌 · 健康减脂" }
                ))
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun AiConfigDialogV2(initial: com.personal.fitlog.model.AppSettings, onDismiss: () -> Unit, onSave: (com.personal.fitlog.model.AppSettings) -> Unit) {
    var mode by remember { mutableStateOf(initial.foodRecogMode) }

    // Text LLM
    var url by remember { mutableStateOf(initial.aiUrl) }
    var model by remember { mutableStateOf(initial.aiModel) }
    var key by remember { mutableStateOf(initial.aiKey) }

    // Vision LLM
    var vUrl by remember { mutableStateOf(initial.aiVisionUrl) }
    var vModel by remember { mutableStateOf(initial.aiVisionModel) }
    var vKey by remember { mutableStateOf(initial.aiVisionKey) }
    var vTip by remember { mutableStateOf("") }
    var vChannel by remember { mutableStateOf(initial.visionChannel) }

    // Baidu dish
    var bKey by remember { mutableStateOf(initial.baiduApiKey) }
    var bSecret by remember { mutableStateOf(initial.baiduSecretKey) }
    var showKeys by remember { mutableStateOf(false) }
    var trialMode by remember { mutableStateOf(initial.aiTrialMode) }
    var proactiveCards by remember { mutableStateOf(initial.aiProactiveCardsEnabled) }
    // V2.14.0: own-key usage / cost estimator + optional DeepSeek balance lookup
    val usageScope = rememberCoroutineScope()
    var inPrice by remember { mutableStateOf(if (initial.aiPriceInputYuanPerM > 0.0) initial.aiPriceInputYuanPerM.toString() else "") }
    var outPrice by remember { mutableStateOf(if (initial.aiPriceOutputYuanPerM > 0.0) initial.aiPriceOutputYuanPerM.toString() else "") }
    var balanceYuan by remember { mutableStateOf(initial.aiOwnBalanceYuan) }
    var balanceCur by remember { mutableStateOf(initial.aiOwnBalanceCurrency) }
    var balanceAt by remember { mutableStateOf(initial.aiOwnBalanceAtMs) }
    var balanceErr by remember { mutableStateOf("") }
    var balanceQuerying by remember { mutableStateOf(false) }

    SafeFormDialog(
        title = "AI 与拍照识菜配置",
        onDismiss = onDismiss,
        confirmText = "保存全部配置",
        dismissText = "取消",
        onConfirm = {
            onSave(initial.copy(
                foodRecogMode = mode, aiUrl = url.trim(), aiModel = model.trim(), aiKey = key.trim(),
                aiVisionUrl = vUrl.trim(), aiVisionModel = vModel.trim(), aiVisionKey = vKey.trim(), visionChannel = vChannel,
                baiduApiKey = bKey.trim(), baiduSecretKey = bSecret.trim(),
                aiTrialMode = trialMode,
                aiTrialExplicitOff = !trialMode,
                aiPriceInputYuanPerM = inPrice.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
                aiPriceOutputYuanPerM = outPrice.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
                aiOwnBalanceYuan = balanceYuan,
                aiOwnBalanceCurrency = balanceCur,
                aiOwnBalanceAtMs = balanceAt,
                aiProactiveCardsEnabled = proactiveCards
            ))
        }
    ) {
                // V2.5.0: public trial quota switch
                Surface(color = LocalFitPalette.current.accentSoft, shape = RoundedCornerShape(12.dp)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { trialMode = !trialMode }, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("0. 公共试用额度（默认开启 · ¥0.50 / 设备）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText)
                                Text("开启后 AI 私教、拍照识菜、文字营养分析都经作者服务器（ybxs887.cn）转发到 deepseek-flash（支持看图），不保存对话正文；每台设备 ¥0.50 由全部功能共用，用完可填写下方自己的 Key 并关闭本开关。默认开启，无需自己申请 Key；公共百度识菜如服务器开通则每设备最多 30 次，未开通/用完会自动用 AI 直接看图。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 15.sp)
                            }
                            Switch(checked = trialMode, onCheckedChange = { trialMode = it })
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            when {
                                initial.aiTrialRemainingFen <= 0.0001 -> "公共试用额度已用完：请填写下方自己的主模型 Key 并关闭本开关（或等下一版本预算刷新）"
                                else -> "当前剩余公共额度约 ¥" + com.personal.fitlog.core.Engine.formatNum(initial.aiTrialRemainingFen.coerceAtLeast(0.0), 2) + "（AI 私教 + 识菜共用）"
                            },
                            fontSize = 11.sp, fontWeight = FontWeight.Medium, color = LocalFitPalette.current.accentSoftText
                        )
                        if (initial.aiTrialBaiduRemaining >= 0) {
                            Text(
                               "公共百度识菜：剩 ${initial.aiTrialBaiduRemaining} / ${initial.aiTrialBaiduLimit} 次（每设备上限；用完自动用公共 AI 看图）",
                                fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                // V2.15.0: local proactive insight cards switch (offline rules, max 1 per page)
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("显示本地主动洞察卡（离线规则）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Text("首页 / 训练 / 饮食 / 汇报每页最多 1 张，带依据与「本地规则」标签，可收起或关闭；关闭后所有页面不再显示。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 15.sp)
                        }
                        Switch(checked = proactiveCards, onCheckedChange = { proactiveCards = it })
                    }
                }
                Spacer(Modifier.height(8.dp))
                // Mode selector
                Text("1. 选择「拍照识菜」默认模式", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { mode = "baidu_plus_llm" }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == "baidu_plus_llm", onClick = { mode = "baidu_plus_llm" })
                        Column { Text("百度标签参考 + AI 看图分析", fontSize = 12.5.sp, fontWeight = FontWeight.Bold); Text("百度给候选菜名，再把照片+标签一起发给模型看图复核；公共试用下无需填百度 Key（服务器公共识菜每设备 30 次，未开通自动直接看图）", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { mode = "vision_llm" }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == "vision_llm", onClick = { mode = "vision_llm" })
                        Column { Text("AI 直接看图分析（默认推荐）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold); Text("把照片直接发给看图模型；公共试用下用 deepseek-flash 看图，无需填 Key，自己填 Key 后也可切专用视觉模型", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { mode = "text_llm" }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == "text_llm", onClick = { mode = "text_llm" })
                        Column { Text("纯文字描述分析", fontSize = 12.5.sp, fontWeight = FontWeight.Bold); Text("不发送照片，打字描述吃了什么交给模型估算分量（公共试用下也可用）", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }

                if (mode == "baidu_plus_llm") {
                    Spacer(Modifier.height(8.dp))
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(if (trialMode) "2. 百度识菜 Key（公共试用下选填）" else "2. 百度智能云「菜品识别」免费额度配置", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText)
                            Text(if (trialMode) "公共试用开启时，留空会自动使用作者服务器的公共百度识菜（每设备 30 次，需服务器已开通；未开通则直接用公共 deepseek-flash 看图），不需要自己申请百度 Key。只有想用自己百度账号额度时才填下方 Key。"
                            else "步骤：电脑打开 ai.baidu.com → 控制台 → 产品「图像识别」→ 创建应用（勾选菜品识别）→ 在应用列表复制 API Key 与 Secret Key 填到下方。新应用自动送最高 3000 次免费测试量（1年有效，10 QPS）！", fontSize = 11.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
                            SoftTextField(value = bKey, onValueChange = { bKey = it }, label = { Text("百度 API Key") }, singleLine = true, visualTransformation = if (showKeys) VisualTransformation.None else PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(6.dp))
                            SoftTextField(value = bSecret, onValueChange = { bSecret = it }, label = { Text("百度 Secret Key") }, singleLine = true, visualTransformation = if (showKeys) VisualTransformation.None else PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                        }
                    }
                }

                var showVisionSection by remember { mutableStateOf(mode != "text_llm") }
                LaunchedEffect(mode) { if (mode == "vision_llm") showVisionSection = true }
                Spacer(Modifier.height(10.dp))
                Text(if (showVisionSection) "拍照看图·视觉模型配置（收起 ▲）" else "拍照看图·视觉模型配置（展开设置 ▼）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText, modifier = Modifier.clickable { showVisionSection = !showVisionSection })
                if (showVisionSection) {
                    Spacer(Modifier.height(6.dp))
                    Text("用哪个模型看照片？", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                        ChoiceChipSimple("自动（优先主模型）", vChannel == "auto", { vChannel = "auto" })
                        ChoiceChipSimple("主模型看图", vChannel == "main", { vChannel = "main" })
                        ChoiceChipSimple("专用视觉模型", vChannel == "dedicated", { vChannel = "dedicated" })
                    }
                    if (trialMode) {
                        Surface(color = LocalFitPalette.current.accentSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text("公共试用已开启：拍照识菜/文字分析默认走公共额度 · deepseek-flash（支持看图），无需自己的 Key；下面的视觉模型与 Key 仅在关闭公共试用后使用。", fontSize = 11.sp, lineHeight = 16.sp, color = LocalFitPalette.current.accentSoftText, modifier = Modifier.padding(10.dp))
                        }
                    } else if (vChannel != "dedicated") {
                        Surface(color = LocalFitPalette.current.accentSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text("当前看图模型：${model.ifBlank { "未填写主模型名" }}\n直接用主模型接口与 Key 传照片给该模型看（如你的 deepseek-flash 支持图片输入即可直接看图，无需额外申请视觉 Key）。若接口不支持图片会自动提示或降级。", fontSize = 11.sp, lineHeight = 16.sp, color = LocalFitPalette.current.accentSoftText, modifier = Modifier.padding(10.dp))
                        }
                    }
                }
                if (showVisionSection && vChannel == "dedicated") {
                    Spacer(Modifier.height(4.dp))
                    Text("选择免费/视觉模型预设（点击自动填入地址与模型名，Key 需到对应平台申请填入下方）：", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 15.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        AiUrls.VISION_PRESETS.forEach { p ->
                            TonalButton(
                                onClick = { vUrl = p.url; vModel = p.model; vTip = p.tip },
                                modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) { Text("预设：${p.label}", fontSize = 11.5.sp) }
                        }
                    }
                    if (vTip.isNotBlank()) Text(" $vTip", fontSize = 11.sp, color = LocalFitPalette.current.accentSoftText, lineHeight = 16.sp, modifier = Modifier.padding(vertical = 4.dp))
                    SoftTextField(value = vUrl, onValueChange = { vUrl = it }, label = { Text("视觉接口 URL") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    Spacer(Modifier.height(6.dp))
                    SoftTextField(value = vModel, onValueChange = { vModel = it }, label = { Text("视觉模型名") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    SoftTextField(value = vKey, onValueChange = { vKey = it }, label = { Text("视觉专用 API Key") }, singleLine = true, visualTransformation = if (showKeys) VisualTransformation.None else PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    Text("密钥安全规则：只有视觉接口与文字接口是「同一个域名」时，才允许留空复用文字 Key；不同平台（如智谱 vs DeepSeek）必须分别填各自的 Key，防止你的 Key 被发到第三方服务器。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 14.sp, modifier = Modifier.padding(top = 3.dp))
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("主模型配置", fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                    TextButton(
                        onClick = { url = "https://api.deepseek.com/v1/chat/completions"; model = "deepseek-flash" },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) { Text("填入常用官方接口", fontSize = 11.sp, maxLines = 1) }
                }
                SoftTextField(value = url, onValueChange = { url = it }, label = { Text("主模型接口 URL（OpenAI 兼容 /chat/completions）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                SoftTextField(value = model, onValueChange = { model = it }, label = { Text("模型名（DeepSeek 推荐 deepseek-flash，支持看图）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                SoftTextField(
                    value = key, onValueChange = { key = it }, label = { Text("主模型 API Key（sk-...）") }, singleLine = true,
                    visualTransformation = if (showKeys) VisualTransformation.None else PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { showKeys = !showKeys }) {
                    Checkbox(checked = showKeys, onCheckedChange = { showKeys = it }); Text("显示全部 Key 明文方便核对", fontSize = 12.sp)
                }
                Text("✓ 所有 Key 只存本机私有目录，且默认不会被写进导出的 ZIP 备份包；也不会跨域名复用发送。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                // V2.14.0: self-provided API consumption (mirrors public trial's remaining-¥ visibility)
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("自填 API 用量与消耗（仅本机统计）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        val saved = initial
                        val inP = inPrice.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                        val outP = outPrice.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                        Text(
                            if (saved.aiUsageCalls <= 0) "还没有自填 API 的调用记录（公共试用额度不统计在这里，公共额度在页面顶部显示剩余 ¥）。"
                            else "累计调用 ${saved.aiUsageCalls} 次 · 输入 ${AiUsageMath.formatTokens(saved.aiUsagePromptTokens)} / 输出 ${AiUsageMath.formatTokens(saved.aiUsageCompletionTokens)} tokens",
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 16.sp
                        )
                        if (saved.aiUsageCalls > 0) {
                            if (AiUsageMath.hasPricing(inP, outP)) {
                                val est = AiUsageMath.costYuan(saved.aiUsagePromptTokens, saved.aiUsageCompletionTokens, inP, outP)
                                Text("按当前单价估算已消耗约 ¥${AiUsageMath.formatYuan(est)}（实际扣费以平台账单为准）", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText, lineHeight = 16.sp)
                            } else {
                                Text("填写下方「输入/输出单价」后可估算已消耗金额；不填单价时只显示 tokens。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 15.sp)
                            }
                            if (!saved.aiUsageLastHadUsage) {
                                Text("最近一次自填接口未返回 usage 字段，因此只累计了调用次数；换用返回 usage 的 OpenAI 兼容接口即可统计 tokens。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 14.sp)
                            }
                        }
                        balanceYuan?.let { by ->
                            val t = if (balanceAt > 0L) java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date(balanceAt)) else "刚刚"
                            Text("DeepSeek 账户余额约 ¥${AiUsageMath.formatYuan(by)} $balanceCur（$t 查询；实际以 DeepSeek 控制台为准）", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText, lineHeight = 16.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                            TonalButton(
                                onClick = {
                                    if (balanceQuerying) return@TonalButton
                                    balanceErr = ""
                                    balanceQuerying = true
                                    usageScope.launch {
                                        val res = AiClient().fetchDeepSeekBalance(initial.copy(aiUrl = url.trim(), aiKey = key.trim()))
                                        balanceQuerying = false
                                        res.onSuccess { b ->
                                            balanceYuan = b.totalYuan; balanceCur = b.currency; balanceAt = System.currentTimeMillis()
                                            if (!b.available) balanceErr = "DeepSeek 返回账户当前不可用（余额可能不足）"
                                        }.onFailure { e -> balanceErr = e.message ?: "余额查询失败" }
                                    }
                                },
                                enabled = !balanceQuerying && key.isNotBlank() && url.contains("deepseek", ignoreCase = true),
                                modifier = Modifier.height(44.dp)
                            ) { Text(if (balanceQuerying) "查询中…" else "查询 DeepSeek 余额", fontSize = 11.5.sp) }
                        }
                        if (balanceErr.isNotBlank()) Text(balanceErr, fontSize = 11.5.sp, color = FitRed, lineHeight = 15.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            SoftTextField(
                                value = inPrice, onValueChange = { v -> inPrice = v.filter { it.isDigit() || it == '.' }.take(8) },
                                label = { Text("输入单价 元/百万 tokens") }, singleLine = true,
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                            SoftTextField(
                                value = outPrice, onValueChange = { v -> outPrice = v.filter { it.isDigit() || it == '.' }.take(8) },
                                label = { Text("输出单价 元/百万 tokens") }, singleLine = true,
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text("说明：公共试用显示剩余 ¥；自填 Key 读取接口返回的 usage 统计 tokens，并按你填写的单价估算费用（单价请查对应平台价格页，如 DeepSeek 官方定价）。用量只存本机，不上传；实际扣费以平台账单为准。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 14.sp)
                    }
                }
    }
}

@Composable
private fun OneRepMaxAndPlateTools() {
    var wStr by remember { mutableStateOf("20") }
    var rStr by remember { mutableStateOf("15") }
    var targetKg by remember { mutableStateOf("40") }
    var barKg by remember { mutableStateOf(20.0) }

    val w = wStr.toDoubleOrNull() ?: 0.0
    val r = rStr.toIntOrNull() ?: 0
    val rm = Engine.estimate1RM(w, r)

    SectionCard {
        SectionTitle("训练常用工具：1RM & 挂片计算")
        Text("1RM 极限力量估算（Epley 公式）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftTextField(value = wStr, onValueChange = { wStr = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("重量 kg") }, singleLine = true, modifier = Modifier.weight(1f))
            SoftTextField(value = rStr, onValueChange = { rStr = it.filter { c -> c.isDigit() } }, label = { Text("能做次数") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        if (rm > 0) {
            Text("估算 1RM：${Engine.formatNum(rm, 1)} kg", fontSize = 16.sp, fontWeight = FontWeight.Black, color = LocalFitPalette.current.accentSoftText)
            Text("15次参考 ${Engine.formatNum(rm * 0.65, 1)}kg ｜ 12次 ${Engine.formatNum(rm * 0.7, 1)}kg ｜ 10次 ${Engine.formatNum(rm * 0.75, 1)}kg ｜ 8次 ${Engine.formatNum(rm * 0.8, 1)}kg", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Text("杠铃挂片计算器", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        SoftTextField(value = targetKg, onValueChange = { targetKg = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("目标总重 kg") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ChoiceChipSimple("标准杆 20kg", barKg == 20.0, { barKg = 20.0 })
            ChoiceChipSimple("短杆 15kg", barKg == 15.0, { barKg = 15.0 })
            ChoiceChipSimple("轻杆 10kg", barKg == 10.0, { barKg = 10.0 })
        }
        Spacer(Modifier.height(6.dp))
        Text(Engine.computePlateLoading(targetKg.toDoubleOrNull() ?: 0.0, barKg), fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun GoalsDialog(state: AppState, s: com.personal.fitlog.model.AppSettings, onDismiss: () -> Unit, onSave: (Int, Int, Int, Int, Int, Int, Int) -> Unit) {
    var tk by remember { mutableStateOf(s.trainDayTargetKcal.toString()) }
    var rk by remember { mutableStateOf(s.restDayTargetKcal.toString()) }
    var tp by remember { mutableStateOf(s.trainDayProteinG.toString()) }
    var rp by remember { mutableStateOf(s.restDayProteinG.toString()) }
    var def by remember { mutableStateOf(s.dailyDeficitKcal.toString()) }
    var wt by remember { mutableStateOf(s.waterTargetMl.toString()) }
    var wct by remember { mutableStateOf(s.waterCreatineTargetMl.toString()) }
    val targetMissing = remember(state.userProfile, state.bodyScans) { AiTargetAdvisor.missingInputs(state) }
    val suggestion = remember(targetMissing, state.userProfile, state.bodyScans, state.settings) {
        if (targetMissing.isEmpty()) AiTargetAdvisor.suggest(state) else null
    }

    val goalValidation: String? = run {
        val a = tk.toIntOrNull(); val b = rk.toIntOrNull(); val c = tp.toIntOrNull(); val d = rp.toIntOrNull()
        val e = def.toIntOrNull(); val f = wt.toIntOrNull(); val g = wct.toIntOrNull()
        when {
            a == null || a !in 800..6000 -> "训练日热量请填 800~6000 kcal 的整数（不能留空）"
            b == null || b !in 800..6000 -> "休息日热量请填 800~6000 kcal 的整数（不能留空）"
            c == null || c !in 20..400 -> "训练日蛋白请填 20~400 g 的整数（不能留空）"
            d == null || d !in 20..400 -> "休息日蛋白请填 20~400 g 的整数（不能留空）"
            e == null || e !in 0..1500 -> "热量缺口请填 0~1500 kcal 的整数（不能留空）"
            f == null || f !in 500..10000 -> "日常饮水目标请填 500~10000 ml 的整数（不能留空）"
            g == null || g !in 500..10000 -> "肌酸日饮水目标请填 500~10000 ml 的整数（不能留空）"
            else -> null
        }
    }
    SafeFormDialog(
        title = "调整营养目标",
        onDismiss = onDismiss,
        confirmText = "保存",
        dismissText = "取消",
        confirmEnabled = goalValidation == null,
        errorMessage = goalValidation,
        onConfirm = {
            if (goalValidation == null) {
                onSave(tk.toIntOrNull()!!, rk.toIntOrNull()!!, tp.toIntOrNull()!!, rp.toIntOrNull()!!, def.toIntOrNull()!!, wt.toIntOrNull()!!, wct.toIntOrNull()!!)
            }
        },
        fillFraction = 0.86f
    ) {
        // V2.14.0: only show AI suggestion after required assessment inputs are complete
        Surface(color = LocalFitPalette.current.accentSoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            val sg = suggestion
            if (sg == null) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("AI 建议目标（暂不可用）", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = LocalFitPalette.current.accentSoftText)
                    Text("请先完成「AI 个人评估」必填项：" + targetMissing.joinToString("、"), fontSize = 11.5.sp, color = LocalFitPalette.current.onSurfaceVariant, lineHeight = 15.sp)
                }
            } else {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI 建议目标（参考画像 + 体测）", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = LocalFitPalette.current.accentSoftText)
                            Text("训练日 ${sg.trainKcal} kcal / 蛋白 ${sg.trainProteinG}g；休息日 ${sg.restKcal} kcal / 蛋白 ${sg.restProteinG}g", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface, lineHeight = 17.sp)
                        }
                        Spacer(Modifier.width(6.dp))
                        TonalButton(
                            onClick = {
                                tk = sg.trainKcal.toString(); rk = sg.restKcal.toString()
                                tp = sg.trainProteinG.toString(); rp = sg.restProteinG.toString()
                                def = when {
                                    // body recomposition = near-maintenance, do not inject a big fat-loss deficit
                                    sg.goalLabel.contains("减脂") && sg.goalLabel.contains("增肌") -> "100"
                                    sg.goalLabel.contains("减脂") -> "250"
                                    sg.goalLabel.contains("增肌") || sg.goalLabel.contains("塑形") -> "150"
                                    else -> "100"
                                }
                            },
                            containerColor = LocalFitPalette.current.buttonBg, contentColor = LocalFitPalette.current.buttonText,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.height(36.dp)
                        ) { Text("填入建议值", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                    }
                    Text(sg.mealDistribution, fontSize = 11.5.sp, color = LocalFitPalette.current.onSurface, lineHeight = 15.sp)
                    sg.basis.take(4).forEach { b ->
                        Text("• $b", fontSize = 11.sp, color = LocalFitPalette.current.onSurfaceVariant, lineHeight = 14.sp)
                    }
                    Text("填入后仍需点「保存」确认；也可继续手动修改。${sg.safetyNote}", fontSize = 11.sp, color = LocalFitPalette.current.onSurfaceVariant, lineHeight = 13.sp)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        val items = listOf(
            Triple("训练日默认热量 kcal", tk) { v: String -> tk = v },
            Triple("休息日默认热量 kcal", rk) { v: String -> rk = v },
            Triple("训练日蛋白 g", tp) { v: String -> tp = v },
            Triple("休息日蛋白 g", rp) { v: String -> rp = v },
            Triple("手表联动热量缺口 kcal", def) { v: String -> def = v },
            Triple("日常饮水目标 ml", wt) { v: String -> wt = v },
            Triple("肌酸日饮水目标 ml", wct) { v: String -> wct = v }
        )
        items.forEach { (label, v, setter) ->
            SoftTextField(value = v, onValueChange = { setter(it.filter { c -> c.isDigit() }) }, label = { Text(label, fontSize = 11.5.sp) }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp))
        }
    }
}

@Composable
private fun SettingsHubView(
    state: AppState,
    onEditProfile: () -> Unit,
    onPickAvatar: () -> Unit,
    onOpenSettingsCenter: () -> Unit,
    onOpenBody: () -> Unit,
    onOpenToolbox: () -> Unit,
    onOpenMarket: () -> Unit,
    onOpenAiCoach: () -> Unit,
    onOpenAcademy: () -> Unit,
    onOpenAiConfig: () -> Unit = {},
    onOpenAssessment: () -> Unit = {},
    onOpenAiMemory: () -> Unit = {},
    onOpenAiHub: () -> Unit = {},
    onOpenOnboarding: () -> Unit = {},
    onOpenFeedback: () -> Unit = {},
    onOpenPlugin: (String) -> Unit = {},
    onUninstallRequest: (com.personal.fitlog.model.PluginPackage) -> Unit = {}
) {
    val palette = LocalFitPalette.current
    val p = state.userProfile
    val assessmentMissing = remember(state.userProfile, state.bodyScans) { AiTargetAdvisor.missingInputs(state) }
    val settingsAssessmentDone = assessmentMissing.isEmpty()
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Text("我的", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
            Text("个人档案 · AI 中心 · 常用入口 · 设置中心", fontSize = 12.sp, color = palette.onSurfaceVariant)
        }

        SectionCard(contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (p.avatarPhotoName.isNotBlank()) {
                    StoredPhoto(p.avatarPhotoName, modifier = Modifier.size(58.dp).clip(CircleShape))
                } else {
                    Box(modifier = Modifier.size(58.dp).clip(CircleShape).background(palette.accentSoft), contentAlignment = Alignment.Center) {
                        Text(p.nickname.take(1).ifBlank { "我" }, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = palette.accentSoftText)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(p.nickname.ifBlank { "朋友" }, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(p.bioGoal.ifBlank { "健康生活" }, fontSize = 12.sp, color = palette.accentSoftText, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("身高 ${p.heightCm.toInt()}cm · 年龄 ${p.age} 岁", fontSize = 11.sp, color = palette.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TonalButton(onClick = onPickAvatar, modifier = Modifier.weight(1f)) { Text("换头像", fontSize = 12.sp) }
                TonalButton(onClick = onEditProfile, modifier = Modifier.weight(1f), containerColor = palette.accentSoft, contentColor = palette.accentSoftText) { Text("编辑资料 ›", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { onOpenSettingsCenter() },
            color = palette.heroBg, shape = RoundedCornerShape(18.dp)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("设置中心", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        Text("外观 · AI · 健康 · 提醒 · 备份 · 插件集中管理", fontSize = 11.5.sp, color = Color(0xFFE5E7EB))
                    }
                    Text("›", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                }
            }
        }

        // V2.19.x: installed functional plugins get a visible, one-tap strip on 我的 (no need to dig into 插件市场 → 已安装).
        val hubRunnable = remember(state.installedPlugins) { com.personal.fitlog.ui.plugins.PluginEntries.installedRunnable(state.installedPlugins) }
        if (hubRunnable.isNotEmpty()) {
            SectionCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("已装功能插件", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
                        Text("打开 · 管理 · 卸载", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                    }
                    hubRunnable.forEach { rp ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable { onOpenPlugin(rp.id) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(modifier = Modifier.size(34.dp), shape = RoundedCornerShape(10.dp), color = palette.accentSoft) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(com.personal.fitlog.ui.plugins.PluginEntries.iconFor(rp.kind), contentDescription = null, tint = palette.accentSoftText, modifier = Modifier.size(18.dp))
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rp.name, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(rp.summary, fontSize = 11.5.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(2.dp))
                            Text(
                                "卸载", fontSize = 11.5.sp, color = FitRed, maxLines = 1,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onUninstallRequest(rp) }.padding(horizontal = 8.dp, vertical = 10.dp)
                            )
                            Spacer(Modifier.width(2.dp))
                            Text("打开 ›", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText, maxLines = 1)
                        }
                    }
                }
            }
        }

        SectionCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            HubRow("AI 中心", "AI 私教对话 · 接口与识菜设置 · 个人评估 · 长期记忆（统一入口）", "进入 ›", onOpenAiHub)
            HubDivider()
            HubRow("身体数据与体测", "体重、体脂、围度与趋势记录", "查看 ›", onOpenBody)
            HubDivider()
            HubRow("插件市场", "安装与管理工具、课表、饮食包、皮肤与功能插件", "已装 ${state.installedPlugins.size} ›", onOpenMarket)
            HubDivider()
            HubRow("工具与插件", "已装功能插件（周期记录、计时、食谱等）与计算工具", "进入 ›", onOpenToolbox)
            HubDivider()
            HubRow("健身知识中心", "${com.personal.fitlog.ui.train.AcademyContent.LESSONS.size} 节系统课程 + 专业知识库 + 教程笔记", "进入 ›", onOpenAcademy)
            HubDivider()
            HubRow("新手引导", "重新查看新手引导 / 基础资料 / 作息节律说明（不会清空训练、饮食、课表与 AI 设置）", "查看 ›", onOpenOnboarding)
            HubDivider()
            HubRow("问题反馈", "遇到问题或有新功能想法？直接提交给作者（可匿名，不需要加微信）", "去反馈 ›", onOpenFeedback)
        }

        Text("FitLog v${com.personal.fitlog.BuildConfig.VERSION_NAME} · 训练与体测记录默认保存在本机", fontSize = 11.sp, color = palette.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}


@Composable
private fun SettingsMenuRow(icon: String, title: String, sub: String, trailing: String, onClick: () -> Unit) {
    val palette = LocalFitPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onClick() }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(modifier = Modifier.size(38.dp), shape = RoundedCornerShape(12.dp), color = palette.accentSoft) {
            Box(contentAlignment = Alignment.Center) { Text(icon, fontSize = 18.sp) }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
            Text(sub, fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(6.dp))
        Text(trailing, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText, maxLines = 1)
    }
}


private fun assessmentSummaryText(p: com.personal.fitlog.model.UserProfile): String = buildList {
    if (p.goalType.isNotBlank()) add("目标 ${p.goalType}")
    if (p.trainingLevel.isNotBlank()) add(p.trainingLevel)
    add("每周 ${p.weeklyDays} 练")
    if (p.trainingPlace.isNotBlank()) add(p.trainingPlace)
    add("每日 ${p.mealCount} 餐")
    add("${p.bedTime} 睡 / ${p.wakeTime} 起")
    if (p.eveningSnack.isNotBlank()) add("晚间 ${p.eveningSnack}")
    if (p.dailyActivity.isNotBlank()) add(p.dailyActivity.take(8))
    if (p.sleepQuality.isNotBlank()) add("睡眠${p.sleepQuality.take(6)}")
    if (p.dietContext.isNotBlank()) add(p.dietContext.take(8))
    if (p.injuryNote.isNotBlank() && p.injuryNote != "无") add("注意 ${p.injuryNote.take(12)}")
    if (p.dietPreference.isNotBlank() && p.dietPreference != "无") add(p.dietPreference.take(12))
}.joinToString(" · ")

@Composable
internal fun HubRow(title: String, sub: String, right: String, onClick: () -> Unit) {
    val palette = LocalFitPalette.current
    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onClick() }.padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
            Text(sub, fontSize = 11.sp, color = palette.onSurfaceVariant)
        }
        Text(right, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText)
    }
}

@Composable
internal fun HubDivider() = HorizontalDivider(color = LocalFitPalette.current.outline.copy(alpha = 0.45f), thickness = 0.5.dp)
