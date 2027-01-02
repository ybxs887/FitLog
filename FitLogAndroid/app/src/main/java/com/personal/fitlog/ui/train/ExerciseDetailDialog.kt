package com.personal.fitlog.ui.train

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.model.PlanExercise
import com.personal.fitlog.model.TutorialLink
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.muscle.EquipmentIconView
import com.personal.fitlog.ui.muscle.MiniBodyMapThumb
import com.personal.fitlog.ui.theme.*
import com.personal.fitlog.core.muscle.MuscleCatalogRepo
import java.net.URLEncoder
import kotlinx.coroutines.launch
import com.personal.fitlog.ui.common.SafeDialogFrame

/** Converts a LibraryExercise into a ready-to-use PlanExercise (shared by row button, detail dialog, custom-create). */
fun planExerciseFromLibrary(lib: LibraryExercise): PlanExercise {
    val w = lib.defaultWeightKg.coerceAtLeast(0.0)
    val isStretchLike = lib.trainingType == "stretch" || lib.pattern == "mobility"
    val isHiit = lib.trainingType == "hiit"
    val isBw = w <= 0.0 || lib.isDuration || lib.equipment.contains("徒手") || lib.equipment.contains("弹力带") || isStretchLike || isHiit
    val defaultSets = if (isStretchLike) 2 else 3
    val (defaultMin, defaultMax) = when {
        isStretchLike && lib.isDuration -> 30 to 30
        isStretchLike -> (if (lib.category.contains("热身")) 6 else 10).let { it to it }
        isHiit && lib.isDuration -> 30 to 30
        isHiit -> 12 to 12
        lib.isDuration -> 30 to 45
        else -> 12 to 15
    }
    val stretchPerSide = isStretchLike && (lib.name.contains("伟大的拉伸") || lib.category.contains("动态"))
    val base = PlanExercise(
        id = "lib_${lib.id}_${System.currentTimeMillis()}_${(100..999).random()}",
        name = lib.name, libId = lib.id,
        sets = defaultSets,
        minReps = defaultMin,
        maxReps = defaultMax,
        weightKg = if (isBw) 0.0 else w,
        stepKg = if (isBw) 0.0 else if (w <= 3.5) 1.0 else 2.5,
        restSec = lib.restSec.coerceIn(0, 600),
        isDuration = lib.isDuration,
        isBodyweight = isBw,
        pattern = lib.pattern,
        perSide = if (stretchPerSide) true else lib.equipment.contains("哑铃") && !lib.name.contains("高脚杯") && !lib.name.contains("仰卧上拉"),
        metricType = com.personal.fitlog.core.Engine.inferMetricType(lib.name, lib.pattern, lib.isDuration, isBw)
    )
    if (isHiit || isStretchLike) {
        // HIIT / 拉伸：不进入有氧分+km 归一化；按秒计时或按次记录，无重量、无容量
        return base.copy(
            metricType = if (lib.isDuration) "duration_sec" else "bodyweight_reps",
            targetMinutes = 0, targetDistanceKm = 0.0,
            isDuration = lib.isDuration, isBodyweight = true, weightKg = 0.0, stepKg = 0.0
        )
    }
    // V2.14.0: cardio rows get modality-specific defaults (treadmill speed/incline, rower distance, etc.)
    return com.personal.fitlog.core.CardioMetricCatalog.normalizePlanExercise(base, lib)
}


@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ExerciseDetailDialog(
    lib: LibraryExercise,
    customMediaUri: String? = null,
    onSetCustomMedia: (String) -> Unit,
    onDismiss: () -> Unit,
    onAddToPlan: ((PlanExercise) -> Unit)? = null,
    addButtonLabel: String = "加入本次训练",
    savedLinks: List<TutorialLink> = emptyList(),
    onAddLink: (String, String) -> Unit = { _, _ -> },
    onRemoveLink: (Int) -> Unit = {},
    onExploreMuscle: ((String) -> Unit)? = null,
    history: List<com.personal.fitlog.model.WorkoutSession> = emptyList()
) {
    val context = LocalContext.current
    val palette = LocalFitPalette.current
    var statusMsg by remember { mutableStateOf("") }
    var linkUrl by remember { mutableStateOf("") }
    var linkTitle by remember { mutableStateOf("") }
    var expandCustomTools by remember { mutableStateOf(false) }
    var pendingLinkDelete by remember { mutableStateOf<Int?>(null) }
    val detailScope = rememberCoroutineScope()
    val mediaRef = remember { BringIntoViewRequester() }
    val muscleRef = remember { BringIntoViewRequester() }
    val progressRef = remember { BringIntoViewRequester() }

    val cleanName = lib.name.substringBefore("（").substringBefore("/").trim()
    val smartQuery = when (lib.trainingType) {
       "stretch" -> "$cleanName 拉伸 正确姿势"
       "hiit" -> "$cleanName 新手 标准动作 教学"
        else -> "$cleanName 动作教学 发力细节"
    }

    fun openUrl(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { statusMsg = "无法打开链接，请检查是否安装了浏览器" }
    }

    fun openXiaohongshu() {
        val q = URLEncoder.encode(smartQuery, "UTF-8")
        val direct = Intent(Intent.ACTION_VIEW, Uri.parse("xhsdiscover://search/result?keyword=$q"))
        direct.setPackage("com.xingin.xhs")
        try {
            context.startActivity(direct)
        } catch (_: Exception) {
            openUrl("https://www.baidu.com/s?wd=site%3Axiaohongshu.com%20" + URLEncoder.encode("$cleanName 健身 教学", "UTF-8"))
        }
    }

    fun openBilibili() {
        val q = URLEncoder.encode(smartQuery, "UTF-8")
        val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse("bilibili://search?keyword=$q"))
        try {
            context.startActivity(appIntent)
        } catch (_: Exception) {
            openUrl("https://search.bilibili.com/all?keyword=$q")
        }
    }

    fun copyKeyword() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("action_search", smartQuery))
        statusMsg = "已复制搜索词「$smartQuery」"
    }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            onSetCustomMedia(uri.toString())
            statusMsg = "已绑定本地示范媒体，仅保存在你本机"
        }
    }

    val catalog = MuscleCatalogRepo.catalog
    val mInfo = catalog?.infoForExercise(lib)
    val eInfo = catalog?.equipmentFor(lib)
    val isLinkDark = palette.isDark

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SafeDialogFrame(
        fixedHeightFraction = 0.92f,
        maxHeightFraction = 0.92f,
        widthFraction = 0.95f,
        shape = RoundedCornerShape(24.dp),
        color = palette.surface
    ) {
Column(modifier = Modifier.fillMaxSize()) {
                // Fixed header (compact, no redundant "目录参考名" jargon)
                Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(lib.name, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = palette.onSurface)
                        if (lib.enName.isNotBlank() && lib.enName.lowercase() != lib.name.lowercase()) {
                            Text(lib.enName, fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1)
                        }
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "关闭详情", tint = palette.onSurfaceVariant) }
                }
                HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))

                // V2.29: 四个圆钮快捷动作（视频 / 肌群 / 进步曲线 / 加入训练）——不用在长详情里翻找
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DetailQuickAction("视频", Icons.Default.PlayArrow, Modifier.weight(1f)) { detailScope.launch { mediaRef.bringIntoView() } }
                    DetailQuickAction("肌群", Icons.Default.FitnessCenter, Modifier.weight(1f)) { detailScope.launch { muscleRef.bringIntoView() } }
                    DetailQuickAction("进步曲线", Icons.Default.ShowChart, Modifier.weight(1f)) { detailScope.launch { progressRef.bringIntoView() } }
                    if (onAddToPlan != null) {
                        DetailQuickAction(addButtonLabel.take(4), Icons.Default.Add, Modifier.weight(1f), primary = true) {
                            onAddToPlan(planExerciseFromLibrary(lib))
                            onDismiss()
                        }
                    }
                }
                HorizontalDivider(color = palette.outline.copy(alpha = 0.25f))

                // Scrollable body
                Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp)) {
                    ExerciseDemoView(lib = lib, customMediaUri = customMediaUri, modifier = Modifier.fillMaxWidth())

                    Spacer(Modifier.height(10.dp))
                    HorizontalChipRow {
                        TagPill(lib.category, bg = palette.accentSoft, fg = palette.accentSoftText)
                        if (lib.equipment.isNotBlank()) TagPill(lib.equipment)
                    }

                    // 真人视频教学跳转放在最前面：打开动作详情先看示范，再决定搜索/跟练
                    Spacer(Modifier.height(10.dp))
                    val brandPink = if (isLinkDark) Color(0xFFFF8A99) else Color(0xFFD91C38)
                    Surface(
                        modifier = Modifier.bringIntoViewRequester(mediaRef),
                        color = Color(0xFFFF2442).copy(alpha = if (isLinkDark) 0.12f else 0.05f),
                        border = BorderStroke(1.dp, Color(0xFFFF2442).copy(alpha = if (isLinkDark) 0.35f else 0.22f)),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(11.dp)) {
                            Text("真人视频教学参考", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = brandPink)
                            Text("跳转搜索关键词：$smartQuery", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp, modifier = Modifier.padding(vertical = 4.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PrimaryButton(
                                    onClick = { openXiaohongshu() },
                                    modifier = Modifier.height(44.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                                ) { Text("小红书搜索", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                                PrimaryButton(
                                    onClick = { openBilibili() },
                                    modifier = Modifier.height(44.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                                ) { Text("B站视频", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                                TonalButton(
                                    onClick = { copyKeyword() },
                                    modifier = Modifier.height(44.dp),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                                ) { Text("复制词", fontSize = 11.5.sp) }
                            }
                            val officialUrl: Pair<String, String>? = when (lib.id) {
                                in listOf("3593", "0770", "1760", "2267") -> Pair("央视深蹲标准教学", "https://tv.cctv.com/2018/05/15/VIDEGrqZqbDGa0KHnL5viNRH180515.shtml")
                                in listOf("0662", "0493", "0463") -> Pair("央视俯卧撑与平板支撑教学", "https://tv.cctv.com/2018/08/14/VIDE0hIeSrilnwPliJFYh8fr180814.shtml")
                                else -> null
                            }
                            officialUrl?.let { (label, url) ->
                                TextButton(onClick = { openUrl(url) }, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)) {
                                    Text("$label（官方示范）›", fontSize = 11.5.sp, color = if (isLinkDark) Color(0xFF7CC4FA) else FitBlue, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // 1. Muscle target card with mini body map highlight
                    if (mInfo != null && (mInfo.pText.isNotBlank() || mInfo.weights.isNotEmpty())) {
                        Spacer(Modifier.height(12.dp))
                        Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().bringIntoViewRequester(muscleRef)) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("练哪里 · 目标肌群", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                                    Spacer(Modifier.height(6.dp))
                                    if (mInfo.pText.isNotBlank()) {
                                        Text("主练：${mInfo.pText}", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText, lineHeight = 18.sp)
                                    }
                                    if (mInfo.sText.isNotBlank()) {
                                        Spacer(Modifier.height(3.dp))
                                        Text("协同：${mInfo.sText}", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                                    }
                                    if (onExploreMuscle != null && mInfo.prim.isNotEmpty()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                           "在人体肌肉地图中查看 ›",
                                            fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText,
                                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable {
                                                onDismiss()
                                                onExploreMuscle(mInfo.prim.first())
                                            }.padding(vertical = 4.dp)
                                        )
                                    }
                                }
                                MiniBodyMapThumb(weights = mInfo.weights, modifier = Modifier.size(width = 68.dp, height = 76.dp))
                            }
                        }
                    }

                    // 2. Equipment guide card with vector equipment illustration & tips
                    if (eInfo != null) {
                        Spacer(Modifier.height(12.dp))
                        Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    EquipmentIconView(icon = eInfo.icon, modifier = Modifier.size(64.dp))
                                    Spacer(Modifier.width(11.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("器械与用法", fontSize = 11.sp, color = palette.onSurfaceVariant)
                                        Text(eInfo.name, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                                        Spacer(Modifier.height(3.dp))
                                        Text(eInfo.desc, fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text("练哪里与发力特点：${eInfo.why}", fontSize = 11.5.sp, color = palette.accentSoftText, lineHeight = 17.sp)
                                Spacer(Modifier.height(6.dp))
                                eInfo.tips.forEachIndexed { i, t ->
                                    Text("${i + 1}. $t", fontSize = 11.5.sp, color = palette.onSurface, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp))
                                }
                                Spacer(Modifier.height(6.dp))
                                Text("注意：${eInfo.caution}", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                            }
                        }
                    }

                    if (lib.tip.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Surface(color = palette.accentSoft.copy(alpha = 0.7f), shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.padding(11.dp)) {
                                Text("动作要点与起步参考", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.accentSoftText)
                                Text(lib.tip, fontSize = 12.5.sp, lineHeight = 18.sp, color = palette.onSurface, modifier = Modifier.padding(top = 3.dp))
                            }
                        }
                    }

                    if (lib.steps.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("动作分步要领", fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = palette.onSurface)
                        lib.steps.forEachIndexed { i, step ->
                            Text("${i + 1}. $step", fontSize = 12.5.sp, lineHeight = 19.sp, color = palette.onSurface, modifier = Modifier.padding(top = 4.dp))
                        }
                    }

                    // Personal strength / volume / 1RM curve from real archived sets
                    Spacer(Modifier.height(14.dp))
                    ExerciseProgressCard(history = history, lib = lib, modifier = Modifier.fillMaxWidth().bringIntoViewRequester(progressRef))

                    // Collapsible custom links & local media management
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { expandCustomTools = !expandCustomTools },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("私藏教程链接与本地视频/动图管理 ${if (expandCustomTools) "▴" else "▾"}", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.onSurfaceVariant)
                        if (savedLinks.isNotEmpty()) Text("${savedLinks.size} 条收藏", fontSize = 11.sp, color = palette.accentSoftText)
                    }
                    if (expandCustomTools) {
                        if (savedLinks.isNotEmpty()) {
                            savedLinks.forEachIndexed { idx, l ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable { openUrl(l.url) },
                                    color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp)
                                ) {
                                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(l.title, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.onSurface, modifier = Modifier.weight(1f), maxLines = 1)
                                        Text("打开", fontSize = 11.sp, color = palette.accentSoftText, modifier = Modifier.padding(horizontal = 8.dp))
                                        Box(modifier = Modifier.size(width = 38.dp, height = 40.dp).clickable { pendingLinkDelete = idx }, contentAlignment = Alignment.Center) { Text("删", fontSize = 12.sp, color = FitRed, fontWeight = FontWeight.Bold) }
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            SoftTextField(value = linkTitle, onValueChange = { linkTitle = it }, label = { Text("标题", fontSize = 11.5.sp) }, singleLine = true, modifier = Modifier.weight(0.85f))
                            SoftTextField(value = linkUrl, onValueChange = { linkUrl = it }, label = { Text("粘贴 http 链接", fontSize = 11.5.sp) }, singleLine = true, modifier = Modifier.weight(1.5f))
                            PrimaryButton(
                                onClick = {
                                    if (linkUrl.isNotBlank()) {
                                        onAddLink(linkTitle, linkUrl)
                                        linkUrl = ""; linkTitle = ""
                                    }
                                },
                                modifier = Modifier.padding(top = 8.dp).height(44.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                            ) { Text("收藏", fontSize = 11.5.sp) }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TonalButton(onClick = { pickMedia.launch(arrayOf("video/*", "image/*")) }) {
                                Text(if (customMediaUri.isNullOrBlank()) "绑定本地视频/动图" else "更换本地媒体", fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                            }
                            if (!customMediaUri.isNullOrBlank()) {
                                TonalButton(onClick = { onSetCustomMedia(""); statusMsg = "已移除本地媒体绑定" }) {
                                    Text("移除", fontSize = 11.5.sp, color = FitRed)
                                }
                            }
                        }
                    }

                    if (statusMsg.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(statusMsg, fontSize = 11.5.sp, color = palette.accentSoftText, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.height(12.dp))
                }

                // Fixed bottom action bar (always above gesture bar / 3-button nav, never scrolls away)
                HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))
                Surface(color = palette.surface) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (onAddToPlan != null) {
                            TonalButton(onClick = onDismiss, modifier = Modifier.weight(0.7f).height(46.dp)) { Text("关闭", fontSize = 13.sp) }
                            PrimaryButton(
                                onClick = {
                                    onAddToPlan(planExerciseFromLibrary(lib))
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1.6f).height(46.dp)
                            ) { Text(addButtonLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                        } else {
                            TonalButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(44.dp)) { Text("关闭", fontSize = 13.sp) }
                        }
                    }
                }
            }
    }
    }

    pendingLinkDelete?.let { idxDel ->
        AlertDialog(
            onDismissRequest = { pendingLinkDelete = null },
            title = { Text("删除这条收藏链接？") },
            text = { Text("只移除收藏的教学链接，不影响动作与训练记录。") },
            confirmButton = {
                PrimaryButton(onClick = { onRemoveLink(idxDel); pendingLinkDelete = null }, shape = RoundedCornerShape(10.dp)) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingLinkDelete = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun DetailQuickAction(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    val palette = LocalFitPalette.current
    Column(
        modifier = modifier.clip(RoundedCornerShape(12.dp)).clickable { onClick() }.padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier.size(38.dp),
            shape = RoundedCornerShape(50),
            color = if (primary) palette.buttonBg else palette.accentSoft
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = if (primary) palette.buttonText else palette.accentSoftText, modifier = Modifier.size(19.dp))
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = if (primary) palette.onSurface else palette.onSurfaceVariant, maxLines = 1)
    }
}
