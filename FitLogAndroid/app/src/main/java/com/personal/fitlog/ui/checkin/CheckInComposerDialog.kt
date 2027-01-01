package com.personal.fitlog.ui.checkin

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.LogicV2
import com.personal.fitlog.data.PhotoStorage
import com.personal.fitlog.model.CheckInItem
import com.personal.fitlog.model.MealAiDetail
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.nutrition.FoodAiAnalyzerPanel
import com.personal.fitlog.ui.nutrition.toMealAiDetail
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import com.personal.fitlog.ui.common.SafeDialogFrame
import androidx.compose.ui.text.style.TextOverflow

@Composable
fun CheckInComposerDialog(
    state: com.personal.fitlog.model.AppState,
    app: FitApplication,
    onDismiss: () -> Unit,
    onPublished: (CheckInItem, Boolean) -> Unit, // item, withPoster
    toast: (String) -> Unit
) {
    val context = LocalContext.current
    val repo = app.repo
    val scope = rememberCoroutineScope()

    val hour = LocalTime.now().hour
    val defaultSlot = when (hour) {
        in 10..14 -> "lunch"
        in 15..17 -> "pre_workout"
        in 18..20 -> "dinner"
        else -> "other"
    }

    fun cleanSlotName(sid: String): String {
        val lbl = state.settings.mealSlots.firstOrNull { it.id == sid }?.label
            ?: when (sid) { "breakfast" -> "早餐"; "lunch" -> "午餐"; "pre_workout" -> "练前加餐"; "dinner" -> "晚餐"; "other" -> "其他/加餐"; else -> "加餐" }
        return lbl.replace(Regex("^\\d{2}:\\d{2}\\s*"), "").substringBefore("（").substringBefore(" /").trim()
    }

    fun defaultTitleFor(t: String, sid: String): String = when (t) {
        "meal" -> "${cleanSlotName(sid)}打卡"
        "workout" -> "今日训练打卡"
        "body" -> "体重腰围打卡"
        else -> "今日状态打卡"
    }

    var type by remember { mutableStateOf("meal") }
    var title by remember { mutableStateOf("") } // empty -> uses placeholder, avoids cursor inside prefilled text
    var note by remember { mutableStateOf("") }
    var slotId by remember { mutableStateOf(defaultSlot) }
    var kcal by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf("") }
    var waist by remember { mutableStateOf("") }
    var photoNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedTags by remember { mutableStateOf(setOf<String>()) }
    var syncMeals by remember { mutableStateOf(true) }
    var syncBody by remember { mutableStateOf(true) }
    var showAiPanel by remember { mutableStateOf(false) }
    var mealAiDetail by remember { mutableStateOf<MealAiDetail?>(null) }
    var error by remember { mutableStateOf("") }
    var wVol by remember { mutableStateOf("") }
    var wDurMin by remember { mutableStateOf("") }
    var wSets by remember { mutableStateOf("") }

    val addedTempPhotos = remember { mutableStateListOf<String>() }
    var published by remember { mutableStateOf(false) }

    fun cleanupTempPhotosIfNeeded() {
        if (!published) {
            val refs = LogicV2.allReferencedPhotos(repo.state.value)
            PhotoStorage.deletePhotos(context, addedTempPhotos.filterNot { it in refs })
        }
    }

    val onCamSaved = rememberCameraCapture(
        onSaved = { name -> photoNames = (photoNames + name).take(6); addedTempPhotos.add(name) },
        onError = { toast(it) }
    )
    val onGallery = rememberGalleryMultiPicker(maxCount = 6 - photoNames.size, onPicked = { uris ->
        scope.launch {
            val names = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri -> runCatching { PhotoStorage.importImage(context, uri) }.getOrNull() }
            }
            photoNames = (photoNames + names).take(6)
            addedTempPhotos.addAll(names)
        }
    })

    fun fillWorkoutFromHistoryOrDraft() {
        val d = state.draft
        val doneSets = d?.exercises?.flatMap { ex -> ex.sets.filter { it.done && !it.warmup }.map { it to ex.isDuration } } ?: emptyList()
        if (doneSets.isNotEmpty() && d != null) {
            val vol = doneSets.filter { !it.second }.sumOf { it.first.kg * it.first.reps }.toInt()
            wVol = vol.toString()
            wSets = doneSets.size.toString()
            val st = d.startedAtMs
            if (st != null) wDurMin = (((System.currentTimeMillis() - st) / 60000L).coerceIn(1L, 600L)).toString()
        } else {
            val recent = state.history.firstOrNull()
            if (recent != null) {
                wVol = recent.volumeKg.toInt().toString()
                wDurMin = (recent.durationSec / 60).toString()
                wSets = recent.totalSets.toString()
            }
        }
    }

    fun switchType(t: String) {
        if (type == t) return
        type = t
        error = ""
        title = "" // clear to placeholder so user never types inside auto text
        when (t) {
            "workout" -> fillWorkoutFromHistoryOrDraft()
            "body" -> {
                val w = state.bodyScans.filter { it.weightKg != null && it.weightKg > 0 }.maxByOrNull { it.date }?.weightKg
                if (w != null && weight.isBlank()) weight = EngineFormat(w)
            }
            else -> {}
        }
    }

    fun publish(withPoster: Boolean) {
        val finalTitle = title.trim().ifBlank { defaultTitleFor(type, slotId) }
        if (type == "body" && weight.toDoubleOrNull() == null && waist.toDoubleOrNull() == null && photoNames.isEmpty()) {
            error = "体测打卡请至少填写体重、腰围中的一项，或附一张体态照片"
            return
        }
        error = ""
        val item = CheckInItem(
            id = "ci_${System.currentTimeMillis()}_${(100..999).random()}",
            type = type,
            date = LocalDate.now().toString(),
            timeMs = System.currentTimeMillis(),
            title = finalTitle,
            note = note.trim(),
            photoNames = photoNames,
            tags = selectedTags.toList(),
            kcal = if (type == "meal") kcal.toIntOrNull() else null,
            proteinG = if (type == "meal") protein.toIntOrNull() else null,
            slotId = if (type == "meal") slotId else null,
            volumeKg = if (type == "workout") wVol.toIntOrNull() else null,
            durationSec = if (type == "workout") (wDurMin.toIntOrNull() ?: 0) * 60 else null,
            setsDone = if (type == "workout") wSets.toIntOrNull() else null,
            weightKg = if (type == "body") weight.toDoubleOrNull() else null,
            waistCm = if (type == "body") waist.toDoubleOrNull() else null,
            aiDetail = if (type == "meal") mealAiDetail else null
        )
        val saved = repo.addCheckIn(
            item,
            syncToMeals = syncMeals && type == "meal" && (item.kcal ?: 0) > 0,
            syncToBody = syncBody && type == "body",
            mealAiDetail = if (type == "meal") mealAiDetail else null
        )
        published = true
        onPublished(saved, withPoster)
        onDismiss()
    }

    Dialog(
        onDismissRequest = { cleanupTempPhotosIfNeeded(); onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        SafeDialogFrame(
        fixedHeightFraction = 0.92f,
        maxHeightFraction = 0.92f,
        widthFraction = 0.94f,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
Column(modifier = Modifier.fillMaxSize()) {
                // Fixed header
                Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("发布打卡 · 汇报给教练", fontWeight = FontWeight.Black, fontSize = 17.sp)
                    IconButton(onClick = { cleanupTempPhotosIfNeeded(); onDismiss() }) { Text("✕", fontSize = 17.sp) }
                }

                // Scrollable body
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
                ) {
                    HorizontalChipRow {
                        listOf("meal" to "🍚 饮食", "workout" to "🏋️ 训练", "body" to "📏 体测", "daily" to "✨ 日常").forEach { (k, lbl) ->
                            ChoiceChipSimple(lbl, type == k, { switchType(k) }, selectedColor = LocalFitPalette.current.heroBg)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    SoftTextField(
                        value = title, onValueChange = { title = it },
                        label = { Text("标题（留空自动用默认标题）") },
                        placeholder = { Text(defaultTitleFor(type, slotId)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(8.dp))
                    if (photoNames.isNotEmpty()) {
                        PhotoCollageGrid(photoNames)
                        Spacer(Modifier.height(4.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Box(modifier = Modifier.heightIn(min = 40.dp).clickable { photoNames = photoNames.dropLast(1) }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { Text("移除最后一张", fontSize = 11.sp, color = FitRed) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TonalButton(onClick = onCamSaved, modifier = Modifier.weight(1f)) { Text("📷 拍照", fontSize = 12.sp) }
                        TonalButton(onClick = onGallery, modifier = Modifier.weight(1f)) { Text("🖼 相册多选", fontSize = 12.sp) }
                    }

                    Spacer(Modifier.height(8.dp))
                    SoftTextField(value = note, onValueChange = { note = it }, label = { Text("心得 / 想对教练说的话（选填）") }, placeholder = { Text("例如：食堂外食，鸡腿去皮了 / 今天状态不错", maxLines = 1, overflow = TextOverflow.Ellipsis) }, modifier = Modifier.fillMaxWidth(), minLines = 1, maxLines = 3)

                    // Meal specific
                    if (type == "meal") {
                        Spacer(Modifier.height(8.dp))
                        Text("餐次", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                            state.settings.mealSlots.forEach { s ->
                                val shortL = s.label.replace(Regex("^\\d{2}:\\d{2}\\s*"), "").substringBefore("（").substringBefore(" /").trim()
                                ChoiceChipSimple(shortL, slotId == s.id, { slotId = s.id })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SoftTextField(value = kcal, onValueChange = { kcal = it.filter { c -> c.isDigit() } }, label = { Text("热量 kcal（选填）") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                            SoftTextField(value = protein, onValueChange = { protein = it.filter { c -> c.isDigit() } }, label = { Text("蛋白质 g（选填）") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    if (showAiPanel) "收起 AI 识菜分析 ▲" else "✨ 拍照/描述 → AI 识菜营养分析（自动填入热量蛋白） ▼",
                                    fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = LocalFitPalette.current.accentSoftText,
                                    modifier = Modifier.clickable { showAiPanel = !showAiPanel }
                                )
                                if (showAiPanel) {
                                    Spacer(Modifier.height(8.dp))
                                    FoodAiAnalyzerPanel(
                                        state,
                                        ensureTrialInstallId = { repo.ensureTrialInstallId() },
                                        onTrialRemaining = { fen -> repo.update { st -> st.copy(settings = st.settings.copy(aiTrialRemainingFen = fen)) } },
                                        onBaiduRemaining = { rem -> repo.update { st -> st.copy(settings = st.settings.copy(aiTrialBaiduRemaining = rem)) } }
                                    ) { analysis, photos, engineLabel ->
                                        if (analysis.name.isNotBlank()) title = analysis.name.take(20)
                                        if (analysis.kcal > 0) kcal = analysis.kcal.toInt().toString()
                                        if (analysis.proteinG > 0) protein = analysis.proteinG.toInt().toString()
                                        if (photoNames.isEmpty() && photos.isNotEmpty()) {
                                            photoNames = photos.take(3)
                                            addedTempPhotos.addAll(photos.take(3))
                                        }
                                        mealAiDetail = analysis.toMealAiDetail(engineLabel.ifBlank { "AI 营养分析" })
                                        toast("已填入菜名与热量蛋白，核对分量后再发布（AI 建议仅你自己可见）")
                                    }
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { syncMeals = !syncMeals }) {
                            Checkbox(checked = syncMeals, onCheckedChange = { syncMeals = it })
                            Text("填了热量时同步记入首页账本（只发图不填热量不会记 0kcal 假账）", fontSize = 11.5.sp)
                        }
                    }

                    // Workout specific
                    if (type == "workout") {
                        Spacer(Modifier.height(8.dp))
                        Text("成绩数据（可带入今日未归档勾选或历史记录）", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                            TonalButton(onClick = { fillWorkoutFromHistoryOrDraft() }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 6.dp)) {
                                Text("带入今日/最近一次", fontSize = 11.sp)
                            }
                            state.history.take(4).forEach { s ->
                                ChoiceChipSimple(s.date.takeLast(5), false, {
                                    title = "${s.planName} 打卡"
                                    note = s.cardioNote
                                    wVol = s.volumeKg.toInt().toString()
                                    wDurMin = (s.durationSec / 60).toString()
                                    wSets = s.totalSets.toString()
                                })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SoftTextField(value = wVol, onValueChange = { wVol = it.filter { c -> c.isDigit() } }, label = { Text("容量 kg") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                            SoftTextField(value = wDurMin, onValueChange = { wDurMin = it.filter { c -> c.isDigit() } }, label = { Text("时长(分)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                            SoftTextField(value = wSets, onValueChange = { wSets = it.filter { c -> c.isDigit() } }, label = { Text("正式组") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        }
                    }

                    // Body specific
                    if (type == "body") {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SoftTextField(value = weight, onValueChange = { weight = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("体重 kg") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                            SoftTextField(value = waist, onValueChange = { waist = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("腰围 cm") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { syncBody = !syncBody }) {
                            Checkbox(checked = syncBody, onCheckedChange = { syncBody = it })
                            Text("同步记入体测档案与趋势曲线", fontSize = 12.sp)
                        }
                    }

                    // Tags
                    Spacer(Modifier.height(8.dp))
                    Text("加分小标签（多选）", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    FlowRowSimple(
                        items = listOf("干净饮食", "去皮了", "少油少盐", "蔬菜吃够", "高蛋白", "练到位了", "状态在线"),
                        content = { t ->
                            val sel = t in selectedTags
                            ChoiceChipSimple(if (sel) "✓ $t" else t, sel, { selectedTags = if (sel) selectedTags - t else selectedTags + t })
                        }
                    )

                    if (error.isNotBlank()) Text(error, color = FitRed, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(8.dp))
                }

                // Fixed bottom action bar (never hidden behind IME or pushed off screen)
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp, shadowElevation = 8.dp) {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Button(
                            onClick = { publish(withPoster = false) },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = LocalFitPalette.current.buttonBg, contentColor = LocalFitPalette.current.buttonText)
                        ) { Text("保存打卡（发到时间线）", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp) }
                        Spacer(Modifier.height(6.dp))
                        TonalButton(
                            onClick = { publish(withPoster = true) },
                            modifier = Modifier.fillMaxWidth().height(44.dp)
                        ) { Text("保存并生成海报发微信", fontWeight = FontWeight.Bold, fontSize = 13.5.sp) }
                    }
                }
            }
    }
    }
}

@Composable
private fun <T> FlowRowSimple(items: List<T>, content: @Composable (T) -> Unit) {
    HorizontalChipRow {
        items.forEach { content(it) }
    }
}

private fun EngineFormat(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()
