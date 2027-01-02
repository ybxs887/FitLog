package com.personal.fitlog.ui.train

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.InsightEngine
import com.personal.fitlog.core.TrainingInsights
import com.personal.fitlog.core.WorkoutPrDetector
import com.personal.fitlog.core.SeedData
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

@Composable
fun HistoryReviewView(
    state: AppState,
    app: FitApplication,
    toast: (String) -> Unit,
    onOpenDiet: () -> Unit = {},
    onOpenPlans: () -> Unit = {},
    onAskCoach: (String) -> Unit = {},
    onOpenToday: () -> Unit = {}
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    var filterOnlyNew by remember { mutableStateOf(false) }
    var expandedIds by remember { mutableStateOf(setOf<String>()) }
    var deleteTarget by remember { mutableStateOf<String?>(null) }
    var saveTemplateFor by remember { mutableStateOf<com.personal.fitlog.model.WorkoutSession?>(null) }
    var showBackfillDialog by remember { mutableStateOf(false) }
    var showFixes by rememberSaveable { mutableStateOf(false) }
    var detailRecordLib by remember { mutableStateOf<LibraryExercise?>(null) }
    val library = remember(state.customExercises) { app.repo.allLibrary() }
    fun libForRecord(libId: String, name: String): LibraryExercise? =
        library.firstOrNull { it.id == libId && libId.isNotBlank() }
            ?: library.firstOrNull { it.name == name }
    var posterForHistory by remember { mutableStateOf<com.personal.fitlog.model.CheckInItem?>(null) }
    var posterBmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var posterLoading by remember { mutableStateOf(false) }
    var redoConfirm by remember { mutableStateOf<com.personal.fitlog.model.WorkoutSession?>(null) }
    var showAllInsights by remember { mutableStateOf(false) }
    var historyView by rememberSaveable { mutableStateOf("list") }
    var calendarMonth by remember { mutableStateOf(java.time.YearMonth.now()) }
    var calendarSelectedDate by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    fun doRedo(sess: com.personal.fitlog.model.WorkoutSession) {
        val ok = repo.loadDraftFromHistory(sess.id)
        if (ok) {
            toast("已载入「${sess.planName.take(16)}」为今日草稿，可调整后开始勾组")
            onOpenToday()
        } else toast("这条记录没有可载入的动作")
    }

    fun requestRedo(sess: com.personal.fitlog.model.WorkoutSession) {
        val hasChecked = state.draft?.exercises?.any { e -> e.sets.any { it.done } } == true
        if (hasChecked) redoConfirm = sess else doRedo(sess)
    }

    LaunchedEffect(posterForHistory) {
        val item = posterForHistory
        posterBmp = null
        if (item != null) {
            posterLoading = true
            try {
                val bmp = runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val themes = com.personal.fitlog.share.PosterRenderer.themesFor(state.installedPlugins)
                        val th = themes.firstOrNull { it.id == state.settings.posterThemeId } ?: themes.first()
                        com.personal.fitlog.share.PosterRenderer.renderCheckInPoster(context, item, th)
                    }
                }.getOrNull()
                if (posterForHistory?.id == item.id) {
                    posterBmp = bmp
                    posterLoading = false
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                posterLoading = false
            }
        } else {
            posterLoading = false
        }
    }

    val balance = Engine.muscleBalance(state.history, 14, LocalDate.now())
    val pushSets = balance["推(胸/肩/三头)"] ?: 0
    val pullSets = balance["拉(背/后束/二头)"] ?: 0
    val insightReport = remember(state.history, state.nutritionDays, state.plans, state.bodyScans, state.settings) {
        InsightEngine.build(state)
    }

    val visibleHistory = state.history
        .filter { !filterOnlyNew || !it.fromSeed }
        .sortedByDescending { it.endEpochMs }
    val calendarData = remember(state.history, calendarMonth, filterOnlyNew) {
        com.personal.fitlog.core.HistoryCalendarEngine.month(state.history, calendarMonth, excludeSeed = filterOnlyNew)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 4.dp)
    ) {
        item(key = "history_single_header") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("训练历史（${visibleHistory.size}）", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface)
                TonalButton(onClick = { showBackfillDialog = true }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                    Text("+ 补记训练", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        // V2.15.0 (G2.2 AI-2): weekly proactive review card — max 1 per page, local rules/offline, collapsible
        item(key = "ai_proactive_review") {
            val insight = remember(state) {
                com.personal.fitlog.core.ai.ProactiveInsightEngine.buildForPage(
                    state, com.personal.fitlog.core.ai.ProactiveInsightEngine.PAGE_REVIEW
                )
            }
            if (insight != null) {
                com.personal.fitlog.ui.common.AiProactiveInsightCard(insight = insight, onAction = { act ->
                    when (act.actionType) {
                        com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_COACH -> onAskCoach(
                            act.actionTarget.ifBlank { "请复盘我近 4 周训练与饮食记录，指出最值得改的一点。" }
                        )
                        com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_DIET -> onOpenDiet()
                        com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_PLANS -> onOpenPlans()
                        com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_TRAIN,
                        com.personal.fitlog.core.ai.ProactiveInsightEngine.ACTION_REVIEW -> onOpenToday()
                        else -> Unit
                    }
                })
            }
        }

        if (state.seededBaseline) {
            item(key = "history_seed_filter") {
                HorizontalChipRow {
                    ChoiceChipSimple("全部记录", !filterOnlyNew, { filterOnlyNew = false })
                    ChoiceChipSimple("排除基线导入", filterOnlyNew, { filterOnlyNew = true })
                }
            }
        }

        item(key = "history_view_switch") {
            SegmentedControl(
                options = listOf("list" to "列表", "calendar" to "月历明细"),
                selectedKey = historyView,
                onSelect = { historyView = it }
            )
        }

        if (historyView == "calendar") {
            item(key = "history_calendar") {
                HistoryCalendarMonthCard(
                    month = calendarMonth, calendar = calendarData,
                    selectedDate = calendarSelectedDate,
                    onPrev = { calendarMonth = calendarMonth.minusMonths(1); calendarSelectedDate = null },
                    onNext = { calendarMonth = calendarMonth.plusMonths(1); calendarSelectedDate = null },
                    onSelectDate = { calendarSelectedDate = it },
                    onOpenInList = { ids ->
                        expandedIds = expandedIds + ids
                        historyView = "list"
                    }
                )
            }
        } else {
        if (visibleHistory.isEmpty()) {
            item { SectionCard { EmptyBoxHint("还没有训练记录。去「今日训练」勾选几组并归档，或点右上角「+ 补记训练」补记漏记训练吧") } }
        }

        // 训练历史列表优先展示，统计与科普下移
        items(visibleHistory, key = { it.id }) { s ->
            val expanded = s.id in expandedIds
            val prInfos = remember(s.id, state.history) { WorkoutPrDetector.detectRecordPrs(s, state.history) }
            val prCount = prInfos.count { it.badge != null }
            val slices = remember(s.id, s.records) { WorkoutPrDetector.patternBreakdown(s.records) }
            SectionCard {
                Column(modifier = Modifier.animateContentSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { expandedIds = if (expanded) expandedIds - s.id else expandedIds + s.id },
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                                Text(s.date, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                                Spacer(Modifier.width(6.dp))
                                if (s.fromSeed) TagPill("基线导入", bg = MaterialTheme.colorScheme.surfaceVariant) else if (s.date == LocalDate.now().toString()) TagPill("今天", bg = LocalFitPalette.current.accentSoft, fg = LocalFitPalette.current.accentSoftText)
                                if (s.hcRecordId.isNotEmpty()) {
                                    Spacer(Modifier.width(4.dp))
                                    TagPill("已同步健康服务", bg = LocalFitPalette.current.accentSoft, fg = LocalFitPalette.current.accentSoftText)
                                }
                                if (prCount > 0) {
                                    Spacer(Modifier.width(4.dp))
                                    TagPill(
                                       "PR ×$prCount",
                                        bg = if (palette.isDark) Color(0xFF451A03) else Color(0xFFFEF3C7),
                                        fg = if (palette.isDark) Color(0xFFFCD34D) else Color(0xFFB45309)
                                    )
                                }
                            }
                            Text(s.planName, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (s.records.isNotEmpty()) {
                                val previewNames = s.records.take(3).joinToString(" · ") { it.name }
                                Text(
                                    if (s.records.size > 3) "$previewNames 等 ${s.records.size} 个动作" else previewNames,
                                    fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            if (slices.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 5.dp).height(5.dp).clip(RoundedCornerShape(3.dp))
                                ) {
                                    slices.forEach { sl ->
                                        Box(
                                            modifier = Modifier.weight(sl.sets.toFloat().coerceAtLeast(0.1f)).fillMaxHeight()
                                                .background(patternColor(sl.pattern))
                                        )
                                    }
                                }
                                Text(
                                    slices.joinToString(" · ") { "${it.label} ${it.sets}" },
                                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${s.volumeKg.toInt()} kg", fontSize = 13.5.sp, fontWeight = FontWeight.Black, color = LocalFitPalette.current.accentSoftText)
                                Icon(if (expanded) androidx.compose.material.icons.Icons.Default.ExpandLess else androidx.compose.material.icons.Icons.Default.ExpandMore, contentDescription = if (expanded) "收起明细" else "展开明细", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                            Text("${s.totalSets}组 · ${s.durationSec / 60}分" + (if (s.avgHeartRate != null) " · 心率 ${s.avgHeartRate}" else ""), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    if (expanded) {
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        if (s.cardioNote.isNotBlank()) Text("有氧：${s.cardioNote}", fontSize = 11.5.sp, color = LocalFitPalette.current.accentSoftText, modifier = Modifier.padding(top = 6.dp))
                        if (s.notes.isNotBlank()) Text("备注：${s.notes}", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                        // V2.4.1 富卡片二期：同训练日最近 6 次容量趋势小图
                        val samePlanSessions = remember(s.id, state.history) {
                            state.history.filter { !it.fromSeed && (if (s.planId.isNotBlank()) it.planId == s.planId else it.planName == s.planName) }
                                .sortedWith(compareBy({ it.date }, { it.endEpochMs })).takeLast(6)
                        }
                        if (samePlanSessions.size >= 2) {
                            val vals = samePlanSessions.map { it.volumeKg.toFloat() }
                            val firstV = samePlanSessions.first().volumeKg
                            val lastV = samePlanSessions.last().volumeKg
                            val deltaPct = if (firstV > 0) ((lastV - firstV) / firstV * 100.0) else null
                            Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("同训练日最近 ${samePlanSessions.size} 次容量趋势", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                                        Text(
                                           "${firstV.toInt()} → ${lastV.toInt()} kg" + (deltaPct?.let { " · ${if (it >= 0) "↑" else "↓"} ${kotlin.math.abs(it).toInt()}%" } ?: ""),
                                            fontSize = 11.5.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    VolumeSparkline(values = vals, modifier = Modifier.width(108.dp).height(34.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton(
                            onClick = { requestRedo(s) },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) { Text(" 再练一次（载入为新草稿）", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                        Spacer(Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TonalButton(
                                onClick = {
                                    posterForHistory = com.personal.fitlog.model.CheckInItem(
                                        id = "prev_${s.id}", type = "workout", date = s.date, timeMs = s.endEpochMs,
                                        title = s.planName, note = s.cardioNote.ifBlank { s.notes },
                                        volumeKg = s.volumeKg.toInt(), durationSec = s.durationSec, setsDone = s.totalSets
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) { Text(" 生成海报发教练", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                            TonalButton(
                                onClick = { saveTemplateFor = s },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) { Text(" 存为训练日模板", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText, maxLines = 1) }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { deleteTarget = s.id }) { Text("删除此条记录", color = FitRed, fontSize = 11.5.sp) }
                        }
                    }
                }
            }
        }

        // V2.4 / V2.13.0: 数据洞察提权 + Top 2 摘要 + 查看全部；近14天部位分布合并进同一卡片，移除重复肌群平衡卡
        }

        item(key = "data_insights") {
            SectionCard {
                SectionTitle(
                   "你的数据洞察",
                    subtitle = if (insightReport.hasEnoughData) insightReport.guidance else "离线规则引擎 · 只基于你的本机真实记录"
                ) {
                    if (insightReport.hasEnoughData) {
                        TagPill("${insightReport.insights.size} 条", bg = palette.accentSoft, fg = palette.accentSoftText)
                    } else {
                        TagPill("待积累", bg = palette.surfaceAlt, fg = palette.onSurfaceVariant)
                    }
                }
                if (!insightReport.hasEnoughData) {
                    Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("你的专属复盘正在积累数据", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                            Spacer(Modifier.height(4.dp))
                            Text(insightReport.guidance, fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                        }
                    }
                } else {
                    val shownInsights = if (showAllInsights) insightReport.insights else insightReport.insights.take(2)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        shownInsights.forEachIndexed { idx, ins ->
                            Surface(
                                color = if (idx == 0) palette.accentSoft.copy(alpha = 0.55f) else palette.surfaceAlt,
                                shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TagPill(ins.label, bg = palette.surface, fg = palette.accentSoftText)
                                        if (idx == 0) TagPill("优先", bg = palette.accentSoftText, fg = palette.surface)
                                        Text(ins.title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, lineHeight = 17.sp)
                                    }
                                    Text("依据：${ins.evidence}", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp))
                                    Text("建议：${ins.suggestion}", fontSize = 11.5.sp, color = palette.onSurface, lineHeight = 17.sp, modifier = Modifier.padding(top = 3.dp))
                                    if (ins.actionType.isNotBlank()) {
                                        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                                            TonalButton(
                                                onClick = {
                                                    when (ins.actionType) {
                                                        InsightEngine.ACTION_DIET -> onOpenDiet()
                                                        InsightEngine.ACTION_PLANS -> onOpenPlans()
                                                        InsightEngine.ACTION_COACH -> onAskCoach(
                                                            ins.actionTarget.ifBlank { "请结合我的最近训练、饮食与体测数据，帮我做一次复盘并给出下周调整建议。" }
                                                        )
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                                            ) { Text(ins.actionLabel.ifBlank { "查看" } + " ›", fontSize = 11.5.sp, color = palette.accentSoftText) }
                                        }
                                    }
                                }
                            }
                        }
                        if (insightReport.insights.size > 2) {
                            TextButton(
                                onClick = { showAllInsights = !showAllInsights },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    if (showAllInsights) "收起，只看优先的 2 条 ▴" else "查看全部 ${insightReport.insights.size} 条洞察 ▾",
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText
                                )
                            }
                        }
                    }
                }

                // V2.13.0: 近 14 天训练部位分布（原独立「肌群平衡」卡合并至此，避免与上方推拉洞察重复）
                if (balance.values.any { it > 0 }) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = palette.outline.copy(alpha = 0.5f), thickness = 0.6.dp)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("近 14 天训练部位分布（正式组数）", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        if (pushSets + pullSets > 0) {
                            val ratioTxt = if (pullSets > 0) "${Engine.formatNum(pushSets.toDouble() / pullSets, 1)} : 1" else "仅推类"
                            Text("推:拉 = $ratioTxt", fontSize = 11.5.sp, color = if (pullSets >= pushSets * 0.8) palette.accentSoftText else (if (palette.isDark) Color(0xFFFCD34D) else Color(0xFFB45309)))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    val maxV = balance.values.maxOrNull()?.coerceAtLeast(10) ?: 10
                    balance.forEach { (k, v) ->
                        val col = when {
                            k.startsWith("推") && pushSets > pullSets * 1.5 -> FitRed
                            k.startsWith("拉") -> FitGreen
                            else -> FitBlue
                        }
                        FitProgressBar(k, "${v} 组", v.toFloat() / maxV, col)
                    }
                }
            }
        }

        if (state.seededBaseline) {
            item {
                SectionCard {
                    val doneCount = SeedData.FIXES.count { it.first in state.fixesDone }
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { showFixes = !showFixes },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("新手科普 · 阶段纠偏清单", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Text("早期基线阶段的通用行动原则，非实时数据洞察（点开查看）", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 15.sp)
                        }
                        Spacer(Modifier.width(6.dp))
                        TagPill("$doneCount/${SeedData.FIXES.size}", bg = LocalFitPalette.current.accentSoft, fg = LocalFitPalette.current.accentSoftText)
                        Icon(
                            if (showFixes) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (showFixes) "收起纠偏清单" else "展开纠偏清单",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)
                        )
                    }
                    if (showFixes) {
                        Spacer(Modifier.height(6.dp))
                        SeedData.FIXES.forEach { (id, title, body) ->
                            val checked = id in state.fixesDone
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).clickable { repo.toggleFix(id) },
                                color = if (checked) LocalFitPalette.current.accentSoft else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
                                    Checkbox(checked = checked, onCheckedChange = { repo.toggleFix(id) }, modifier = Modifier.size(22.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = if (checked) LocalFitPalette.current.accentSoftText else MaterialTheme.colorScheme.onSurface)
                                        Text(body, fontSize = 11.5.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
                                    }
                                }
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

    if (showBackfillDialog) {
        BackfillWorkoutDialog(
            state = state,
            onDismiss = { showBackfillDialog = false },
            onConfirm = { date, plan ->
                runCatching { repo.logPastWorkout(date, plan) }
                    .onSuccess {
                        showBackfillDialog = false
                        toast("已补记 $date 的「${plan.name}」训练记录！")
                    }
                    .onFailure { e -> toast("补记失败：${e.message}") }
            }
        )
    }

    if (posterForHistory != null) {
        PosterPreviewDialog(
            bitmap = posterBmp, loading = posterLoading,
            title = "训练历史海报", shareTextContent = "教练好！这是那天的训练记录：${posterForHistory?.title ?: ""}",
            onDismiss = { posterForHistory = null; posterBmp = null; posterLoading = false }, toast = toast
        )
    }

    saveTemplateFor?.let { sess ->
        var tplName by remember(sess.id) { mutableStateOf("${sess.planName.take(20)}·${sess.date.takeLast(5)}") }
        SafeFormDialog(
            title = "把这次实战存为训练日模板",
            onDismiss = { saveTemplateFor = null },
            confirmText = "保存模板",
            dismissText = "取消",
            onConfirm = {
                val base = TrainingInsights.sessionToPlanTemplate(sess, tplName)
                if (base.exercises.isNotEmpty()) {
                    val uniqueName = com.personal.fitlog.core.PlanStandards.uniqueName(base.name, state.plans.map { it.name })
                    val p = base.copy(name = uniqueName)
                    repo.savePlanTemplate(p)
                    toast("已存为训练日模板「${p.name}」（${p.exercises.size} 个动作），在「训练 → 训练日」中可查看和开练")
                    saveTemplateFor = null
                } else toast("该记录没有可转换的训练动作")
            },
            fillFraction = 0.6f
        ) {
            Text("将提取 ${sess.date} 这天的动作、实际完成组数与常用重量生成新模板（不修改现有课表，也不影响当前训练草稿）。", fontSize = 12.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            SoftTextField(value = tplName, onValueChange = { tplName = it.take(40) }, label = { Text("模板名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }

    deleteTarget?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除这条训练历史？") },
            text = { Text("删除后这条记录不再计入历史与统计。") },
            confirmButton = {
                Button(onClick = { repo.deleteHistory(id); deleteTarget = null; toast("已删除该条历史") }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }

    redoConfirm?.let { sess ->
        AlertDialog(
            onDismissRequest = { redoConfirm = null },
            title = { Text("覆盖当前未归档训练？", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = { Text("当前草稿还有已勾选但未归档的组。载入「${sess.planName.take(18)}」（${sess.date}）作为新草稿会覆盖这些勾选；已归档历史不受影响。", fontSize = 13.sp, lineHeight = 19.sp) },
            confirmButton = { PrimaryButton(onClick = { redoConfirm = null; doRedo(sess) }, shape = RoundedCornerShape(12.dp)) { Text("覆盖并载入") } },
            dismissButton = { TextButton(onClick = { redoConfirm = null }) { Text("取消") } }
        )
    }
}

private fun patternColor(pattern: String): Color = when (pattern) {
   "push" -> Color(0xFFEF4444)
   "pull" -> FitGreen
   "legs" -> FitBlue
   "core" -> Color(0xFFF59E0B)
   "cardio" -> Color(0xFF8B5CF6)
    else -> Color(0xFF94A3B8)
}

@Composable
private fun VolumeSparkline(values: List<Float>, modifier: Modifier = Modifier) {
    val palette = LocalFitPalette.current
    val lineColor = palette.accentSoftText
    val fillColor = palette.accent.copy(alpha = 0.18f)
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val minV = values.minOrNull() ?: 0f
        val maxV = values.maxOrNull() ?: 1f
        val span = (maxV - minV).coerceAtLeast(1f)
        val w = size.width
        val h = size.height
        val padY = 4f
        val pts = values.mapIndexed { i, v ->
            Offset(x = w * i / (values.size - 1), y = h - padY - ((v - minV) / span) * (h - padY * 2))
        }
        val path = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
        }
        val fill = Path().apply {
            addPath(path)
            lineTo(pts.last().x, h)
            lineTo(pts.first().x, h)
            close()
        }
        drawPath(fill, color = fillColor)
        drawPath(path, color = lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color = lineColor, radius = 3.dp.toPx(), center = pts.last())
    }
}

private fun LogicV2ActiveDays(state: AppState): Set<String> = com.personal.fitlog.core.LogicV2.activeDates(state)

@Composable
private fun HistoryCalendarMonthCard(
    month: java.time.YearMonth,
    calendar: com.personal.fitlog.core.HistoryCalendarMonth,
    selectedDate: String?,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSelectDate: (String) -> Unit,
    onOpenInList: (Set<String>) -> Unit
) {
    val palette = LocalFitPalette.current
    val engine = com.personal.fitlog.core.HistoryCalendarEngine
    val selectedDay = calendar.days.firstOrNull { it.date == selectedDate && it.sessionCount > 0 }
    SectionCard(contentPadding = PaddingValues(12.dp)) {
        Column {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onPrev, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("‹ 上月", fontSize = 12.sp, color = palette.accentSoftText) }
                Text("${month.year}年${month.monthValue}月", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                TextButton(onClick = onNext, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("下月 ›", fontSize = 12.sp, color = palette.accentSoftText) }
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("一", "二", "三", "四", "五", "六", "日").forEach { w ->
                    Text(w, fontSize = 11.sp, color = palette.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(4.dp))
            val cells: List<com.personal.fitlog.core.HistoryCalendarDay?> = List(calendar.leadingBlanks) { null } + calendar.days
            cells.chunked(7).forEach { week ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    week.forEach { day ->
                        if (day == null) {
                            Spacer(Modifier.weight(1f).height(66.dp))
                        } else {
                            val active = day.sessionCount > 0
                            val selected = selectedDate == day.date
                            val isToday = day.date == LocalDate.now().toString()
                            // V2.30: fixed 3-line cell (date / volume / first plan tag) so the tag is never clipped after the 11sp font floor.
                            Column(
                                modifier = Modifier.weight(1f).height(68.dp).clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (active) palette.accentSoft.copy(alpha = if (palette.isDark) 0.55f else 0.85f)
                                        else palette.surfaceAlt.copy(alpha = 0.45f)
                                    )
                                    .then(
                                        when {
                                            selected -> Modifier.border(1.5.dp, palette.onSurface, RoundedCornerShape(8.dp))
                                            isToday -> Modifier.border(1.5.dp, palette.accent, RoundedCornerShape(8.dp))
                                            else -> Modifier
                                        }
                                    )
                                    .clickable(enabled = active) { onSelectDate(day.date) }
                                    .padding(horizontal = 1.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Top
                            ) {
                                Text(day.dayOfMonth.toString(), fontSize = 11.sp, lineHeight = 13.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, color = if (active) palette.onSurface else palette.onSurfaceVariant, maxLines = 1)
                                if (active) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        engine.shortVolume(day.volumeKg) + if (day.sessionCount > 1) "×${day.sessionCount}" else "",
                                        fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(1.dp))
                                    Text(
                                        day.tags.firstOrNull().orEmpty(),
                                        fontSize = 11.sp, lineHeight = 13.sp, color = palette.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                    if (week.size < 7) repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(3.dp))
            }
            Spacer(Modifier.height(6.dp))
            if (selectedDay != null) {
                Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${selectedDay.date.takeLast(5).replace("-", "月")}日 · ${selectedDay.sessionCount} 次训练 · 容量 ${selectedDay.volumeKg} kg · ${selectedDay.totalSets} 组",
                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.weight(1f)
                            )
                            Text(
                                "列表查看 ›", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onOpenInList(selectedDay.sessionIds.toSet()) }.padding(4.dp)
                            )
                        }
                        Text("当天安排：${selectedDay.tags.joinToString(" / ")}", fontSize = 11.sp, color = palette.onSurfaceVariant)
                    }
                }
            } else {
                Text("点有记录的日期查看当天明细；格内数字为当日训练容量（kg），一天多练会显示多个计划短标签。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
            }
        }
    }
}

@Composable
private fun BackfillWorkoutDialog(state: AppState, onDismiss: () -> Unit, onConfirm: (String, com.personal.fitlog.model.WorkoutPlan) -> Unit) {
    var dateStr by remember { mutableStateOf(LocalDate.now().minusDays(1).toString()) }
    val plans = state.plans
    var selectedId by remember { mutableStateOf(plans.firstOrNull()?.id ?: "") }
    val chosen = plans.firstOrNull { it.id == selectedId } ?: plans.firstOrNull()
    var dateError by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        title = { Text("补记历史训练", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("按所选训练日的参考组数与重量生成一条已完成记录（不超过今天）。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                HorizontalChipRow {
                    listOf(1L to "昨天", 2L to "前天", 3L to "大前天", 7L to "一周前").forEach { (d, lbl) ->
                        val ds = LocalDate.now().minusDays(d).toString()
                        ChoiceChipSimple(lbl, dateStr == ds, { dateStr = ds; dateError = "" })
                    }
                }
                Spacer(Modifier.height(4.dp))
                SoftTextField(value = dateStr, onValueChange = { dateStr = it; dateError = "" }, label = { Text("训练日期 YYYY-MM-DD") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Spacer(Modifier.height(8.dp))
                Text("选择训练日", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (plans.isEmpty()) {
                    Text("当前没有训练日模板，请先在「训练日」添加模板后再补记。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
                } else {
                    androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                        items(plans.size, key = { plans[it].id }) { i ->
                            val p = plans[i]
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { selectedId = p.id }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = selectedId == p.id, onClick = { selectedId = p.id })
                                Text(p.name, fontSize = 12.5.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Column {
                if (dateError.isNotBlank()) Text(dateError, color = FitRed, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
            PrimaryButton(
                onClick = {
                    val parsed = runCatching { LocalDate.parse(dateStr.trim()) }.getOrNull()
                    when {
                        parsed == null -> dateError = "日期格式不正确，请用 YYYY-MM-DD（或点上方快捷日期）"
                        parsed.isAfter(LocalDate.now()) -> dateError = "补记日期不能晚于今天"
                        chosen != null -> onConfirm(parsed.toString(), chosen)
                    }
                },
                enabled = chosen != null,
                shape = RoundedCornerShape(12.dp)
            ) { Text("补记归档") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
