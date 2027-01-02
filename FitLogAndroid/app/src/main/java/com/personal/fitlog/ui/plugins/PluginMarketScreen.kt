package com.personal.fitlog.ui.plugins

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.plugin.BuiltinMarket
import com.personal.fitlog.model.PluginPackage
import com.personal.fitlog.core.plugin.PluginValidator
import com.personal.fitlog.data.BackupManager
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

private val marketJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }

@Composable
fun PluginMarketScreen(
    state: AppState,
    app: FitApplication,
    onBack: () -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val repo = app.repo
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableStateOf("store") }
    var kindFilter by rememberSaveable { mutableStateOf("all") }
    var query by rememberSaveable { mutableStateOf("") }
    var detailPkgId by remember { mutableStateOf<String?>(null) }
    var uninstallTargetId by remember { mutableStateOf<String?>(null) }
    var removeImported by remember { mutableStateOf(false) }
    var showRepoDialog by remember { mutableStateOf(false) }
    var showDevTool by remember { mutableStateOf(false) }
    var showCycleTracker by remember { mutableStateOf(false) }
    var sduiPluginId by remember { mutableStateOf<String?>(null) }
    var showHabitTracker by remember { mutableStateOf(false) }
    var showIntervalTimer by remember { mutableStateOf(false) }
    var showRecipePack by remember { mutableStateOf(false) }
    var showRecoveryPack by remember { mutableStateOf(false) }
    var showReports by remember { mutableStateOf(false) }
    var reportTargetId by remember { mutableStateOf<String?>(null) }
    var reportReason by remember { mutableStateOf("其他") }
    var reportDetail by remember { mutableStateOf("") }
    var repoUrlInput by remember { mutableStateOf(state.settings.marketRepoUrl) }
    var remoteLoading by remember { mutableStateOf(false) }
    var remotePlugins by remember { mutableStateOf<List<PluginPackage>>(emptyList()) }

    val officialIds = remember { (BuiltinMarket.all.map { it.id } + listOf("tool_1rm", "tool_plates")).toSet() }
    val remoteCacheFile = remember { File(context.filesDir, "fitlog_remote_plugins_cache.json") }

    fun parsePluginListFromText(textRaw: String): List<PluginPackage> {
        val text = textRaw.trim().removePrefix("\uFEFF").trim()
        require(text.isNotEmpty()) { "插件内容为空" }
        return when {
            text.startsWith("[") -> marketJson.decodeFromString(ListSerializer(PluginPackage.serializer()), text)
            text.startsWith("{") && marketJson.parseToJsonElement(text).jsonObject.containsKey("plugins") -> {
                val arr = marketJson.parseToJsonElement(text).jsonObject["plugins"]?.toString() ?: "[]"
                marketJson.decodeFromString(ListSerializer(PluginPackage.serializer()), arr)
            }
            text.startsWith("{") -> listOf(marketJson.decodeFromString(PluginPackage.serializer(), text))
            else -> throw IllegalArgumentException("不是有效的 JSON 插件格式（支持单个对象、数组或 {\"plugins\":[...]}）")
        }
    }

    // Load cached remote catalog off main thread; clear legacy large SP cache
    LaunchedEffect(Unit) {
        runCatching {
            context.getSharedPreferences("fitlog_market_remote", android.content.Context.MODE_PRIVATE).edit().clear().apply()
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                if (!remoteCacheFile.exists() || remoteCacheFile.length() > 3L * 1024 * 1024) return@runCatching emptyList<PluginPackage>()
                val text = remoteCacheFile.readText(Charsets.UTF_8)
                marketJson.decodeFromString(ListSerializer(PluginPackage.serializer()), text)
                    .filter { runCatching { PluginValidator.validate(it); true }.getOrDefault(false) }
                    .filterNot { it.id in officialIds }
                    .take(200)
            }.getOrDefault(emptyList())
        }
        if (loaded.isNotEmpty()) remotePlugins = loaded
        // V2.6.0: 默认拉取官方公共插件市场目录（https://ybxs887.cn/fitlog/market/plugins.json）；自定义源优先
        if (state.settings.marketRepoUrl.isBlank()) {
            val pub = withContext(Dispatchers.IO) {
                runCatching {
                    val cli = OkHttpClient.Builder()
                        .connectTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
                        .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                        .followSslRedirects(false).build()
                    val req = Request.Builder().url("https://ybxs887.cn/fitlog/market/plugins.json").get().build()
                    cli.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                        if (resp.request.url.scheme != "https") throw IllegalStateException("非 HTTPS")
                        val body = resp.body?.string().orEmpty()
                        if (body.length > 1_500_000) throw IllegalStateException("目录过大")
                        val list = parsePluginListFromText(body)
                            .filter { runCatching { PluginValidator.validate(it); true }.getOrDefault(false) }
                            .filterNot { it.id in officialIds }
                            .take(200)
                        if (list.isNotEmpty()) remoteCacheFile.writeText(marketJson.encodeToString(ListSerializer(PluginPackage.serializer()), list), Charsets.UTF_8)
                        list
                    }
                }.getOrDefault(emptyList())
            }
            if (pub.isNotEmpty()) remotePlugins = pub
        }
        // G4.3: 拉取官方插件吊销/回滚建议列表（不存在或网络失败时保留本地列表，不影响市场）
        val revs = withContext(Dispatchers.IO) {
            runCatching {
                val cli = OkHttpClient.Builder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).followSslRedirects(false).build()
                val req = Request.Builder().url("https://ybxs887.cn/fitlog/market/revocations.json").get().build()
                cli.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    if (resp.request.url.scheme != "https") return@runCatching null
                    val body = resp.body?.string().orEmpty()
                    if (body.length > 300_000) return@runCatching null
                    val list = com.personal.fitlog.core.plugin.PluginRevocationPolicy.parse(body)
                    if (list.schema != com.personal.fitlog.core.plugin.PluginRevocationPolicy.SCHEMA) return@runCatching null
                    if (com.personal.fitlog.core.plugin.PluginRevocationPolicy.validateEntries(list.entries).isNotEmpty()) return@runCatching null
                    com.personal.fitlog.core.plugin.PluginRevocationPolicy.sanitizeEntries(list.entries)
                }
            }.getOrNull()
        }
        if (revs != null) repo.setPluginRevocations(revs)
    }

    val catalog = remember(remotePlugins) {
        val map = linkedMapOf<String, PluginPackage>()
        BuiltinMarket.all.forEach { map[it.id] = it }
        // Custom sources add new plugins only; official plugins & default tools cannot be hijacked by same-id spoofing
        remotePlugins.forEach { if (it.id !in officialIds) map[it.id] = it }
        map.values.toList()
    }
    val installedMap = remember(state.installedPlugins) { state.installedPlugins.associateBy { it.id } }

    val filteredStore = remember(catalog, kindFilter, query) {
        catalog.filter { p ->
            val kindOk = when (kindFilter) {
                "all" -> true
                "calc" -> p.kind == "calculator"
                "plan" -> p.kind == "plan_pack"
                "meal" -> p.kind == "meal_preset_pack" || p.kind == "recipe_pack"
                "recovery" -> p.kind == "recovery_pack"
                "cards" -> p.kind == "home_card" || p.kind == "report_block"
                "poster" -> p.kind == "poster_theme"
                "theme" -> p.kind == "theme_pack"
                "ai" -> p.kind == "ai_prompt_pack"
                else -> true
            }
            val qOk = query.isBlank() || p.name.contains(query, ignoreCase = true) || p.summary.contains(query, ignoreCase = true) || p.tags.any { it.contains(query) }
            kindOk && qOk
        }
    }

    fun installBatch(list: List<PluginPackage>): String {
        require(list.isNotEmpty() && list.size <= 50) { "插件列表数量须为 1~50 个（当前 ${list.size} 个）" }
        val results = list.map { p -> p.id to repo.installPluginPackage(p) }
        val okCount = results.count { it.second.isSuccess }
        val failed = results.filter { it.second.isFailure }
        if (okCount == 0) {
            val reason = failed.firstOrNull()?.second?.exceptionOrNull()?.message ?: "未知原因"
            throw IllegalArgumentException("0 个插件导入成功。首个失败原因：$reason")
        }
        return buildString {
            append("成功导入 $okCount / ${list.size} 个插件")
            if (failed.isNotEmpty()) {
                append("，${failed.size} 个失败（${failed.first().first}：${failed.first().second.exceptionOrNull()?.message}）")
            }
        }
    }

    // SAF import plugin file — bounded to 4MB at stream read layer (never read 300MB into heap first!)
    val importFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = BackupManager.readBytesFromUri(context, uri, 4 * 1024 * 1024)
                        require(bytes.size <= 4 * 1024 * 1024) { "插件文件不能超过 4MB" }
                        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
                        installBatch(parsePluginListFromText(text))
                    }
                }
                res.onSuccess { toast(it) }.onFailure { e -> toast("导入失败：${e.message ?: "文件格式不正确"}") }
            }
        }
    }

    fun kindLabel(k: String) = when (k) {
        "calculator" -> "工具插件"; "plan_pack" -> "课表包"; "meal_preset_pack" -> "饮食包"
        "poster_theme" -> "海报皮肤"; "ai_prompt_pack" -> "AI 风格"; "theme_pack" -> "界面主题"; "cycle_tracker" -> "经期周期"; "sdui_screen" -> "SDUI 功能页"; "habit_tracker" -> "习惯打卡"; "interval_timer" -> "间歇计时"; "recipe_pack" -> "食谱包"; "recovery_pack" -> "恢复流程"; "home_card" -> "首页卡片"; "report_block" -> "汇报块"; else -> "插件"
    }

    fun kindColor(k: String): Color = when (k) {
        "calculator" -> if (palette.isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
        "plan_pack" -> if (palette.isDark) Color(0xFFFB923C) else Color(0xFFEA580C)
        "meal_preset_pack" -> if (palette.isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
        "poster_theme" -> if (palette.isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
        "ai_prompt_pack" -> if (palette.isDark) Color(0xFFF472B6) else Color(0xFFDB2777)
        "cycle_tracker" -> if (palette.isDark) Color(0xFFF472B6) else Color(0xFFDB2777)
        "sdui_screen" -> if (palette.isDark) Color(0xFF34D399) else Color(0xFF059669)
        "habit_tracker" -> if (palette.isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
        "interval_timer" -> if (palette.isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
        "recipe_pack" -> if (palette.isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
        "recovery_pack" -> if (palette.isDark) Color(0xFF34D399) else Color(0xFF059669)
        "home_card" -> if (palette.isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
        "report_block" -> if (palette.isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
        else -> palette.accent
    }

    fun kindIcon(k: String): ImageVector = when (k) {
        "calculator" -> Icons.Default.Calculate
        "plan_pack" -> Icons.Default.FitnessCenter
        "meal_preset_pack" -> Icons.Default.Restaurant
        "poster_theme" -> Icons.Default.Palette
        "ai_prompt_pack" -> Icons.Default.AutoAwesome
        "theme_pack" -> Icons.Default.Palette
        "cycle_tracker" -> Icons.Default.Favorite
        "sdui_screen" -> Icons.Default.AutoAwesome
        "habit_tracker" -> Icons.Default.CheckCircle
        "interval_timer" -> Icons.Default.PlayArrow
        "recipe_pack" -> Icons.Default.Restaurant
        "recovery_pack" -> Icons.Default.Favorite
        "home_card" -> Icons.Default.Home
        "report_block" -> Icons.Default.Star
        else -> Icons.Default.Extension
    }

    fun permLabel(perm: String): String = when (perm) {
        "sdui.render" -> "渲染受限 SDUI 组件（文本/指标/选项/按钮）"
        "sdui.action.preview" -> "发起写入预览（确认后才写入，可一键撤销）"
        "sdui.action.navigate" -> "跳转到宿主已有页面（训练/饮食/计划等）"
        "tools.calc" -> "使用安全公式计算器（AST 沙箱）"
        "plans.write" -> "安装时导入课表包（不覆盖你的既有课表）"
        "presets.write" -> "安装时导入常吃搭配（不覆盖既有预设）"
        "poster.read" -> "读取海报配色设置（仅用于渲染）"
        "theme.read" -> "读取/应用界面主题色"
        "prompt.append" -> "向 AI 提示词追加风格说明（宿主仍强制安全底线）"
        else -> perm
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("插件市场", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1)
                Text("官方工具、课表与皮肤 · 本地安全运行", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TonalButton(onClick = { showDevTool = true }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                    Text("开发工具", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.onSurface)
                }
                TonalButton(onClick = { importFileLauncher.launch(arrayOf("*/*")) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                    Text("导入文件", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText)
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            SegmentedControl(
                options = listOf("store" to "插件商店", "installed" to "已安装 (${state.installedPlugins.size})"),
                selectedKey = tab,
                onSelect = { tab = it }
            )
        }

        if (tab == "store") {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftTextField(
                    value = query, onValueChange = { query = it },
                    placeholder = { Text("搜索插件：体脂、课表、海报、增肌...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
                    singleLine = true, shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                HorizontalChipRow {
                    listOf("all" to "全部", "calc" to "工具插件", "theme" to "界面主题", "plan" to "课表包", "meal" to "饮食/食谱", "recovery" to "恢复放松", "cards" to "首页/汇报", "poster" to "海报皮肤", "ai" to "AI 风格").forEach { (k, lbl) ->
                        ChoiceChipSimple(lbl, kindFilter == k, { kindFilter = k })
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("共 ${filteredStore.size} 个插件 · 点击卡片看详情", fontSize = 11.sp, color = palette.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "举报记录 (${state.pluginReports.size})",
                            fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { showReports = true }.padding(6.dp)
                        )
                        Text(
                            if (remoteLoading) "拉取中..." else "管理插件源",
                            fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = !remoteLoading) { repoUrlInput = state.settings.marketRepoUrl; showRepoDialog = true }.padding(6.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filteredStore.isEmpty()) {
                    item(key = "store_empty_filtered") {
                        SectionCard {
                            EmptyBoxHint("没有找到匹配的插件，换个关键词试试？")
                            TonalButton(onClick = { query = ""; kindFilter = "all" }, modifier = Modifier.fillMaxWidth()) { Text("清空搜索与筛选") }
                        }
                    }
                }
                items(filteredStore, key = { it.id }) { p ->
                    val inst = installedMap[p.id]
                    val rev = com.personal.fitlog.core.plugin.PluginRevocationPolicy.matchingEntry(p.id, p.version, state.pluginRevocations)
                    SectionCard(contentPadding = PaddingValues(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { detailPkgId = p.id }, verticalAlignment = Alignment.CenterVertically) {
                            Surface(modifier = Modifier.size(44.dp), shape = RoundedCornerShape(12.dp), color = kindColor(p.kind).copy(alpha = 0.14f)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(kindIcon(p.kind), contentDescription = kindLabel(p.kind), tint = kindColor(p.kind), modifier = Modifier.size(22.dp))
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(p.name, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    if (p.id in officialIds) {
                                        Spacer(Modifier.width(6.dp))
                                        TagPill("官方", bg = palette.accentSoft, fg = palette.accentSoftText)
                                    }
                                    if (rev != null) {
                                        Spacer(Modifier.width(6.dp))
                                        TagPill(if (rev.severity == "block") "已吊销" else "警告", bg = FitRed.copy(alpha = 0.12f), fg = FitRed)
                                    }
                                }
                                Text(p.summary, fontSize = 12.sp, color = palette.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp))
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "${p.author} · ${kindLabel(p.kind)}" + (if (inst != null) (if (inst.enabled) " · 已启用" else " · 已停用") else ""),
                                    fontSize = 10.5.sp, color = palette.onSurfaceVariant, maxLines = 1
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            if (rev?.severity == "block") {
                                Text("已吊销", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = FitRed, modifier = Modifier.padding(horizontal = 4.dp))
                            } else if (inst == null) {
                                TonalButton(
                                    onClick = { detailPkgId = p.id },
                                    containerColor = palette.accentSoft,
                                    contentColor = palette.accentSoftText,
                                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                                ) { Text("查看并安装", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                            } else if (inst.version != p.version) {
                                TonalButton(
                                    onClick = { detailPkgId = p.id },
                                    containerColor = palette.accentSoft,
                                    contentColor = palette.accentSoftText,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)
                                ) { Text("查看更新", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                            } else {
                                Text("已装 ✓", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
                            }
                        }
                    }
                }

                item(key = "store_footer_note") {
                    Text("安全说明：所有插件都在本机声明式沙箱内运行（公式、模板、色板或提示词片段），不执行外部代码，也不能读取你的 API Key 或历史训练记录。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.installedPlugins.isEmpty()) {
                    item(key = "none_installed") { SectionCard { EmptyBoxHint("还没有安装插件，去「插件商店」挑选吧") } }
                }
                items(state.installedPlugins, key = { it.id }) { p ->
                    val rev = com.personal.fitlog.core.plugin.PluginRevocationPolicy.matchingEntry(p.id, p.version, state.pluginRevocations)
                    val rollbackPkg = state.pluginRollbacks[p.id]?.takeIf { !com.personal.fitlog.core.plugin.PluginRevocationPolicy.isBlocked(it, state.pluginRevocations) }
                    SectionCard(contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(modifier = Modifier.size(38.dp), shape = RoundedCornerShape(10.dp), color = kindColor(p.kind).copy(alpha = 0.14f)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(kindIcon(p.kind), contentDescription = kindLabel(p.kind), tint = kindColor(p.kind), modifier = Modifier.size(20.dp))
                                }
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.name, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(kindLabel(p.kind) + " · v${p.version}" + (if (!p.enabled && p.kind != "plan_pack" && p.kind != "meal_preset_pack") " · 已停用" else ""), fontSize = 11.sp, color = if (p.enabled) palette.accentSoftText else palette.onSurfaceVariant)
                            }
                            if (p.kind == "plan_pack" || p.kind == "meal_preset_pack") {
                                TagPill("已导入")
                            } else {
                                Switch(
                                    checked = p.enabled,
                                    enabled = rev?.severity != "block",
                                    onCheckedChange = { enabled ->
                                        if (repo.isWriteBlocked) toast("当前处于数据保护模式，请先恢复备份") else {
                                            repo.setPluginPackageEnabled(p.id, enabled)
                                            toast(if (enabled) "已启用「${p.name}」" else "已停用「${p.name}」")
                                        }
                                    },
                                    colors = SwitchDefaults.colors(checkedTrackColor = palette.buttonBg, checkedThumbColor = palette.buttonText)
                                )
                            }
                        }
                        if (rev != null) {
                            Spacer(Modifier.height(5.dp))
                            Surface(color = FitRed.copy(alpha = 0.09f), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text((if (rev.severity == "block") "已被市场吊销并停用：" else "市场安全警告：") + rev.reason, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = FitRed)
                                    if (rev.message.isNotBlank()) Text(rev.message, fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                                    if (rev.rollbackToVersion.isNotBlank()) Text("官方建议回滚到 v${rev.rollbackToVersion}" + (if (rollbackPkg != null) "；本机有 v${rollbackPkg.version} 可一键回滚" else "（本机暂无历史快照，回滚需重新安装旧版或卸载）"), fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                                    if (rev.severity == "block") Text("请卸载该插件，或回滚到历史版本后重新启用。", fontSize = 10.5.sp, color = FitRed.copy(alpha = 0.85f))
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                            if (rollbackPkg != null) {
                                TonalButton(
                                    onClick = { repo.rollbackPluginPackage(p.id).fold({ toast(it) }, { e -> toast("回滚失败：${e.message}") }) },
                                    containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp)
                                ) { Text("回滚到 v${rollbackPkg.version}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                Spacer(Modifier.width(8.dp))
                            }
                            if (p.kind == "plan_pack" || p.kind == "meal_preset_pack") {
                                TonalButton(
                                    onClick = {
                                        val src = catalog.firstOrNull { it.id == p.id } ?: p
                                        repo.installPluginPackage(src, fillOnly = true).fold({ toast("已补齐「${p.name}」缺失内容（保留你的修改与启停设置）") }, { e -> toast("补齐失败：${e.message}") })
                                    },
                                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 5.dp)
                                ) { Text("补齐缺失内容", fontSize = 12.sp, color = palette.accentSoftText) }
                                Spacer(Modifier.width(8.dp))
                            }
                            if (p.id == "cycle_tracker" && p.enabled) {
                                TonalButton(
                                    onClick = { showCycleTracker = true },
                                    containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
                                ) { Text("打开周期记录", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                Spacer(Modifier.width(8.dp))
                            }
                            if (p.kind == "sdui_screen" && p.enabled) {
                                TonalButton(
                                    onClick = { sduiPluginId = p.id },
                                    containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
                                ) { Text("打开", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                Spacer(Modifier.width(8.dp))
                            }
                            if (p.id == "habit_tracker" && p.enabled) {
                                TonalButton(
                                    onClick = { showHabitTracker = true },
                                    containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
                                ) { Text("打开习惯打卡", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                Spacer(Modifier.width(8.dp))
                            }
                            if (p.id == "interval_timer" && p.enabled) {
                                TonalButton(
                                    onClick = { showIntervalTimer = true },
                                    containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
                                ) { Text("打开间歇计时", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                Spacer(Modifier.width(8.dp))
                            }
                            if (p.id == "recipe_pack" && p.enabled) {
                                TonalButton(
                                    onClick = { showRecipePack = true },
                                    containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
                                ) { Text("打开食谱", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                Spacer(Modifier.width(8.dp))
                            }
                            if (p.id == "recovery_pack" && p.enabled) {
                                TonalButton(
                                    onClick = { showRecoveryPack = true },
                                    containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
                                ) { Text("打开放松流程", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                Spacer(Modifier.width(8.dp))
                            }
                            TonalButton(
                                onClick = { uninstallTargetId = p.id; removeImported = false },
                                containerColor = FitRed.copy(alpha = 0.10f), contentColor = FitRed,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)
                            ) { Text("卸载插件", fontSize = 12.sp, fontWeight = FontWeight.Medium) }
                        }
                    }
                }
            }
        }
    }

    // Derived detail dialog from latest catalog (never stale snapshot)
    if (showDevTool) {
        PluginDevToolDialog(
            onDismiss = { showDevTool = false },
            onInstall = { pkg -> repo.installPluginPackage(pkg) },
            toast = toast
        )
    }

    val detailPkg = detailPkgId?.let { id -> catalog.firstOrNull { it.id == id } }
    detailPkg?.let { p ->
        val inst = installedMap[p.id]
        // V2.15.0 (G4): show trust envelope source / permissions / verification errors before install/update confirm
        val trustCheck = remember(p) { runCatching { com.personal.fitlog.core.plugin.PluginEnvelopeValidator.evaluate(p, com.personal.fitlog.BuildConfig.VERSION_CODE) } }
        val trust = trustCheck.getOrNull()
        val trustErr = trustCheck.exceptionOrNull()?.message
        // V2.15.0 (G4.3): third-party review summary (advisory content checks + manual confirm requirement)
        val review = remember(p) { com.personal.fitlog.core.plugin.PluginReviewPolicy.assess(p, com.personal.fitlog.BuildConfig.VERSION_CODE) }
        // G4.3: market revocation/warning for this exact version
        val revocation = remember(p, state.pluginRevocations) { com.personal.fitlog.core.plugin.PluginRevocationPolicy.matchingEntry(p.id, p.version, state.pluginRevocations) }
        AlertDialog(
            onDismissRequest = { detailPkgId = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text(p.name, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text("${kindLabel(p.kind)} · ${p.author} · v${p.version}" + if (p.id in officialIds) " · 官方内置" else " · 自定义源", fontSize = 12.sp, color = palette.accentSoftText, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Text(p.summary, fontSize = 13.sp, lineHeight = 19.sp, color = palette.onSurface)
                    Spacer(Modifier.height(10.dp))
                    Surface(color = if (trustErr != null) FitRed.copy(alpha = 0.10f) else palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(if (trustErr != null) "无法安装/更新" else "来源与权限（安装前确认）", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (trustErr != null) FitRed else palette.onSurface)
                            if (trustErr != null) {
                                Text(trustErr, fontSize = 11.5.sp, color = FitRed, lineHeight = 17.sp)
                            } else if (trust != null) {
                                val trustLabel = when (trust.level) {
                                    com.personal.fitlog.core.plugin.PluginEnvelopeValidator.TrustLevel.OFFICIAL_SIGNED -> "官方签名已验证（ECDSA P-256）"
                                    com.personal.fitlog.core.plugin.PluginEnvelopeValidator.TrustLevel.OFFICIAL_BUILTIN -> "FitLog 内置官方插件"
                                    com.personal.fitlog.core.plugin.PluginEnvelopeValidator.TrustLevel.COMMUNITY_SIGNED_UNVERIFIED -> "社区签名（官方信任链无法验证）"
                                    com.personal.fitlog.core.plugin.PluginEnvelopeValidator.TrustLevel.LOCAL_UNSIGNED -> "本地插件（未签名）"
                                    else -> "未签名社区插件（请自行确认来源）"
                                }
                                Text("信任来源：$trustLabel", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = if (trust.verified) palette.accentSoftText else FitRed, lineHeight = 17.sp)
                                Text("来源标识：${p.envelope?.source ?: "legacy/community"} · 声明权限：${p.envelope?.permissions?.takeIf { it.isNotEmpty() }?.joinToString("、") ?: "无额外权限"}", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                                p.envelope?.permissions?.forEach { perm -> Text("• ${permLabel(perm)}", fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp) }
                                if ((p.envelope?.minAppVersionCode ?: 0) > 0) Text("最低宿主版本：versionCode ${p.envelope?.minAppVersionCode}", fontSize = 11.sp, color = palette.onSurfaceVariant)
                                trust.warnings.forEach { w -> Text("• $w", fontSize = 10.5.sp, color = FitRed.copy(alpha = 0.85f), lineHeight = 15.sp) }
                            }
                            Text("插件仅以声明式数据/计算/受限 SDUI 运行：不执行外部代码、读不到 API Key、不能直接修改历史/训练数据；任何写入都必须走宿主预览确认+撤销。", fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                        }
                    }
                    if (revocation != null) {
                        Spacer(Modifier.height(8.dp))
                        Surface(color = FitRed.copy(alpha = 0.10f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(if (revocation.severity == "block") "市场吊销（禁止安装/更新）" else "市场安全警告", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = FitRed)
                                Text(revocation.reason, fontSize = 11.5.sp, color = palette.onSurface, lineHeight = 17.sp)
                                if (revocation.message.isNotBlank()) Text(revocation.message, fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                                if (revocation.rollbackToVersion.isNotBlank()) Text("官方建议回滚到 v${revocation.rollbackToVersion}" + (if (revocation.revokedAt.isNotBlank()) " · ${revocation.revokedAt}" else ""), fontSize = 10.5.sp, color = palette.onSurfaceVariant)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(color = if (review.level == "blocked") FitRed.copy(alpha = 0.10f) else palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("第三方插件审核摘要", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (review.level == "blocked") FitRed else palette.onSurface)
                            Text(review.headline, fontSize = 11.sp, color = if (review.level == "verified") palette.accentSoftText else palette.onSurfaceVariant, lineHeight = 16.sp)
                            review.checks.take(5).forEach { c -> Text("✓ $c", fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp) }
                            review.warnings.take(4).forEach { w -> Text("⚠ $w", fontSize = 10.5.sp, color = FitRed.copy(alpha = 0.85f), lineHeight = 15.sp) }
                            if (review.requiresManualConfirm && review.level != "blocked") {
                                Text("安装前请自行确认来源可信；所有写入类动作必须经过预览确认，并保留一键撤销。", fontSize = 10.5.sp, color = palette.accentSoftText, lineHeight = 15.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (p.kind == "cycle_tracker") {
                        Text("官方 Tier-1 功能插件：本地记录经期开始日与周期长度，显示周期第几天、阶段估算与下次经期预测。数据只保存在本机 AppState，由宿主管控，第三方插件无法读取；AI 共享默认关闭，开启后仅发送周期第几天/阶段/周期长度聚合信息。安装后在「已安装」点「打开周期记录」。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                        Spacer(Modifier.height(8.dp))
                    }

                    if (p.kind == "habit_tracker") {
                        Text("官方 Tier-1 功能插件：本地每日小习惯打卡（喝水/咖啡因上限/补剂/拉伸等，最多 20 个自定义习惯与每日目标），支持最近 7 天达标统计。数据只存本机 AppState，不联网、不进入 AI 上下文、不随分享/海报导出。安装后在「已安装」点「打开习惯打卡」。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (p.kind == "interval_timer") {
                        Text("官方 Tier-1 功能插件：HIIT / 循环训练间歇计时器（准备、训练、休息、轮数可调），纯本机运行、不读写训练/饮食数据。安装后在「已安装」点「打开间歇计时」。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (p.kind == "recipe_pack") {
                        Text("官方 Tier-1 功能插件：内置 ${p.recipes.size} 道食谱（高蛋白/低卡/素食/快手），含食材用量、做法步骤、估算热量与过敏原提示。安装后在「已安装」点「打开食谱」：查看详情、选择份量与餐次，确认后才记入今日饮食（可选同时存为常吃搭配）；热量为估算值，不联网。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (p.kind == "recovery_pack") {
                        Text("官方 Tier-1 功能插件：内置 ${p.recoveryFlows.size} 套引导式拉伸/放松流程（训练后全身、久坐肩颈、下背舒缓、睡前放松、跑后小腿），逐步计时并附红旗症状停止/就医提示；不自动写入训练或健康数据。安装后在「已安装」点「打开放松流程」。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (p.kind == "home_card") {
                        Text("官方 Tier-1 功能插件：包含 ${p.homeCards.size} 张首页速览卡（今日步数、饮水、训练、习惯、周期阶段）。安装并启用后自动显示在首页顶部（最多展示 4 张，无数据自动隐藏；周期卡仅在经期插件启用且已记录时显示阶段，不显示原始日期）。只读本机聚合、不联网、不进入 AI 上下文；停用/卸载即移除。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (p.kind == "report_block") {
                        Text("官方 Tier-1 功能插件：包含 ${p.reportBlocks.size} 个近 7 天聚合复盘块（训练组数、训练次数、蛋白达标天数、体重趋势、习惯达标率）。安装并启用后自动显示在汇报页；只读本机数据、不上传、不进入 AI 上下文，无数据的块自动隐藏，停用/卸载即移除。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (p.kind == "sdui_screen") {
                        val sc = p.sduiScreen
                        Text("SDUI 功能页：${sc?.title ?: "未命名"} · ${sc?.components?.size ?: 0} 个白名单组件（只读文本/指标/选项/按钮）。写入类按钮只能是 preview_* 预览动作，必须再次确认并经 FitCommandBus 单事务写入，顶部可一键撤销。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (p.kind == "calculator") {
                        Text("包含计算功能：", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                        if (p.specialRenderer == "plates") Text("• 交互式可视化杠铃挂片演示与每边挂片方案", fontSize = 12.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                        p.results.take(8).forEach { Text("• ${it.label}" + if (it.unit.isNotBlank()) " (${it.unit})" else "", fontSize = 12.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp)) }
                    }
                    if (p.kind == "plan_pack") {
                        Text("包含 ${p.plans.size} 个训练日课表（安装后放入「训练 → 训练日 → 自定义/插件包」，可继续编辑）：", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                        p.plans.take(8).forEach { Text("• ${it.name}（${it.exercises.size} 个动作）", fontSize = 12.sp, color = palette.onSurface, modifier = Modifier.padding(top = 3.dp)) }
                    }
                    if (p.kind == "meal_preset_pack") {
                        Text("包含 ${p.presets.size} 个搭配预设（安装后加入常吃搭配）：", fontSize = 12.sp, color = palette.onSurfaceVariant)
                        p.presets.take(6).forEach { Text("• ${it.name}（约 ${it.kcal.toInt()} kcal）", fontSize = 12.sp, color = palette.onSurface, modifier = Modifier.padding(top = 3.dp)) }
                    }
                    if (p.kind == "poster_theme") {
                        Text("配色与文字可读性预览：", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                        Spacer(Modifier.height(6.dp))
                        fun pc(k: String, fb: Long) = runCatching { Color(android.graphics.Color.parseColor(p.posterColors[k])) }.getOrDefault(Color(fb))
                        Surface(shape = RoundedCornerShape(10.dp), color = pc("bgStart", 0xFFF5F5F5)) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("本周训练汇报", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = pc("primaryText", 0xFF111111))
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(color = pc("cardBg", 0xFFFFFFFF), shape = RoundedCornerShape(6.dp), modifier = Modifier.weight(1f)) {
                                        Text("训练容量 8200kg", fontSize = 10.5.sp, color = pc("primaryText", 0xFF111111), modifier = Modifier.padding(6.dp))
                                    }
                                    Surface(color = pc("accentSoft", 0xFFE8F8F1), shape = RoundedCornerShape(6.dp)) {
                                        Text("完成 85%", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = pc("accentSoftText", 0xFF059669), modifier = Modifier.padding(6.dp))
                                    }
                                }
                            }
                        }
                    }
                    if (p.kind == "poster_theme") {
                    Text("安装后可在「我的 → 设置中心 → 外观与主题 → 海报配色」或「汇报 → 海报配色」一键选用；海报配色已支持持久保存。", fontSize = 11.5.sp, color = palette.accentSoftText, lineHeight = 16.sp)
                }
                if (p.kind == "theme_pack") {
                        Text("界面皮肤实时预览（安装后去「我的 → 主题皮肤」一键切换）：", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                        Spacer(Modifier.height(6.dp))
                        fun tc(k: String, fb: Long) = runCatching { Color(android.graphics.Color.parseColor(p.themeColors[k])) }.getOrDefault(Color(fb))
                        Surface(shape = RoundedCornerShape(12.dp), color = tc("background", 0xFFF5F6F8), border = BorderStroke(1.dp, tc("outline", 0xFFE5E7EB))) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(tc("heroBg", 0xFF17191F)).padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("训练大卡预览", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                    Text("主练 · 核心", fontSize = 10.sp, color = tc("accent", 0xFF10B981))
                                }
                                Surface(color = tc("surface", 0xFFFFFFFF), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("列表卡片文字", fontSize = 11.sp, color = tc("onSurface", 0xFF111111), modifier = Modifier.weight(1f))
                                        Surface(color = tc("buttonBg", 0xFF181B22), shape = RoundedCornerShape(6.dp)) {
                                            Text("开始训练", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = tc("buttonText", 0xFFFFFFFF), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (p.kind == "ai_prompt_pack") {
                        Text("分析风格侧重点：", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                        Text(p.promptAddition, fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
                        Text("（已追加宿主营养安全提醒；第三方风格仍可能影响 AI 措辞，请核对建议）", fontSize = 10.5.sp, color = palette.accentSoftText, modifier = Modifier.padding(top = 4.dp))
                    }
                    if (inst != null) {
                        Spacer(Modifier.height(10.dp))
                        Text("本机当前安装版本：v${inst.version}（${if (inst.enabled) "启用中" else "已停用"}）", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = { reportReason = "其他"; reportDetail = ""; reportTargetId = p.id; detailPkgId = null },
                        contentPadding = PaddingValues(0.dp)
                    ) { Text("举报该插件（仅本机记录，不自动上传）", fontSize = 11.5.sp, color = FitRed) }
                }
            },
            confirmButton = {
                when {
                    inst == null -> PrimaryButton(
                        onClick = {
                            repo.installPluginPackage(p).fold({ toast(it) }, { e -> toast("安装失败：${e.message}") })
                            detailPkgId = null
                        },
                        enabled = trustErr == null && review.level != "blocked" && revocation?.severity != "block",
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("确认安装", fontWeight = FontWeight.SemiBold) }
                    inst.version != p.version -> PrimaryButton(
                        onClick = {
                            repo.installPluginPackage(p).fold({ toast("已更新到 v${p.version}") }, { e -> toast("更新失败：${e.message}") })
                            detailPkgId = null
                        },
                        enabled = trustErr == null && review.level != "blocked" && revocation?.severity != "block",
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("确认更新到 v${p.version}", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                    else -> PrimaryButton(
                        onClick = { tab = "installed"; detailPkgId = null },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("去已安装管理", fontSize = 12.5.sp) }
                }
            },
            dismissButton = { TextButton(onClick = { detailPkgId = null }) { Text("关闭") } }
        )
    }

    // G4.3: local complaint/report dialogs (report entry in detail dialog + local report log + copyable text)
    val reportPkg = reportTargetId?.let { id -> catalog.firstOrNull { it.id == id } ?: state.installedPlugins.firstOrNull { it.id == id } }
    if (reportPkg != null) {
        AlertDialog(
            onDismissRequest = { reportTargetId = null },
            title = { Text("举报插件「${reportPkg.name}」", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("版本 v${reportPkg.version} · 类型 ${kindLabel(reportPkg.kind)}", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                    Text("举报内容只保存在本机并生成可复制文本，不会自动上传。如需正式投诉，请在「举报记录」复制举报信息并通过官方仓库或维护者渠道提交；问题版本下架由市场吊销清单控制。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    Text("举报原因", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                    HorizontalChipRow {
                        com.personal.fitlog.core.plugin.PluginReportPolicy.REASONS.forEach { r -> ChoiceChipSimple(r, reportReason == r, { reportReason = r }) }
                    }
                    SoftTextField(
                        value = reportDetail, onValueChange = { reportDetail = it.take(200) },
                        label = { Text("补充说明（可选，≤200 字）") },
                        singleLine = false, maxLines = 4, modifier = Modifier.fillMaxWidth().heightIn(min = 84.dp)
                    )
                }
            },
            confirmButton = {
                PrimaryButton(
                    onClick = {
                        repo.reportPlugin(reportPkg, reportReason, reportDetail).fold({ toast(it) }, { e -> toast("举报记录保存失败：${e.message}") })
                        reportTargetId = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("记录举报", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { reportTargetId = null }) { Text("取消") } }
        )
    }
    if (showReports) {
        AlertDialog(
            onDismissRequest = { showReports = false },
            title = { Text("我的插件举报记录（${state.pluginReports.size}）", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.pluginReports.isEmpty()) {
                        Text("还没有举报记录。在插件详情底部点「举报该插件」可记录本地举报。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                    } else {
                        Text("举报只保存在本机、不自动上传；可复制举报信息后通过官方仓库或维护者渠道提交。问题版本由市场 revocations.json 下架并触发客户端停用/回滚提示。", fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                        state.pluginReports.forEach { r ->
                            Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("${r.pluginName} v${r.version} · ${r.reason}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                                    if (r.detail.isNotBlank()) Text(r.detail, fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                                    Text("记录时间：${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(r.createdAtMs))}" + if (r.packageSha256.isNotBlank()) " · SHA ${r.packageSha256.take(12)}…" else "", fontSize = 10.sp, color = palette.onSurfaceVariant)
                                    Text("复制本条", fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText, modifier = Modifier.clickable {
                                        clipboard.setText(AnnotatedString(com.personal.fitlog.core.plugin.PluginReportPolicy.reportToText(r)))
                                        toast("已复制该条举报信息")
                                    }.padding(top = 2.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                PrimaryButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(com.personal.fitlog.core.plugin.PluginReportPolicy.reportsToText(state.pluginReports)))
                        toast("已复制全部举报信息")
                    },
                    enabled = state.pluginReports.isNotEmpty(), shape = RoundedCornerShape(12.dp)
                ) { Text("复制全部", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                Row {
                    if (state.pluginReports.isNotEmpty()) {
                        TextButton(onClick = { repo.clearPluginReports(); toast("已清空举报记录") }) { Text("清空", color = FitRed) }
                    }
                    TextButton(onClick = { showReports = false }) { Text("关闭") }
                }
            }
        )
    }

    // Uninstall dialog derived from latest installed state (never stale)
    val uninstallPkg = uninstallTargetId?.let { id -> state.installedPlugins.firstOrNull { it.id == id } }
    LaunchedEffect(uninstallTargetId, uninstallPkg) {
        if (uninstallTargetId != null && uninstallPkg == null) {
            uninstallTargetId = null
            removeImported = false
        }
    }
    uninstallPkg?.let { p ->
        val ownedCount = when (p.kind) {
            "plan_pack" -> state.plans.count { it.originPluginId == p.id }
            "meal_preset_pack" -> state.mealPresets.count { it.originPluginId == p.id }
            else -> 0
        }
        val modifiedOwnedCount = if (p.kind == "plan_pack") state.plans.count { it.originPluginId == p.id && it.userModified } else 0
        AlertDialog(
            onDismissRequest = { uninstallTargetId = null },
            title = { Text("卸载插件「${p.name}」？", fontSize = 16.sp) },
            text = {
                Column {
                    Text(
                        if (ownedCount > 0) "这个插件曾导入 $ownedCount 项内容到你的计划或饮食预设。"
                        else "卸载后该插件提供的专属功能会从对应入口移除，可随时从插件市场重新安装。",
                        fontSize = 12.5.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp
                    )
                    if (ownedCount > 0) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { removeImported = !removeImported }) {
                            Checkbox(checked = removeImported, onCheckedChange = { removeImported = it })
                            Text("同时删除它导入的课表和饮食预设（不勾选则保留）", fontSize = 11.5.sp, color = palette.onSurface)
                        }
                        if (modifiedOwnedCount > 0) {
                            Text("其中 $modifiedOwnedCount 套课表你手动修改过，即使勾选删除也会为你保留，绝不误删你的改动。", fontSize = 11.sp, color = palette.accentSoftText, lineHeight = 16.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (repo.isWriteBlocked) {
                            toast("当前处于数据保护模式，请先恢复备份")
                        } else {
                            repo.uninstallPluginPackage(p.id, removeImported)
                            toast("已卸载「${p.name}」")
                        }
                        uninstallTargetId = null
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FitRed)
                ) { Text("确认卸载", color = Color.White) }
            },
            dismissButton = { TextButton(onClick = { uninstallTargetId = null }) { Text("取消") } }
        )
    }

    if (showRepoDialog) {
        var repoInputErr by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!remoteLoading) showRepoDialog = false },
            modifier = Modifier.imePadding(),
            title = { Text("插件源管理", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text("内置官方离线源始终可用，且不会被自定义源覆盖。你可以添加自己或社区托管的 HTTPS 插件仓库 JSON 地址（内容为插件数组或 {\"plugins\":[...]}）。请只添加你信任来源的地址。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                    Spacer(Modifier.height(10.dp))
                    SoftTextField(
                        value = repoUrlInput, onValueChange = { repoUrlInput = it },
                        label = { Text("远程插件仓库 URL（留空则恢复纯官方源）") },
                        placeholder = { Text("https://.../fitlog-plugins.json", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    if (repoInputErr.isNotBlank()) Text(repoInputErr, color = FitRed, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                PrimaryButton(
                    enabled = !remoteLoading,
                    onClick = {
                        val url = repoUrlInput.trim()
                        val httpUrl = if (url.isNotEmpty()) url.toHttpUrlOrNull() else null
                        if (url.isNotEmpty() && (httpUrl == null || httpUrl.scheme != "https" || httpUrl.host.isBlank())) {
                            repoInputErr = "为保护来源安全，插件源 URL 须为有效的 https:// 地址"
                            return@PrimaryButton
                        }
                        if (url.isBlank()) {
                            remotePlugins = emptyList()
                            scope.launch(Dispatchers.IO) { runCatching { remoteCacheFile.delete() } }
                            repo.updateSettings { it.copy(marketRepoUrl = "") }
                            showRepoDialog = false
                            toast("已恢复纯内置官方源")
                        } else {
                            remoteLoading = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val client = OkHttpClient.Builder()
                                            .connectTimeout(10, TimeUnit.SECONDS)
                                            .readTimeout(15, TimeUnit.SECONDS)
                                            .callTimeout(20, TimeUnit.SECONDS)
                                            .followSslRedirects(false) // disallow cross-protocol https->http redirect
                                            .build()
                                        val req = Request.Builder().url(httpUrl!!).get().build()
                                        val valid = client.newCall(req).execute().use { resp ->
                                            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                                            if (resp.request.url.scheme != "https") throw IllegalStateException("插件源发生了非 HTTPS 跳转，已拒绝")
                                            val bytes = BackupManager.readStreamBounded(resp.body?.byteStream(), 2 * 1024 * 1024)
                                            val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").trim()
                                            val list = parsePluginListFromText(text)
                                            list.filter { runCatching { PluginValidator.validate(PluginValidator.normalizeForKind(it)); true }.getOrDefault(false) }
                                                .map { PluginValidator.normalizeForKind(it) }
                                                .filterNot { it.id in officialIds }
                                                .take(200)
                                        }
                                        // Persist cache atomically to private file (compact encodeDefaults=false)
                                        val tmp = File(context.filesDir, "fitlog_remote_plugins_cache.json.tmp")
                                        tmp.writeText(marketJson.encodeToString(ListSerializer(PluginPackage.serializer()), valid), Charsets.UTF_8)
                                        if (!tmp.renameTo(remoteCacheFile)) {
                                            tmp.copyTo(remoteCacheFile, overwrite = true)
                                            tmp.delete()
                                        }
                                        valid
                                    }
                                }
                                remoteLoading = false
                                res.onSuccess { valid ->
                                    remotePlugins = valid
                                    repo.updateSettings { it.copy(marketRepoUrl = url) } // save URL only after successful fetch
                                    showRepoDialog = false
                                    toast("插件源拉取成功，新增可用插件 ${valid.size} 个")
                                }.onFailure { e ->
                                    toast("拉取失败：${e.message}（原有插件与内置源不受影响）")
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(if (remoteLoading) "拉取中..." else "保存并拉取") }
            },
            dismissButton = { TextButton(onClick = { showRepoDialog = false }, enabled = !remoteLoading) { Text("取消") } }
        )
    }

    // V2.15.0 (G4.2): official Tier-1 cycle_tracker full-screen local screen (host-controlled sensitive data)
    if (showCycleTracker) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showCycleTracker = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = palette.background) {
                CycleTrackerScreen(state = state, app = app, onBack = { showCycleTracker = false }, toast = toast)
            }
        }
    }

    if (showHabitTracker) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showHabitTracker = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = palette.background) {
                HabitTrackerScreen(state = state, app = app, onBack = { showHabitTracker = false }, toast = toast)
            }
        }
    }
    if (showIntervalTimer) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showIntervalTimer = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = palette.background) {
                IntervalTimerScreen(onBack = { showIntervalTimer = false })
            }
        }
    }

    if (showRecipePack) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showRecipePack = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = palette.background) {
                RecipePackScreen(state = state, app = app, onBack = { showRecipePack = false }, toast = toast)
            }
        }
    }
    if (showRecoveryPack) {
        val rp = state.installedPlugins.firstOrNull { it.id == "recovery_pack" }
        if (rp != null) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { showRecoveryPack = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = palette.background) {
                    RecoveryPackScreen(plugin = rp, onBack = { showRecoveryPack = false })
                }
            }
        } else {
            LaunchedEffect(Unit) { showRecoveryPack = false; toast("请先安装恢复流程插件") }
        }
    }

    // V2.15.0 (G4.2): host-rendered SDUI plugin screen with preview-confirm + persistent undo
    sduiPluginId?.let { pid ->
        val plugin = catalog.firstOrNull { it.id == pid } ?: state.installedPlugins.firstOrNull { it.id == pid }
        if (plugin != null && plugin.sduiScreen != null) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { sduiPluginId = null },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = palette.background) {
                    SduiScreenView(
                        state = state, app = app, plugin = plugin,
                        onBack = { sduiPluginId = null },
                        toast = toast,
                        onNavigate = { act -> toast("已关闭插件页：请从底部导航进入「${act.removePrefix("open_")}」对应页面") }
                    )
                }
            }
        } else {
            LaunchedEffect(pid) { sduiPluginId = null; toast("该插件没有可渲染的 SDUI 屏幕") }
        }
    }
}
