package com.personal.fitlog.ui.checkin

import android.graphics.Bitmap
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.LogicV2
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.CheckInItem
import com.personal.fitlog.share.PosterRenderer
import com.personal.fitlog.share.ShareUtils
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.nutrition.MealAnalysisCard
import com.personal.fitlog.ui.nutrition.toMealAnalysis
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private sealed class TimelineRow {
    data class Header(val date: String) : TimelineRow()
    data class Entry(val item: CheckInItem) : TimelineRow()
}

@Composable
fun CheckInScreen(
    state: AppState,
    app: FitApplication,
    toast: (String) -> Unit
) {
    val repo = app.repo
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showComposer by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("all") }
    val posterThemeId = state.settings.posterThemeId

    var posterBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var posterLoading by remember { mutableStateOf(false) }
    var posterJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var showPosterDialog by remember { mutableStateOf(false) }
    var posterTitle by remember { mutableStateOf("打卡海报") }
    var posterShareText by remember { mutableStateOf("") }

    // Auto-open poster right after a successful publish
    var justPublished by remember { mutableStateOf<CheckInItem?>(null) }

    val today = LocalDate.now()
    // V2.15.0 (G4.2): read-only weekly aggregate report blocks contributed by enabled official report_block plugins
    val pluginReportBlocks = remember(state, today) { com.personal.fitlog.core.plugin.PluginCardsEngine.reportBlocks(state, today) }
    val streak = LogicV2.computeStreak(state, today)
    val unresolvedItems = remember(state.checkIns) { state.checkIns.mapNotNull { c -> val u = c.coachFeedback.filter { !it.resolved }; if (u.isEmpty()) null else c.copy(coachFeedback = u) } }
    val insights = remember(unresolvedItems) { LogicV2.coachKeywordInsights(unresolvedItems) }
    val unresolvedCount = state.checkIns.sumOf { c -> c.coachFeedback.count { !it.resolved } }

    val filtered = remember(state.checkIns, filter) {
        state.checkIns.sortedWith(compareByDescending<com.personal.fitlog.model.CheckInItem> { it.date }.thenByDescending { it.timeMs }).filter { c ->
            when (filter) {
                "meal" -> c.type == "meal"
                "workout" -> c.type == "workout"
                "body" -> c.type == "body"
                "coach" -> c.coachFeedback.isNotEmpty()
                else -> true
            }
        }
    }

    val rows = remember(filtered) {
        val list = mutableListOf<TimelineRow>()
        var lastDate: String? = null
        for (c in filtered) {
            if (c.date != lastDate) {
                list.add(TimelineRow.Header(c.date))
                lastDate = c.date
            }
            list.add(TimelineRow.Entry(c))
        }
        list
    }

    fun themeIndexNow(): Int {
        val list = PosterRenderer.themesFor(repo.state.value.installedPlugins)
        return list.indexOfFirst { it.id == posterThemeId }.coerceAtLeast(0)
    }

    fun themeNow(): PosterRenderer.PosterTheme {
        val list = PosterRenderer.themesFor(repo.state.value.installedPlugins)
        return list.getOrElse(themeIndexNow()) { PosterRenderer.THEMES[0] }
    }

    fun generatePosterFor(item: CheckInItem) {
        posterJob?.cancel()
        posterTitle = "打卡海报 · 一键发微信给教练"
        posterShareText = "${item.title}（${item.date}）"
        posterBitmap = null
        posterLoading = true
        showPosterDialog = true
        posterJob = scope.launch {
            try {
                val bmp = runCatching {
                    withContext(Dispatchers.IO) { PosterRenderer.renderCheckInPoster(context, item, themeNow()) }
                }.getOrNull()
                if (bmp != null) {
                    posterBitmap = bmp
                    posterLoading = false
                } else if (posterLoading) {
                    posterLoading = false
                    toast("海报渲染失败，请重试")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                posterLoading = false
                toast("海报渲染异常：${e.message}")
            }
        }
    }

    fun generateWeeklyPoster() {
        val weekStartCheck = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val weekEndStr = weekStartCheck.plusDays(6).toString()
        val startStr = weekStartCheck.toString()
        val snapNow = repo.state.value
        val hasWeekData = snapNow.history.any { it.date in startStr..weekEndStr } ||
            snapNow.nutritionDays.values.any { it.date in startStr..weekEndStr && it.meals.isNotEmpty() } ||
            snapNow.checkIns.any { it.date in startStr..weekEndStr }
        if (!hasWeekData) {
            toast("本周还没有训练、饮食或打卡记录，先记录后再生成周报海报")
            return
        }
        posterJob?.cancel()
        val weekStart = weekStartCheck
        posterTitle = "本周给教练的汇报海报"
        posterShareText = "教练好！这是我本周的训练和饮食执行周报："
        posterBitmap = null
        posterLoading = true
        showPosterDialog = true
        posterJob = scope.launch {
            try {
                val bmp = runCatching {
                    withContext(Dispatchers.IO) { PosterRenderer.renderWeeklyCoachPoster(context, repo.state.value, weekStart, themeNow()) }
                }.getOrNull()
                if (bmp != null) {
                    posterBitmap = bmp
                    posterLoading = false
                } else if (posterLoading) {
                    posterLoading = false
                    toast("周报海报渲染失败，请重试")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                posterLoading = false
                toast("周报海报异常：${e.message}")
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("打卡与汇报", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface)
                        Spacer(Modifier.height(3.dp))
                        Text("记录日常、留存教练点评，一键生成海报发微信", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(10.dp))
                    Surface(color = LocalFitPalette.current.accentSoft, shape = RoundedCornerShape(10.dp)) {
                        Text("连续活跃 ${streak} 天", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = LocalFitPalette.current.accentSoftText, maxLines = 1, modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp))
                    }
                }
            }

            item {
                SectionCard(contentPadding = PaddingValues(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton(
                            onClick = { showComposer = true },
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("+ 发打卡", fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
                        TonalButton(onClick = { generateWeeklyPoster() }, modifier = Modifier.weight(1.15f).height(46.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                            Text("生成本周海报", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    val allPosterThemes = PosterRenderer.themesFor(state.installedPlugins)
                    val selectedTheme = allPosterThemes.firstOrNull { it.id == posterThemeId } ?: allPosterThemes.first()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("海报配色", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        HorizontalChipRow(modifier = Modifier.weight(1f)) {
                            allPosterThemes.forEach { th ->
                                val sel = th.id == selectedTheme.id
                                Box(
                                    modifier = Modifier.size(42.dp).clip(CircleShape).semantics { contentDescription = "海报主题_" + th.label }.clickable {
                                            repo.updateSettings { it.copy(posterThemeId = th.id) }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier.size(if (sel) 34.dp else 30.dp)
                                            .border(BorderStroke(if (sel) 2.5.dp else 1.dp, if (sel) LocalFitPalette.current.accentSoftText else LocalFitPalette.current.outline), CircleShape)
                                            .padding(3.dp)
                                            .clip(CircleShape)
                                            .background(Color(th.bgStart)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (sel) {
                                            val bgC = Color(th.bgStart)
                                            val checkCol = if (bgC.red * 0.3f + bgC.green * 0.59f + bgC.blue * 0.11f > 0.55f) Color(0xFF111827) else Color.White
                                            Text("✓", fontSize = 13.sp, fontWeight = FontWeight.Black, color = checkCol)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    TagPill("当前配色：${selectedTheme.label}", bg = LocalFitPalette.current.accentSoft, fg = LocalFitPalette.current.accentSoftText)
                }
            }

            if (pluginReportBlocks.isNotEmpty()) {
                item(key = "plugin_report_blocks") {
                    com.personal.fitlog.ui.plugins.PluginReportBlocksSection(pluginReportBlocks)
                }
            }

            if (insights.isNotEmpty()) {
                item {
                    SectionCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("教练反复叮嘱", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            if (unresolvedCount > 0) Text("$unresolvedCount 条待落实", fontSize = 11.5.sp, color = LocalFitPalette.current.accentSoftText, fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.height(8.dp))
                        insights.take(3).forEach { (label, count) ->
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = LocalFitPalette.current.onSurface)
                                    Spacer(Modifier.width(8.dp))
                                    Text("提过 $count 次", fontSize = 11.sp, color = LocalFitPalette.current.onSurfaceVariant)
                                }
                                Text(LogicV2.coachTipForLabel(label), fontSize = 12.sp, color = LocalFitPalette.current.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                    }
                }
            }

            // Filters
            item {
                HorizontalChipRow {
                    listOf("all" to "全部", "meal" to "饮食", "workout" to "训练", "body" to "体测", "coach" to "有教练评语").forEach { (k, l) ->
                        ChoiceChipSimple(l, filter == k, { filter = k })
                    }
                }
            }

            if (rows.isEmpty()) {
                item {
                    SectionCard {
                        if (state.checkIns.isEmpty()) {
                            EmptyBoxHint("还没有发布过汇报打卡\n你仍可直接点上方「生成本周海报」汇总本周训练与饮食记录\n也可以点「+ 发打卡」写下第一条给教练的汇报")
                        } else {
                            Text("当前筛选条件下没有记录", fontSize = 12.5.sp, color = LocalFitPalette.current.onSurfaceVariant)
                            TextButton(onClick = { filter = "all" }) { Text("查看全部记录 ›", fontSize = 12.sp, color = LocalFitPalette.current.accentSoftText) }
                        }
                    }
                }
            }

            items(rows, key = { row -> when (row) { is TimelineRow.Header -> "hdr_" + row.date; is TimelineRow.Entry -> "itm_" + row.item.id } }) { row ->
                when (row) {
                    is TimelineRow.Header -> {
                        Box(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(50)) {
                                Text(
                                    formatDateHeader(row.date),
                                    fontSize = 11.5.sp, fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    is TimelineRow.Entry -> {
                        CheckInCard(
                            item = row.item,
                            state = state,
                            app = app,
                            onSharePoster = { generatePosterFor(row.item) },
                            toast = toast
                        )
                    }
                }
            }
        }
    }

    if (showComposer) {
        CheckInComposerDialog(
            state = state,
            app = app,
            onDismiss = { showComposer = false },
            onPublished = { item, withPoster ->
                showComposer = false
                if (withPoster) {
                    toast("打卡已保存，正在生成海报 🎉")
                    generatePosterFor(item)
                } else {
                    toast("打卡已保存！需要发教练时点这条打卡下方的「海报」即可")
                }
            },
            toast = toast
        )
    }

    if (showPosterDialog) {
        PosterPreviewDialog(
            bitmap = posterBitmap,
            loading = posterLoading,
            title = posterTitle,
            shareTextContent = posterShareText,
            onDismiss = { showPosterDialog = false; justPublished = null },
            toast = toast
        )
    }
}

private fun formatDateHeader(dateStr: String): String {
    return try {
        val d = LocalDate.parse(dateStr)
        val today = LocalDate.now()
        val prefix = when (d) {
            today -> "今天"
            today.minusDays(1) -> "昨天"
            else -> ""
        }
        val w = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[d.dayOfWeek.value - 1]
        "$prefix $dateStr · $w".trim()
    } catch (_: Exception) { dateStr }
}

@Composable
private fun CheckInCard(
    item: CheckInItem,
    state: AppState,
    app: FitApplication,
    onSharePoster: () -> Unit,
    toast: (String) -> Unit
) {
    val repo = app.repo
    val context = LocalContext.current
    val palette = LocalFitPalette.current
    var fbInput by remember { mutableStateOf("") }
    var showQuickFb by remember { mutableStateOf(false) } // default collapsed -> clean timeline like Moments/XHS
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteFbTarget by remember { mutableStateOf<String?>(null) }

    val timeStr = remember(item.timeMs) {
        runCatching { Instant.ofEpochMilli(item.timeMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm")) }.getOrDefault("")
    }

    val typeShort = when (item.type) {
        "meal" -> "饮食"; "workout" -> "训练"; "body" -> "体测"; else -> "日常"
    }
    val typeColor = when (item.type) {
        "meal" -> if (palette.isDark) Color(0xFFFDBA74) else Color(0xFFEA580C)
        "workout" -> if (palette.isDark) Color(0xFF6EE7B7) else Color(0xFF059669)
        "body" -> if (palette.isDark) Color(0xFF93C5FD) else Color(0xFF2563EB)
        else -> if (palette.isDark) Color(0xFFC4B5FD) else Color(0xFF7C3AED)
    }

    val statParts = mutableListOf<String>()
    item.kcal?.let { if (it > 0) statParts.add("约 $it kcal") }
    item.proteinG?.let { if (it > 0) statParts.add("蛋白 ${it}g") }
    item.volumeKg?.let { if (it > 0) statParts.add("容量 $it kg") }
    item.durationSec?.let { if (it > 0) statParts.add("${it / 60} 分钟") }
    item.setsDone?.let { if (it > 0) statParts.add("完成 $it 组") }
    item.weightKg?.let { statParts.add("体重 ${com.personal.fitlog.core.Engine.formatKg(it)}kg") }
    item.waistCm?.let { statParts.add("腰围 ${com.personal.fitlog.core.Engine.formatKg(it)}cm") }

    SectionCard(contentPadding = PaddingValues(16.dp)) {
        Column(modifier = Modifier.animateContentSize()) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(typeColor))
                Spacer(Modifier.width(7.dp))
                Text(typeShort, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = typeColor)
                Spacer(Modifier.width(8.dp))
                Text("${item.date.takeLast(5)} $timeStr", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { repo.toggleStarCheckIn(item.id) }, modifier = Modifier.size(40.dp)) {
                    Icon(if (item.starred) Icons.Default.Star else Icons.Default.StarBorder, contentDescription = "星标", tint = if (item.starred) Color(0xFFF59E0B) else palette.onSurfaceVariant.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = { confirmDelete = true }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "删除", tint = palette.onSurfaceVariant.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(item.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, lineHeight = 22.sp)
            if (item.note.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(item.note, fontSize = 14.sp, lineHeight = 21.sp, color = palette.onSurface.copy(alpha = 0.88f))
            }

            if (item.photoNames.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                PhotoCollageGrid(item.photoNames)
            }

            if (statParts.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(statParts.joinToString("  ·  "), fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = palette.onSurfaceVariant)
            }
            if (item.tags.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                Text(item.tags.joinToString("   ") { "# $it" }, fontSize = 11.5.sp, color = palette.accentSoftText)
            }
            val ai = item.aiDetail
            if (item.type == "meal" && ai != null &&
                (ai.score > 0 || ai.items.isNotEmpty() || ai.tags.isNotEmpty() || ai.warnings.isNotEmpty() || ai.advice.isNotBlank())
            ) {
                Spacer(Modifier.height(10.dp))
                MealAnalysisCard(
                    analysis = ai.toMealAnalysis(item.title, (item.kcal ?: 0).toDouble(), (item.proteinG ?: 0).toDouble(), 0.0, 0.0),
                    engineLabel = ai.engineLabel.ifBlank { "AI 营养分析" },
                    showMacros = false,
                    showTitle = false
                )
            }

            if (item.coachFeedback.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                item.coachFeedback.forEach { fb ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                        Surface(modifier = Modifier.size(28.dp), shape = CircleShape, color = palette.buttonBg) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("教", color = palette.buttonText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Surface(
                                color = if (fb.resolved) palette.accentSoft else palette.surfaceAlt,
                                shape = RoundedCornerShape(4.dp, 12.dp, 12.dp, 12.dp)
                            ) {
                                Text(fb.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (fb.resolved) palette.accentSoftText else palette.onSurface, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), lineHeight = 18.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                Text(
                                    if (fb.resolved) "已落实 ✓" else "标为已落实",
                                    fontSize = 11.sp,
                                    color = if (fb.resolved) palette.accentSoftText else palette.onSurfaceVariant,
                                    modifier = Modifier.heightIn(min = 40.dp).wrapContentHeight().clickable { repo.toggleFeedbackResolved(item.id, fb.id) }.padding(horizontal = 4.dp)
                                )
                                Spacer(Modifier.width(16.dp))
                                Text(
                                    "删除", fontSize = 11.sp, color = palette.onSurfaceVariant.copy(alpha = 0.85f),
                                    modifier = Modifier.heightIn(min = 40.dp).wrapContentHeight().clickable { deleteFbTarget = fb.id }.padding(horizontal = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (showQuickFb) {
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SoftTextField(
                        value = fbInput, onValueChange = { fbInput = it },
                        placeholder = { Text("记录教练回复，如：鸡腿皮不要吃", fontSize = 12.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (fbInput.isNotBlank()) {
                                repo.addCoachFeedback(item.id, fbInput.trim())
                                fbInput = ""
                                toast("已把教练点评记到这条汇报下")
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.buttonBg, contentColor = palette.buttonText),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) { Text("记下", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                }
                Spacer(Modifier.height(4.dp))
                Text("常用语点一下填进上方输入框，核对修改后再点「记下」", fontSize = 11.sp, color = palette.onSurfaceVariant)
                HorizontalChipRow(modifier = Modifier.padding(top = 4.dp)) {
                    listOf("不错", "100分", "鸡腿皮不要吃", "蔬菜再加量", "油有点大", "主食一拳", "蛋白好评").forEach { q ->
                        ChoiceChipSimple(q, false, {
                            fbInput = if (fbInput.isBlank()) q else "$fbInput，$q"
                        })
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(top = 12.dp, bottom = 4.dp), color = palette.outline.copy(alpha = 0.5f), thickness = 0.6.dp)
            val wechatOk = remember { runCatching { context.packageManager.getPackageInfo("com.tencent.mm", 0) != null }.getOrDefault(false) }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { showQuickFb = !showQuickFb },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) { Text(if (showQuickFb) "收起点评框" else "记教练点评", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = if (showQuickFb) palette.accentSoftText else palette.onSurfaceVariant) }

                TextButton(onClick = onSharePoster, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)) {
                    Text("海报", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                }

                TextButton(
                    onClick = {
                        val text = buildString {
                            append("【${when (item.type) { "meal" -> "饮食打卡"; "workout" -> "训练打卡"; "body" -> "体测打卡"; else -> "日常打卡" }}】${item.title}\n")
                            if (statParts.isNotEmpty()) append(statParts.joinToString(" · ") + "\n")
                            if (item.note.isNotBlank()) append(item.note)
                        }
                        runCatching { ShareUtils.shareText(context, text, directWeChat = wechatOk) }
                            .onFailure { toast("调起分享失败：${it.message}") }
                    },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                ) { Text(if (wechatOk) "发微信文字" else "发文字", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = palette.onSurface) }
            }
        }
    }

    deleteFbTarget?.let { fbId ->
        AlertDialog(
            onDismissRequest = { deleteFbTarget = null },
            title = { Text("删除这条教练评语？") },
            text = { Text("删除后这条教练回复不再计入汇报与统计，不可恢复。") },
            confirmButton = {
                Button(onClick = { repo.deleteCoachFeedback(item.id, fbId); deleteFbTarget = null; toast("已删除该条评语") }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteFbTarget = null }) { Text("取消") } }
        )
    }

    if (confirmDelete) {
        val hasLinkedMeal = item.linkedMealId != null && state.nutritionDays[item.date]?.meals?.any { it.id == item.linkedMealId } == true
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这条打卡？") },
            text = { Text(if (hasLinkedMeal) "这条打卡曾同步记入了饮食页的饮食账本。可选择只删打卡动态，或连同关联饮食一起删掉。" else "只删除这条打卡动态，不会删除饮食账本或训练历史。") },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (hasLinkedMeal) {
                        TextButton(onClick = { repo.deleteCheckIn(item.id, alsoDeleteMeal = true); confirmDelete = false; toast("已删除打卡及关联饮食记录") }) {
                            Text("连同关联饮食一起删", color = FitRed, fontSize = 12.sp)
                        }
                    }
                    Button(onClick = { repo.deleteCheckIn(item.id, alsoDeleteMeal = false); confirmDelete = false; toast("已删除打卡") }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) {
                        Text(if (hasLinkedMeal) "仅删打卡动态" else "删除")
                    }
                }
            },
            dismissButton = { TonalButton(onClick = { confirmDelete = false }) { Text("取消") } }
        )
    }
}
