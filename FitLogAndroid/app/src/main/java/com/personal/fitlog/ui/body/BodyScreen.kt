package com.personal.fitlog.ui.body

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.ai.AiClient
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.MetricMeta
import com.personal.fitlog.core.SeedData
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.BodyScan
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID
import androidx.compose.ui.graphics.PathEffect

@Composable
fun BodyScreen(
    state: AppState,
    app: FitApplication,
    toast: (String) -> Unit
) {
    val repo = app.repo
    val settings = state.settings
    if (!settings.moduleBody) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("体测模块已关闭，可在「我的 → 设置中心 → 功能模块与插件」中重新开启")
        }
        return
    }

    val sortedAsc = remember(state.bodyScans) { state.bodyScans.sortedWith(compareBy({ it.date }, { it.updatedAt })) }
    val latest = sortedAsc.lastOrNull()

    var chartMetrics by remember { mutableStateOf(setOf(if (state.seededBaseline) "visceralFat" else "weightKg")) }
    var entryEditTarget by remember { mutableStateOf<BodyScan?>(null) }
    var showEntryDialog by remember { mutableStateOf(false) }
    var expandedHistoryId by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<String?>(null) }
    var photoLabel by remember { mutableStateOf("正面") }
    var showPhotoCompare by remember { mutableStateOf(false) }
    var comparePoseLabel by remember { mutableStateOf("正面") }
    var deletePhotoId by remember { mutableStateOf<String?>(null) }
    val personalRanges = state.seededBaseline
    val isFemale = state.userProfile.gender == "female"
    fun metricVal(k: String): Double? = sortedAsc.reversed().firstOrNull { Engine.scanValue(it, k) != null }?.let { Engine.scanValue(it, k) }
    fun metricLastDate(k: String): String? = sortedAsc.reversed().firstOrNull { Engine.scanValue(it, k) != null }?.date
    fun metricPrevVal(k: String): Double? = sortedAsc.reversed().mapNotNull { Engine.scanValue(it, k) }.drop(1).firstOrNull()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("体重、围度与体脂记录", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.onSurface)
                    Text("共 ${state.bodyScans.size} 次记录 · 平时记体重腰围即可", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(
                    onClick = { entryEditTarget = null; showEntryDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = LocalFitPalette.current.buttonBg, contentColor = LocalFitPalette.current.buttonText),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("+ 新增记录", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
        }

        // Focus traffic-light cards
        item {
            SectionCard {
                SectionTitle("身体指标概览", subtitle = "每项取最近一次实测值") {
                    if (latest?.healthScore != null) TagPill("健康评估 ${latest.healthScore}", bg = LocalFitPalette.current.accentSoft, fg = LocalFitPalette.current.accentSoftText)
                }
                if (latest == null) {
                    EmptyBoxHint("还没有体测记录，点右上角「+ 新增记录」录入第一次数据")
                } else {
                    val focusKeys = listOf("weightKg", "waistCm", "bodyFatPct", "visceralFat", "skeletalMuscleKg", "bodyWaterKg")
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        focusKeys.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { k ->
                                    val meta = Engine.METRIC_MAP[k]!!
                                    val v = metricVal(k)
                                    val st = Engine.metricStatus(k, v, personalRanges, isFemale)
                                    MetricStatusBox(meta, v, st, metricPrevVal(k), modifier = Modifier.weight(1f), personalRanges = personalRanges, measuredDate = metricLastDate(k), isFemale = isFemale)
                                }
                                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Trend chart card
        item {
            SectionCard {
                val chartKeys = listOf("visceralFat", "weightKg", "waistCm", "bodyFatPct", "skeletalMuscleKg", "bodyWaterKg", "inorganicSaltKg")
                SectionTitle("多次记录变化趋势", subtitle = "单选看真实数值，多选看归一化走势叠加") {
                    TagPill("参考：${if (personalRanges) Engine.METRIC_MAP[chartMetrics.firstOrNull() ?: "visceralFat"]?.goal ?: "" else "看长期趋势"}", bg = LocalFitPalette.current.accentSoft, fg = LocalFitPalette.current.accentSoftText)
                }
                HorizontalChipRow {
                    chartKeys.forEach { k ->
                        val m = Engine.METRIC_MAP[k]!!
                        ChoiceChipSimple(
                            text = m.label,
                            selected = k in chartMetrics,
                            onClick = {
                                chartMetrics = if (k in chartMetrics) {
                                    if (chartMetrics.size > 1) chartMetrics - k else chartMetrics
                                } else chartMetrics + k
                            },
                            selectedColor = LocalFitPalette.current.heroBg
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                TrendChartBox(sortedAsc, chartMetrics, personalRanges, isFemale)
            }
        }

        // Full T6100 details
        item {
            SectionCard {
                var showAllMetrics by remember { mutableStateOf(false) }
                SectionTitle("全部指标明细", subtitle = if (showAllMetrics) "各项取各自最近实测日期（日期标在数值下方）" else "默认收起，避免与上方概览重复铺开") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (latest != null && showAllMetrics) {
                            TextButton(onClick = { entryEditTarget = latest; showEntryDialog = true }) { Text("编辑 ${latest.date.takeLast(5)}", fontSize = 11.5.sp) }
                        }
                        TextButton(onClick = { showAllMetrics = !showAllMetrics }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                            Text(if (showAllMetrics) "收起 ▴" else "展开全部 ▾", fontSize = 11.5.sp, color = LocalFitPalette.current.accentSoftText)
                        }
                    }
                }
                if (!showAllMetrics) {
                    Text("点击右上角「展开全部」查看各围度与体成分分项；也可切换上方趋势指标。", fontSize = 11.sp, color = LocalFitPalette.current.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
                } else if (latest == null) {
                    EmptyBoxHint("暂无体测明细")
                } else {
                    val keys = Engine.METRICS.map { it.key }.filter { metricVal(it) != null }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        keys.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { k ->
                                    val meta = Engine.METRIC_MAP[k]!!
                                    val v = metricVal(k)
                                    val st = Engine.metricStatus(k, v, personalRanges, isFemale)
                                    MetricStatusBox(meta, v, st, metricPrevVal(k), modifier = Modifier.weight(1f), compact = true, personalRanges = personalRanges, measuredDate = metricLastDate(k), isFemale = isFemale)
                                }
                                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    if (latest.notes.isNotBlank()) {
                        Text("最新一条备注：${latest.notes}", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }

        // History list
        item {
            SectionCard {
                var showAllHistory by remember { mutableStateOf(false) }
                SectionTitle("历史体测记录列表", subtitle = "按时间倒序 · 点击展开详情")
                val desc = sortedAsc.reversed()
                if (desc.isEmpty()) {
                    EmptyBoxHint("暂无历史记录")
                } else {
                    (if (showAllHistory) desc else desc.take(5)).forEach { s ->
                        val expanded = expandedHistoryId == s.id
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).clickable { expandedHistoryId = if (expanded) null else s.id },
                            color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(11.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(s.date, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                                        Spacer(Modifier.width(6.dp))
                                        TagPill(s.source, bg = MaterialTheme.colorScheme.surface)
                                    }
                                    Text("体重 ${s.weightKg?.let { "${Engine.formatKg(it)}kg" } ?: "—"} · 腰围 ${s.waistCm?.let { "${Engine.formatKg(it)}cm" } ?: "—"}", fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                }
                                if (expanded) {
                                    Spacer(Modifier.height(6.dp))
                                    Engine.METRICS.forEach { meta ->
                                        val v = Engine.scanValue(s, meta.key)
                                        if (v != null) {
                                            val st = Engine.metricStatus(meta.key, v, personalRanges, isFemale)
                                            Text(
                                                "• ${meta.label}：${Engine.formatNum(v, meta.decimals)}${meta.unit} (${Engine.statusText(st)})",
                                                fontSize = 12.sp,
                                                color = if (st == "high") FitRed else if (st == "low" || st == "warn") Color(0xFFB45309) else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    if (s.notes.isNotBlank()) Text("备注：${s.notes}", fontSize = 11.5.sp, modifier = Modifier.padding(top = 4.dp))
                                    Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
                                        TextButton(onClick = { entryEditTarget = s; showEntryDialog = true }) { Text("编辑", fontSize = 12.sp) }
                                        TextButton(onClick = { deleteTarget = s.id }) { Text("删除", color = FitRed, fontSize = 12.sp) }
                                    }
                                }
                            }
                        }
                    }
                    if (desc.size > 5) {
                        TextButton(onClick = { showAllHistory = !showAllHistory }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (showAllHistory) "收起历史记录 ▴" else "查看全部 ${desc.size} 条历史记录 ▾", fontSize = 12.sp, color = LocalFitPalette.current.accentSoftText)
                        }                    }
                }
            }
        }

        // Body progress photos & Before/After comparison (wger / openGym style, local private)
        item {
            SectionCard {
                val picker = rememberGalleryMultiPicker(maxCount = 2) { uris ->
                    scope.launch {
                        val names = withContext(Dispatchers.IO) {
                            uris.mapNotNull { u -> runCatching { com.personal.fitlog.data.PhotoStorage.importImage(context, u) }.getOrNull() }
                        }
                        names.forEach { repo.addBodyPhotoRecord(it, photoLabel, LocalDate.now().toString()) }
                        if (names.isNotEmpty()) toast("已保存体态照片（仅存在手机私有目录）")
                    }
                }
                SectionTitle("体态对比照片", subtitle = "看脸部轮廓和腰腹线条变化比看体重更直观（本地私密）") {
                    TextButton(onClick = {
                        comparePoseLabel = photoLabel
                        val cnt = state.bodyPhotoRecords.count { it.label == photoLabel }
                        if (cnt >= 2) showPhotoCompare = true else toast("「$photoLabel」目前只有 $cnt 张照片，同部位拍满 2 张即可滑块对比")
                    }) { Text("同部位滑块对比", fontSize = 12.sp, color = LocalFitPalette.current.accentSoftText, fontWeight = FontWeight.Bold) }
                }
                HorizontalChipRow(modifier = Modifier.padding(bottom = 6.dp)) {
                    listOf("正面", "侧面", "背面", "脸部").forEach { lbl ->
                        ChoiceChipSimple(lbl, photoLabel == lbl, { photoLabel = lbl })
                    }
                    TonalButton(onClick = picker, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text("+ 上传 $photoLabel", fontSize = 11.5.sp)
                    }
                }
                if (state.bodyPhotoRecords.isEmpty()) {
                    Text("还没有体态照片。每 4 周在相同光线角度拍 1 张正面/侧面照存档，变化看得见。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("点照片缩略图：以该部位进行 Before/After 滑块对比", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.bodyPhotoRecords.size, key = { idx -> state.bodyPhotoRecords[idx].id }) { idx ->
                            val rec = state.bodyPhotoRecords[idx]
                            Surface(
                                modifier = Modifier.width(96.dp).clickable {
                                    comparePoseLabel = rec.label
                                    if (state.bodyPhotoRecords.count { it.label == rec.label } >= 2) showPhotoCompare = true
                                    else toast("「${rec.label}」至少需 2 张照片才能对比（该部位目前有 1 张）")
                                },
                                shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Column {
                                    StoredPhoto(rec.photoName, modifier = Modifier.fillMaxWidth().height(112.dp))
                                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("${rec.date.takeLast(5)} ${rec.label}", fontSize = 10.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                        Box(modifier = Modifier.size(width = 30.dp, height = 28.dp).clickable { deletePhotoId = rec.id }, contentAlignment = Alignment.Center) { Text("删", fontSize = 11.sp, color = FitRed, fontWeight = FontWeight.Bold) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (deletePhotoId != null) {
        AlertDialog(
            onDismissRequest = { deletePhotoId = null },
            title = { Text("删除这张体态照片？") },
            text = { Text("照片文件会一并从手机私有目录彻底删除。") },
            confirmButton = { Button(onClick = { repo.deleteBodyPhotoRecord(deletePhotoId!!); deletePhotoId = null; toast("已删除体态照片") }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("删除") } },
            dismissButton = { TextButton(onClick = { deletePhotoId = null }) { Text("取消") } }
        )
    }

    if (showPhotoCompare) {
        val samePose = state.bodyPhotoRecords.filter { it.label == comparePoseLabel }
        if (samePose.size >= 2) {
            val newest = samePose.maxByOrNull { it.date } ?: samePose.first()
            val oldest = samePose.minByOrNull { it.date } ?: samePose.last()
            AlertDialog(
                onDismissRequest = { showPhotoCompare = false },
                title = { Text("体态前后对比（$comparePoseLabel）", fontWeight = FontWeight.ExtraBold) },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        HorizontalChipRow(modifier = Modifier.padding(bottom = 6.dp)) {
                            listOf("正面", "侧面", "背面", "脸部").filter { p -> state.bodyPhotoRecords.count { it.label == p } >= 2 }.forEach { p ->
                                ChoiceChipSimple(p, comparePoseLabel == p, { comparePoseLabel = p })
                            }
                        }
                        BeforeAfterSlider(before = oldest.photoName, after = newest.photoName)
                        Spacer(Modifier.height(6.dp))
                        Text("左 Before：${oldest.date}   |   右 After：${newest.date}\n按中心裁剪不拉伸变形。同一光线角度拍，线条变化最直观。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 16.sp)
                    }
                },
                confirmButton = { TextButton(onClick = { showPhotoCompare = false }) { Text("关闭") } }
            )
        } else {
            LaunchedEffect(Unit) { showPhotoCompare = false }
        }
    }

    if (showEntryDialog) {
        BodyScanEntryDialog(
            initial = entryEditTarget,
            latestPrevious = entryEditTarget?.let { tgt -> val idx = sortedAsc.indexOfFirst { it.id == tgt.id }; if (idx > 0) sortedAsc[idx - 1] else null } ?: sortedAsc.lastOrNull(),
            state = state,
            app = app,
            onDismiss = { showEntryDialog = false; entryEditTarget = null },
            onSave = { scan ->
                repo.upsertScan(scan)
                showEntryDialog = false
                entryEditTarget = null
                toast("体测记录已保存！")
            },
            toast = toast
        )
    }

    deleteTarget?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除这条体测记录？") },
            text = { Text("删除后趋势图将自动重算。") },
            confirmButton = { Button(onClick = { repo.deleteScan(id); deleteTarget = null; toast("已删除体测记录") }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("删除") } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun MetricStatusBox(
    meta: MetricMeta, v: Double?, st: String, prevV: Double?, modifier: Modifier = Modifier,
    compact: Boolean = false, personalRanges: Boolean = true, measuredDate: String? = null, isFemale: Boolean = false
) {
    val palette = LocalFitPalette.current
    val dark = palette.isDark

    val (tileBg, dotColor, statusLabelColor) = when (st) {
        "high" -> Triple(if (dark) Color(0xFF35161B) else Color(0xFFFDF3F2), Color(0xFFEF4444), if (dark) Color(0xFFFCA5A5) else Color(0xFFDC2626))
        "low", "warn" -> Triple(if (dark) Color(0xFF32250F) else Color(0xFFFBF5E6), Color(0xFFF59E0B), if (dark) Color(0xFFFCD34D) else Color(0xFFB45309))
        "normal" -> Triple(palette.surfaceAlt, palette.accent, palette.accentSoftText)
        else -> Triple(palette.surfaceAlt, palette.outline, palette.onSurfaceVariant)
    }

    Surface(modifier = modifier, color = tileBg, shape = RoundedCornerShape(14.dp)) {
        Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(dotColor))
                Spacer(Modifier.width(6.dp))
                Text(meta.label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f))
                if (st != "none" && st != "normal") {
                    Text(Engine.statusText(st), fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = statusLabelColor)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(if (v == null) "—" else Engine.formatNum(v, meta.decimals), fontSize = if (compact) 20.sp else 23.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                if (v != null && meta.unit.isNotEmpty()) {
                    Spacer(Modifier.width(3.dp))
                    Text(meta.unit, fontSize = 11.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(bottom = 2.dp))
                }
            }
            val datePrefix = measuredDate?.let { "${it.takeLast(5)} · " } ?: ""
            val bottomText = when {
                prevV != null && v != null -> {
                    val diff = v - prevV
                    val arrow = if (diff > 0) "↑" else if (diff < 0) "↓" else "="
                    "${datePrefix}较上次 $arrow ${Engine.formatNum(Math.abs(diff), meta.decimals)}"
                }
                measuredDate != null -> "测于 ${measuredDate.takeLast(5)}"
                else -> ""
            }
            if (bottomText.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                val isDiff = prevV != null && v != null
                val lowerBetter = meta.key in listOf("visceralFat", "waistCm", "bodyFatPct", "bodyFatKg")
                val higherBetter = meta.key == "skeletalMuscleKg"
                val diffGood = when {
                    lowerBetter -> (v ?: 0.0) < (prevV ?: 0.0)
                    higherBetter -> (v ?: 0.0) > (prevV ?: 0.0)
                    else -> true
                }
                val directional = lowerBetter || higherBetter
                Text(
                    bottomText,
                    fontSize = 11.sp,
                    color = if (isDiff && directional && Math.abs(v - prevV) >= 0.001) (if (diffGood) palette.accentSoftText else (if (dark) Color(0xFFFCA5A5) else Color(0xFFDC2626))) else palette.onSurfaceVariant
                )
            }
        }
    }
}



@Composable
private fun TrendChartBox(scansAsc: List<BodyScan>, selectedKeys: Set<String>, personalRanges: Boolean, isFemale: Boolean) {
    val gridLineCol = LocalFitPalette.current.outline
    val trendLineCol = if (LocalFitPalette.current.isDark) LocalFitPalette.current.accent else Color(0xFF141519)
    val singleKey = if (selectedKeys.size == 1) selectedKeys.first() else null
    val palette = listOf(FitRed, FitGreen, FitBlue, FitAmber, FitPurple, Color(0xFF0EA5E9), Color(0xFFEC4899))

    Column {
        // Legend
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            selectedKeys.toList().forEachIndexed { i, k ->
                val m = Engine.METRIC_MAP[k]!!
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(palette[i % palette.size]))
                    Spacer(Modifier.width(4.dp))
                    Text(m.label, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(6.dp))

        if (singleKey != null) {
            val m = Engine.METRIC_MAP[singleKey]!!
            val pts = scansAsc.filter { Engine.scanValue(it, singleKey) != null }
            if (pts.isEmpty()) {
                EmptyBoxHint("所选指标暂无数据，新增记录后自动生成趋势")
                return
            }
            val vals = pts.map { Engine.scanValue(it, singleKey)!! }
            val refHi = m.refMax
            val refLo = m.refMin
            val dataMin = vals.minOrNull() ?: 0.0
            val dataMax = vals.maxOrNull() ?: 1.0
            val loBase = if (personalRanges) minOf(dataMin, refLo ?: dataMin) else dataMin
            val hiBase = if (personalRanges) maxOf(dataMax, refHi ?: dataMax) else dataMax
            val lo = loBase * 0.94
            val hi = hiBase * 1.06
            val span = (hi - lo).takeIf { it > 0.0001 } ?: 1.0
            val refVal: Double? = if (!personalRanges) null else (if (m.isWaist) (if (isFemale) 80.0 else 85.0) else refHi)

            if (pts.size == 1) {
                Box(modifier = Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
                    Text("当前仅 1 次数据：${Engine.formatNum(vals.first(), m.decimals)}${m.unit}\n再记录一次即可画出趋势线", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            } else {
                val first = vals.first()
                val last = vals.last()
                val diff = last - first
                Text("首末变化：${if (diff >= 0) "+" else ""}${Engine.formatNum(diff, m.decimals)} ${m.unit}", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
                Canvas(modifier = Modifier.fillMaxWidth().height(175.dp)) {
                    val padL = 52.dp.toPx()
                    val padR = 20.dp.toPx()
                    val padT = 22.dp.toPx()
                    val padB = 30.dp.toPx()
                    val w = size.width - padL - padR
                    val h = size.height - padT - padB
                    // grid lines
                    for (g in 0..3) {
                        val y = padT + h * g / 3f
                        drawLine(gridLineCol, Offset(padL, y), Offset(size.width - padR, y), strokeWidth = 1.5f)
                    }
                    if (refVal != null && refVal > lo && refVal < hi) {
                        val ry = padT + h * (1f - ((refVal - lo) / span).toFloat())
                        drawLine(FitGreen.copy(alpha = 0.55f), Offset(padL, ry), Offset(size.width - padR, ry), strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f))
                    }
                    val xy = vals.mapIndexed { i, v ->
                        val x = if (vals.size == 1) padL + w / 2 else padL + w * i / (vals.size - 1)
                        val y = padT + h * (1f - ((v - lo) / span).toFloat())
                        Offset(x, y)
                    }
                    val path = Path().apply { xy.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
                    drawPath(path, trendLineCol, style = Stroke(width = 5f))
                    xy.forEach { p -> drawCircle(FitGreen, radius = 7f, center = p); drawCircle(Color.White, radius = 3f, center = p) }
                }
                // Labels under chart
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("最低实测 ${Engine.formatNum(dataMin, m.decimals)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text((if (refVal != null && refVal > lo && refVal < hi) "虚线参考线 ${Engine.formatNum(refVal, m.decimals)}${m.unit} ｜ " else "") + "最高实测 ${Engine.formatNum(dataMax, m.decimals)}${m.unit}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${pts.first().date.takeLast(5)}: ${Engine.formatNum(vals.first(), m.decimals)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${pts.last().date.takeLast(5)}: ${Engine.formatNum(vals.last(), m.decimals)}${m.unit}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        } else {
            // Multi-metric normalized trend
            val validSeries = selectedKeys.mapNotNull { k ->
                val pts = scansAsc.filter { Engine.scanValue(it, k) != null }
                if (pts.isEmpty()) null else Triple(k, pts, pts.map { Engine.scanValue(it, k)!! })
            }
            if (validSeries.isEmpty()) {
                EmptyBoxHint("暂无数据")
                return
            }
            val maxN = validSeries.maxOf { it.second.size }
            Text("多指标模式：按各自最小~最大范围归一化走势（越高代表相对自己越高），看方向不看刻度", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Canvas(modifier = Modifier.fillMaxWidth().height(170.dp)) {
                val pad = 22.dp.toPx()
                val w = size.width - pad * 2
                val h = size.height - pad * 2
                for (g in 0..3) {
                    val y = pad + h * g / 3f
                    drawLine(gridLineCol, Offset(pad, y), Offset(size.width - pad, y), strokeWidth = 1.5f)
                }
                validSeries.forEachIndexed { idx, (_, _, vals) ->
                    val minV = vals.minOrNull() ?: 0.0
                    val maxV = vals.maxOrNull() ?: 1.0
                    val sp = (maxV - minV).takeIf { it > 0.0001 } ?: 1.0
                    val col = palette[idx % palette.size]
                    val xy = vals.mapIndexed { i, v ->
                        val x = if (vals.size == 1) pad + w / 2 else pad + w * i / (vals.size - 1)
                        val y = pad + h * (1f - ((v - minV) / sp).toFloat())
                        Offset(x, y)
                    }
                    val path = Path().apply { xy.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
                    drawPath(path, col, style = Stroke(width = 4f))
                    xy.forEach { p -> drawCircle(col, radius = 6f, center = p) }
                }
            }
            // Show first->last deltas per metric
            validSeries.forEach { (k, _, vals) ->
                val m = Engine.METRIC_MAP[k]!!
                val d = vals.last() - vals.first()
                Text("${m.label}：${Engine.formatNum(vals.first(), m.decimals)} → ${Engine.formatNum(vals.last(), m.decimals)}${m.unit}（变化 ${if (d >= 0) "+" else ""}${Engine.formatNum(d, m.decimals)}）", fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

private fun refValSafe(m: com.personal.fitlog.core.MetricMeta): Double = (if (m.isWaist) 85.0 else m.refMax) ?: 0.0

@Composable
private fun NumField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    SoftTextField(
        value = value,
        onValueChange = { s -> onChange(s.filter { it.isDigit() || it == '.' }) },
        label = { Text(label, fontSize = 11.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
        modifier = modifier
    )
}

@Composable
private fun BodyScanEntryDialog(
    initial: BodyScan?,
    latestPrevious: BodyScan?,
    state: AppState,
    app: FitApplication,
    onDismiss: () -> Unit,
    onSave: (BodyScan) -> Unit,
    toast: (String) -> Unit
) {
    var fullMode by remember { mutableStateOf(initial != null && (initial.visceralFat != null || initial.bodyFatPct != null || initial.source == "T6100")) }
    var date by remember { mutableStateOf(initial?.date ?: LocalDate.now().toString()) }
    val fields = remember { mutableStateMapOf<String, String>() }

    fun loadFromScan(s: BodyScan?) {
        fields.clear()
        Engine.METRICS.forEach { m ->
            val v = s?.let { Engine.scanValue(it, m.key) }
            fields[m.key] = if (v == null) "" else Engine.formatNum(v, m.decimals)
        }
    }

    LaunchedEffect(Unit) { loadFromScan(initial) }

    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var source by remember { mutableStateOf(initial?.source ?: "manual") }
    var aiDraftSource by remember { mutableStateOf("") } // V2.15.0: non-blank once AI recognition filled an editable draft
    var showPasteJson by remember { mutableStateOf(false) }
    var showAiDialog by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val aiClient = remember { AiClient() }

    fun currentBodyDraft(): com.personal.fitlog.core.ai.BodyScanDraft = com.personal.fitlog.core.ai.BodyScanDraft(
        date = date.trim(),
        weightKg = fields["weightKg"]?.trim()?.takeIf { it.isNotEmpty() }?.toDoubleOrNull(),
        bodyFatPct = fields["bodyFatPct"]?.trim()?.takeIf { it.isNotEmpty() }?.toDoubleOrNull(),
        skeletalMuscleKg = fields["skeletalMuscleKg"]?.trim()?.takeIf { it.isNotEmpty() }?.toDoubleOrNull(),
        waistCm = fields["waistCm"]?.trim()?.takeIf { it.isNotEmpty() }?.toDoubleOrNull(),
        source = aiDraftSource.ifBlank { source }
    )

    fun applyJsonText(jsonText: String): String? {
        return runCatching {
            val map = Engine.parseBodyScanJson(jsonText)
            if (map.isEmpty()) throw IllegalArgumentException("未识别到有效体测数值字段（请确认键名如 weightKg/bodyFatPct）")
            for ((k, v) in map) fields[k] = v?.let { Engine.formatNum(it, 2) } ?: ""
            null
        }.getOrElse { "JSON 解析失败：${it.message}" }
    }

    SafeFormDialog(
        title = if (initial == null) "新增体测记录" else "编辑体测记录",
        onDismiss = onDismiss,
        confirmText = "保存记录",
        dismissText = "取消",
        errorMessage = error.ifBlank { null },
        onConfirm = saveCheck@{

                fun d(k: String) = fields[k]?.trim()?.takeIf { it.isNotEmpty() }?.toDoubleOrNull()
                val parsedDate = runCatching { LocalDate.parse(date.trim()) }.getOrNull()
                if (parsedDate == null) { error = "日期格式须为 YYYY-MM-DD（如 2026-12-30）"; return@saveCheck }
                if (parsedDate.isAfter(LocalDate.now())) { error = "测量日期不能晚于今天"; return@saveCheck }
                // V2.15.0 (AI-3): AI-filled editable draft must pass MultimodalDraftGuard; save tap is explicit confirmation
                if (aiDraftSource.isNotBlank()) {
                    val draft = currentBodyDraft()
                    val draftErrors = com.personal.fitlog.core.ai.MultimodalDraftGuard.validateBodyScanDraft(draft)
                    if (draftErrors.isNotEmpty()) { error = "AI 体测草稿需修正：" + draftErrors.joinToString("；"); return@saveCheck }
                    if (!com.personal.fitlog.core.ai.MultimodalDraftGuard.canWriteBodyScan(draft, userConfirmed = true)) { error = "AI 体测草稿未通过确认校验，未写入"; return@saveCheck }
                }
                val w = d("weightKg")
                val waist = d("waistCm")
                if (!fullMode) {
                    if (w == null && waist == null) { error = "请至少填写体重或腰围中的一项"; return@saveCheck }
                    val hM = (state.userProfile.heightCm.takeIf { it > 100 } ?: 170.0) / 100.0
                    val bmi = if (w != null) Math.round(w / (hM * hM) * 10) / 10.0 else null
                    onSave(
                        BodyScan(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            date = parsedDate.toString(), source = "manual", updatedAt = System.currentTimeMillis(),
                            weightKg = w, waistCm = waist, bmi = bmi, notes = notes
                        )
                    )
                    return@saveCheck
                }
                val countNonNull = fields.values.count { it.trim().isNotEmpty() }
                if (countNonNull == 0) { error = "请至少填写一项测量数值"; return@saveCheck }
                val wFinal = w ?: metricValLatestFull(state, "weightKg")
                val bfKg = d("bodyFatKg") ?: if (wFinal != null && d("bodyFatPct") != null) Math.round(wFinal * d("bodyFatPct")!!) / 100.0 else null
                val ff = d("fatFreeMassKg") ?: if (wFinal != null && bfKg != null) Math.round((wFinal - bfKg) * 10) / 10.0 else null
                val hM = (state.userProfile.heightCm.takeIf { it > 100 } ?: 170.0) / 100.0
                val bmi = d("bmi") ?: if (wFinal != null) Math.round(wFinal / (hM * hM) * 10) / 10.0 else null
                onSave(
                    BodyScan(
                        id = initial?.id ?: UUID.randomUUID().toString(),
                        date = parsedDate.toString(),
                        source = source.trim().ifBlank { "体测仪" },
                        updatedAt = System.currentTimeMillis(),
                        weightKg = w, waistCm = waist,
                        bmi = bmi, bodyFatPct = d("bodyFatPct"), bodyFatKg = bfKg,
                        skeletalMuscleKg = d("skeletalMuscleKg"), muscleMassKg = d("muscleMassKg"),
                        fatFreeMassKg = ff, visceralFat = d("visceralFat"),
                        bodyWaterKg = d("bodyWaterKg"), inorganicSaltKg = d("inorganicSaltKg"),
                        proteinKg = d("proteinKg"), bmrKcal = d("bmrKcal"),
                        whr = d("whr"), healthScore = d("healthScore")?.toInt(), physicalAge = d("physicalAge")?.toInt(),
                        chestCm = d("chestCm"), armCm = d("armCm"), hipCm = d("hipCm"),
                        notes = notes
                    )
                )
        }
    ) {
                HorizontalChipRow {
                    ChoiceChipSimple("快速称重（仅体重+腰围）", !fullMode, { fullMode = false; source = "manual" }, selectedColor = LocalFitPalette.current.buttonBg)
                    ChoiceChipSimple("完整体测全指标", fullMode, { fullMode = true; if (source == "manual") source = "体测仪" }, selectedColor = LocalFitPalette.current.buttonBg)
                }
                Spacer(Modifier.height(8.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftTextField(value = date, onValueChange = { date = it }, label = { Text("日期 YYYY-MM-DD") }, singleLine = true, modifier = Modifier.weight(1.2f))
                    SoftTextField(value = source, onValueChange = { source = it }, label = { Text("来源") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TonalButton(
                        onClick = {
                            if (latestPrevious != null) { loadFromScan(latestPrevious); toast("已带入上次数据，修改有变化的项即可") }
                            else toast("暂无更早的体测记录可带入")
                        },
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)
                    ) { Text("带入上次数据", fontSize = 11.5.sp) }
                    TonalButton(onClick = { showPasteJson = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) { Text("粘贴 JSON", fontSize = 11.5.sp) }
                    TonalButton(onClick = { showAiDialog = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) { Text("✨ AI识别", fontSize = 11.5.sp) }
                }
                if (aiDraftSource.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    com.personal.fitlog.ui.common.AiBlockView(
                        block = com.personal.fitlog.core.ai.MultimodalDraftGuard.bodyDraftBlock(currentBodyDraft())
                    )
                }
                Spacer(Modifier.height(10.dp))

                val keysToShow = if (fullMode) Engine.METRICS.map { it.key } else listOf("weightKg", "waistCm")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    keysToShow.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            pair.forEach { k ->
                                val m = Engine.METRIC_MAP[k]!!
                                val lbl = if (m.unit.isNotEmpty()) "${m.label} (${m.unit})" else m.label
                                NumField(lbl, fields[k] ?: "", { fields[k] = it }, modifier = Modifier.weight(1f))
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                SoftTextField(value = notes, onValueChange = { notes = it }, label = { Text("备注（如 晨起空腹/服用肌酸中）") }, modifier = Modifier.fillMaxWidth())

                if (state.seededBaseline) {
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = {
                        loadFromScan(SeedData.initialBodyScan())
                        date = SeedData.initialBodyScan().date
                        fullMode = true
                        toast("已填入个人初始 T6100 基线模板，可修改数值后保存")
                    }) { Text("用个人初始 T6100 基线填入参考模板", fontSize = 11.5.sp) }
                }

    }

    if (showPasteJson) {
        var jText by remember { mutableStateOf("") }
        var jErr by remember { mutableStateOf("") }
        SafeFormDialog(
            title = "粘贴体测 JSON",
            onDismiss = { showPasteJson = false },
            confirmText = "解析回填",
            dismissText = "取消",
            errorMessage = jErr.ifBlank { null },
            onConfirm = {
                val err = applyJsonText(jText)
                if (err == null) {
                    showPasteJson = false
                    toast("JSON 已回填，核对后点保存")
                } else jErr = err
            },
            fillFraction = 0.65f
        ) {
            SoftTextField(value = jText, onValueChange = { jText = it; jErr = "" }, modifier = Modifier.heightIn(min = 150.dp), placeholder = { Text("{\"weightKg\":65.0,\"waistCm\":83,...}", maxLines = 1, overflow = TextOverflow.Ellipsis) })
        }
    }

    if (showAiDialog) {
        var aiText by remember { mutableStateOf("") }
        var aiBusy by remember { mutableStateOf(false) }
        var aiErr by remember { mutableStateOf("") }
        var photoB64 by remember { mutableStateOf<String?>(null) }

        val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { aiClient.uriToBase64Jpeg(context, uri, maxDim = 1280, quality = 85) } }
                        .onSuccess { photoB64 = it; aiErr = "" }
                        .onFailure { aiErr = it.message ?: "照片读取失败" }
                }
            }
        }

        SafeFormDialog(
            title = "✨ AI 识别体测单回填",
            onDismiss = { if (!aiBusy) showAiDialog = false },
            confirmText = if (aiBusy) "AI 识别中..." else "识别并回填",
            confirmEnabled = !aiBusy,
            dismissText = "取消",
            errorMessage = aiErr.ifBlank { null },
            fillFraction = 0.8f,
            onConfirm = {
                aiBusy = true; aiErr = ""
                scope.launch {
                    try {
                        aiClient.parseBodyScan(state.settings, aiText, photoB64)
                            .onSuccess { jsonStr ->
                                val parseErr = applyJsonText(jsonStr)
                                if (parseErr == null) {
                                    fullMode = true
                                    aiDraftSource = "ai_vision"
                                    showAiDialog = false
                                    toast("AI 已识别并回填为可编辑草稿，请核对后点「保存记录」确认（保存前不会写入）")
                                } else {
                                    aiErr = "AI 返回内容未通过数值校验，请补充文字描述再试：$parseErr"
                                }
                            }
                            .onFailure { aiErr = it.message ?: "识别失败，请检查 AI 配置（照片识别需支持看图的模型）" }
                    } finally {
                        aiBusy = false
                    }
                }
            }
        ) {
            Text("拍一张体测报告照片（需支持看图的主模型或视觉模型），或粘贴报告文字。AI 只负责把数值填进表单，核对无误后再保存。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            TonalButton(onClick = { pickPhoto.launch("image/*") }, enabled = !aiBusy, modifier = Modifier.fillMaxWidth()) {
                Text(if (photoB64 == null) "📷 选择体测单照片" else "✓ 已选择照片（点击更换）", fontSize = 12.sp)
            }
            Spacer(Modifier.height(8.dp))
            SoftTextField(value = aiText, onValueChange = { aiText = it; aiErr = "" }, label = { Text("或粘贴报告文字/数值") }, maxLines = 5, modifier = Modifier.fillMaxWidth())
        }
    }
}


private fun metricValLatestFull(state: AppState, k: String): Double? {
    return state.bodyScans.sortedWith(compareByDescending<BodyScan> { it.date }.thenByDescending { it.updatedAt })
        .firstNotNullOfOrNull { s -> Engine.scanValue(s, k) }
}
