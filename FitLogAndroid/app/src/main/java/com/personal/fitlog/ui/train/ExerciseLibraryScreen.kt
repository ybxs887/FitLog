package com.personal.fitlog.ui.train

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.model.*
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object ThumbCache {
    val cache = LruCache<String, ImageBitmap>(80)
}

@Composable
fun LibraryThumb(lib: LibraryExercise, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bmp by produceState<ImageBitmap?>(initialValue = ThumbCache.cache.get(lib.id), key1 = lib.id, key2 = lib.img0) {
        if (value == null && lib.img0.isNotBlank()) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { context.assets.open(lib.img0).use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
            }
            if (loaded != null) ThumbCache.cache.put(lib.id, loaded)
            value = loaded
        }
    }
    val b = bmp
    if (b != null) {
        Surface(modifier = modifier, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Image(bitmap = b, contentDescription = lib.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    } else {
        MovementSchematicThumb(lib, modifier)
    }
}

/** Designed gradient + vector icon cover so exercises without a verified photo never look like blank boxes. */
@Composable
fun ExerciseCoverArt(lib: LibraryExercise?, modifier: Modifier = Modifier, fullBanner: Boolean = false) {
    val pattern = lib?.pattern ?: "push"
    val ttype = lib?.trainingType ?: "strength"
    val (c1, c2, icon) = when {
        ttype == "hiit" -> Triple(Color(0xFFE11D48), Color(0xFFFB7185), Icons.Default.Bolt)
        ttype == "cardio" || pattern == "cardio" -> Triple(Color(0xFF0284C7), Color(0xFF38BDF8), Icons.AutoMirrored.Filled.DirectionsRun)
        pattern == "mobility" || ttype == "stretch" -> Triple(Color(0xFF0891B2), Color(0xFF22D3EE), Icons.Default.SelfImprovement)
        pattern == "legs" -> Triple(Color(0xFF7C3AED), Color(0xFFA78BFA), Icons.Default.FitnessCenter)
        pattern == "pull" -> Triple(Color(0xFF0F766E), Color(0xFF2DD4BF), Icons.Default.FitnessCenter)
        pattern == "core" -> Triple(Color(0xFFD97706), Color(0xFFFBBF24), Icons.Default.Favorite)
        else -> Triple(Color(0xFFEA580C), Color(0xFFFB923C), Icons.Default.FitnessCenter)
    }
    val labelShort = when {
        ttype == "hiit" -> "HIIT 间歇"
        ttype == "cardio" || pattern == "cardio" -> "有氧训练"
        lib?.category == "泡沫轴放松" -> "泡沫轴放松"
        ttype == "stretch" -> (if (lib?.category == "练前动态热身") "动态热身" else "拉伸舒展")
        pattern == "legs" -> "臀腿力量"
        pattern == "pull" -> "拉力训练"
        pattern == "core" -> "核心稳定"
        else -> "力量塑形"
    }

    Surface(
        modifier = modifier,
        shape = if (fullBanner) RoundedCornerShape(16.dp) else RoundedCornerShape(12.dp),
        color = c1
    ) {
        Box(
            modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(c1, c2))),
            contentAlignment = Alignment.Center
        ) {
            if (!fullBanner) {
                Icon(icon, contentDescription = lib?.name, tint = Color.White, modifier = Modifier.size(26.dp))
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(52.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(lib?.name ?: "动作示范", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                    Text("$labelShort · 详细步骤见下方文字要领", fontSize = 11.sp, color = Color.White.copy(alpha = 0.88f))
                }
            }
        }
    }
}

@Composable
fun ExerciseLibraryView(
    state: AppState,
    app: FitApplication,
    toast: (String) -> Unit,
    onAddExercise: (PlanExercise) -> Unit,
    pickModeLabel: String? = null,
    onPickDirect: ((LibraryExercise) -> Unit)? = null,
    restrictPattern: String? = null,
    queryState: MutableState<String>? = null,
    typeFilterState: MutableState<String>? = null,
    muscleFilterState: MutableState<String>? = null,
    addButtonLabel: String = "+ 本次",
    detailAddLabel: String = "加入本次训练",
    onExploreMuscle: ((String) -> Unit)? = null,
    headerContent: (@Composable () -> Unit)? = null
,
    pinSearchBar: Boolean = false,
    muscleMapEntry: (@Composable () -> Unit)? = null
) {
    val repo = app.repo
    val palette = LocalFitPalette.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val hapticFb = androidx.compose.ui.platform.LocalHapticFeedback.current

    val qSt: MutableState<String> = queryState ?: remember { mutableStateOf("") }
    val tSt: MutableState<String> = typeFilterState ?: remember { mutableStateOf("all") }
    val mSt: MutableState<String> = muscleFilterState ?: remember { mutableStateOf("全部部位") }
    var query by qSt
    var typeFilter by tSt
    var muscleFilter by mSt

    var stretchType by rememberSaveable { mutableStateOf("全部") }
    var stretchPart by rememberSaveable { mutableStateOf("全部部位") }
    var onlySamePattern by remember { mutableStateOf(restrictPattern != null) }
    var detailLib by remember { mutableStateOf<LibraryExercise?>(null) }
    var showCreateCustom by remember { mutableStateOf(false) }
    val addedCounts = remember(state.draft?.exercises) {
        val mp = mutableMapOf<String, Int>()
        state.draft?.exercises?.forEach { de -> val key = de.libId.ifBlank { "NAME:" + de.name }; mp[key] = (mp[key] ?: 0) + 1 }
        mp
    }

    val all = remember(state.customExercises) { repo.allLibrary() }

    val stretchPartKeywords = remember {
        mapOf(
           "颈肩上背" to listOf("颈", "斜方", "上背", "菱形", "肩后束", "肩胛提"),
           "胸臂" to listOf("胸", "三头", "二头", "前臂"),
           "腰背侧腰" to listOf("腰", "腹", "竖脊", "背阔", "体侧", "脊柱"),
           "臀与髋部" to listOf("臀", "梨状", "内收", "髂腰", "髋屈"),
           "大腿后侧" to listOf("腘绳"),
           "大腿前侧" to listOf("股四头"),
           "小腿踝足" to listOf("小腿", "比目鱼", "腓骨", "跟腱")
        )
    }

    val filtered = remember(query, typeFilter, muscleFilter, stretchType, stretchPart, all, onlySamePattern, restrictPattern) {
        val q = query.trim().lowercase()
        all.filter { lib ->
            if (onlySamePattern && restrictPattern != null && lib.pattern != restrictPattern) return@filter false
            val ttype = lib.trainingType.ifBlank { "strength" }
            if (typeFilter != "all" && ttype != typeFilter) return@filter false

            if (typeFilter == "strength" && muscleFilter != "全部部位") {
                val catMap = mapOf("胸" to "胸部", "背" to "背部", "肩" to "肩部", "手臂" to "手臂", "腿臀" to "腿部", "核心" to "核心")
                val targetCat = catMap[muscleFilter]
                if (targetCat != null && lib.category != targetCat) return@filter false
            }
            if (typeFilter == "stretch") {
                if (stretchType != "全部" && lib.category != stretchType) return@filter false
                if (stretchPart != "全部部位") {
                    val kws = stretchPartKeywords[stretchPart] ?: emptyList()
                    if (lib.muscles.none { m -> kws.any { kw -> m.contains(kw) } }) return@filter false
                }
            }
            if (q.isEmpty()) true
            else lib.name.lowercase().contains(q) || lib.enName.lowercase().contains(q) || lib.ogName.lowercase().contains(q) || lib.aliases.any { it.lowercase().contains(q) } || lib.muscles.any { it.contains(q) }
        }
    }

    val searchBarRow: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SoftTextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("搜索：爬楼机 / 泡沫轴 / 下拉 / smith...", fontSize = 12.5.sp) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
                shape = RoundedCornerShape(12.dp)
            )
            if (pickModeLabel == null || onAddExercise != null) {
                TonalButton(onClick = { showCreateCustom = true }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
                    Text("自建", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // In plan-picker mode keep search pinned so it stays reachable while multi-picking;
        // in Train -> 动作库 tab let search scroll away with the list for a much larger browsing area.
        if (pickModeLabel != null || pinSearchBar) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) { searchBarRow() }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 90.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (headerContent != null) {
                item(key = "exercise_lib_custom_header") { headerContent() }
            }
            if (pickModeLabel == null && !pinSearchBar) {
                item(key = "library_search_bar_item") { searchBarRow() }
            if (muscleMapEntry != null) {
                item(key = "library_muscle_map_entry") { muscleMapEntry() }
            }
            }
            item(key = "library_filters_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 2.dp)) {
                    if (pickModeLabel != null) {
                        Surface(color = palette.accentSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(pickModeLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText, lineHeight = 17.sp)
                                if (restrictPattern != null) {
                                    Spacer(Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onlySamePattern = !onlySamePattern }) {
                                        Checkbox(checked = onlySamePattern, onCheckedChange = { onlySamePattern = it }, modifier = Modifier.size(20.dp), colors = CheckboxDefaults.colors(checkedColor = palette.buttonBg))
                                        Spacer(Modifier.width(6.dp))
                                        Text("只显示同发力模式动作（更安全）", fontSize = 11.5.sp, color = palette.onSurface)
                                    }
                                }
                            }
                        }
                    }

                    HorizontalChipRow {
                        listOf("all" to "全部", "strength" to "力量", "cardio" to "有氧", "hiit" to "HIIT间歇", "stretch" to "拉伸热身").forEach { (k, label) ->
                            ChoiceChipSimple(label, typeFilter == k, {
                                typeFilter = k
                                muscleFilter = "全部部位"
                            })
                        }
                    }
                    if (typeFilter == "strength") {
                        HorizontalChipRow {
                            listOf("全部部位", "胸", "背", "肩", "手臂", "腿臀", "核心").forEach { m ->
                                ChoiceChipSimple(m, muscleFilter == m, { muscleFilter = m }, selectedColor = palette.accentSoft, selectedContentColor = palette.accentSoftText)
                            }
                        }
                    }
                    if (typeFilter == "stretch") {
                        HorizontalChipRow {
                            listOf("全部", "练后静态拉伸", "泡沫轴放松", "练前动态热身").forEach { m ->
                                val lbl = if (m == "练后静态拉伸") "静态拉伸 (${all.count { it.category == m }})" else m
                                ChoiceChipSimple(lbl, stretchType == m, { stretchType = m }, selectedColor = palette.accentSoft, selectedContentColor = palette.accentSoftText)
                            }
                        }
                        HorizontalChipRow {
                            (listOf("全部部位") + stretchPartKeywords.keys.toList()).forEach { p ->
                                ChoiceChipSimple(p, stretchPart == p, { stretchPart = p })
                            }
                        }
                        Text("练前选「动态热身」，练后选「静态拉伸」，放松肌肉选「泡沫轴」", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                    }
                    if (typeFilter == "hiit" || typeFilter == "cardio") {
                        Text("有氧还是 HIIT 看强度与间歇：同一台爬楼机/划船机平稳踩 20 分钟是有氧，快慢交替就是间歇。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("共 ${filtered.size} 个动作 · 点卡片看要领与器械说明", fontSize = 11.sp, color = palette.onSurfaceVariant)
                        if (query.isNotBlank()) {
                            Text("清空搜索", fontSize = 11.sp, color = palette.accentSoftText, modifier = Modifier.clickable { query = "" }.padding(4.dp))
                        }
                    }
                    if (query.isNotBlank()) {
                        val qClean = query.trim()
                        val alreadyReported = state.exerciseSearchFeedback.any { it.equals(qClean, ignoreCase = true) }
                        Text(
                            if (alreadyReported) "已记录缺失词「$qClean」，会在后续动作库更新中优先补充" else "搜不到想要的？点此反馈缺失动作「$qClean」",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (alreadyReported) palette.onSurfaceVariant else palette.accentSoftText,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = !alreadyReported) {
                                if (repo.reportMissingExerciseSearch(qClean)) toast("已记录缺失词「$qClean」，后续版本会优先补充")
                            }.padding(vertical = 4.dp)
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item(key = "empty_lib") {
                    SectionCard { EmptyBoxHint("没找到匹配动作，试试清空搜索或切换分类，也可以点上方「自建」添加") }
                }
            } else {
                items(filtered, key = { it.id }) { lib ->
                    val mInfo = com.personal.fitlog.core.muscle.MuscleCatalogRepo.catalog?.infoForExercise(lib)
                    val targetText = if (mInfo != null && mInfo.pText.isNotBlank()) "主练 ${mInfo.pText}" else lib.muscles.joinToString(" · ")
                    val addedN = addedCounts[lib.id] ?: addedCounts["NAME:${lib.name}"] ?: 0
                    SectionCard(contentPadding = PaddingValues(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            LibraryThumb(lib, modifier = Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)).clickable {
                                if (pickModeLabel != null && onPickDirect != null) onPickDirect(lib) else detailLib = lib
                            })
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f).clickable {
                                if (pickModeLabel != null && onPickDirect != null) onPickDirect(lib) else detailLib = lib
                            }) {
                                Text(lib.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = palette.onSurface)
                                Spacer(Modifier.height(2.dp))
                                Text(targetText + if (lib.equipment.isNotBlank()) " · " + lib.equipment else "", fontSize = 11.sp, color = palette.accentSoftText, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.height(3.dp))
                                val typeLabel = when (lib.trainingType) {
                                   "stretch" -> lib.category; "cardio" -> "有氧"; "hiit" -> "HIIT/间歇"; else -> "力量"
                                }
                                val weightHint = when {
                                    lib.isDuration -> "按秒计时"
                                    lib.equipment.contains("弹力带") -> "弹力带抗阻"
                                    lib.defaultWeightKg <= 0.0 -> "徒手/自重"
                                    else -> "起步参考 ${if (lib.defaultWeightKg % 1.0 == 0.0) lib.defaultWeightKg.toInt().toString() else lib.defaultWeightKg.toString()}kg"
                                }
                                Text("$typeLabel · $weightHint · 休 ${lib.restSec}s" + if (addedN > 0) " · 本次已有 $addedN" else "", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(8.dp))
                            TonalButton(
                                onClick = {
                                    if (pickModeLabel != null && onPickDirect != null) {
                                        onPickDirect(lib)
                                    } else {
                                        onAddExercise(planExerciseFromLibrary(lib))
                                        hapticFb.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    }
                                },
                                containerColor = palette.accentSoft,
                                contentColor = palette.accentSoftText,
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)
                            ) {
                                Text(if (pickModeLabel != null && onPickDirect != null) "选用" else addButtonLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    detailLib?.let { lib ->
        ExerciseDetailDialog(
            lib = lib,
            customMediaUri = state.customMedia[lib.id],
            onSetCustomMedia = { uri -> repo.setCustomMedia(lib.id, uri) },
            onDismiss = { detailLib = null },
            onAddToPlan = if (pickModeLabel != null && onPickDirect != null) null else { pe -> onAddExercise(pe) },
            addButtonLabel = detailAddLabel,
            savedLinks = state.customTutorials[lib.id] ?: emptyList(),
            onAddLink = { title, url -> repo.addTutorialLink(lib.id, title, url); toast("已收藏到「${lib.name}」的教学链接") },
            onRemoveLink = { idx -> repo.removeTutorialLink(lib.id, idx) },
            onExploreMuscle = onExploreMuscle,
            history = state.history
        )
    }

    if (showCreateCustom) {
        CreateCustomLibraryExerciseDialog(
            onDismiss = { showCreateCustom = false },
            onSave = { lib ->
                repo.addCustomLibraryExercise(lib)
                if (!(pickModeLabel != null && onPickDirect != null)) {
                    onAddExercise(planExerciseFromLibrary(lib))
                    addedCounts[lib.id] = (addedCounts[lib.id] ?: 0) + 1
                    val dest = when {
                        addButtonLabel.contains("同步") -> "本次训练并同步到模板"
                        pickModeLabel != null -> "当前训练日"
                        else -> "本次训练"
                    }
                    toast("已自建并把「${lib.name}」加入$dest")
                } else {
                    toast("已保存自定义动作「${lib.name}」")
                }
                showCreateCustom = false
            }
        )
    }
}

@Composable
fun CreateCustomLibraryExerciseDialog(onDismiss: () -> Unit, onSave: (LibraryExercise) -> Unit) {
    var name by remember { mutableStateOf("") }
    var equip by remember { mutableStateOf("固定器械") }
    var tip by remember { mutableStateOf("") }
    var typeChoice by remember { mutableStateOf("strength") }
    var cat by remember { mutableStateOf("胸部") }

    SafeFormDialog(
        title = "新建自定义动作",
        onDismiss = onDismiss,
        confirmText = "保存并添加",
        dismissText = "取消",
        confirmEnabled = name.isNotBlank(),
        onConfirm = csSave@{
                if (name.isBlank()) return@csSave
                val isStretch = typeChoice == "stretch"
                val pattern = when {
                    isStretch -> "mobility"
                    typeChoice == "cardio" || typeChoice == "hiit" -> "cardio"
                    cat == "胸部" || cat == "肩部" -> if (name.contains("后束") || name.contains("面拉")) "pull" else "push"
                    cat == "背部" || cat == "手臂" -> if (cat == "手臂" && name.contains("三头")) "push" else "pull"
                    cat == "腿部" -> "legs"
                    else -> "core"
                }
                val finalCat = when (typeChoice) {
                   "stretch" -> "练后静态拉伸"
                   "cardio", "hiit" -> "有氧燃脂"
                    else -> cat
                }
                val m = when (cat) {
                   "胸部" -> listOf("胸大肌"); "背部" -> listOf("背部肌群"); "肩部" -> listOf("三角肌")
                   "手臂" -> listOf("手臂肌群"); "腿部" -> listOf("臀腿"); else -> listOf("核心")
                }
                onSave(
                    LibraryExercise(
                        id = "custom_lib_" + System.currentTimeMillis(),
                        name = name.trim(), ogName = name.trim(), enName = name.trim(),
                        equipment = equip, category = finalCat, pattern = pattern,
                        muscles = if (isStretch) listOf("拉伸放松") else (if (typeChoice == "cardio" || typeChoice == "hiit") listOf("心肺") else m),
                        restSec = if (pattern in listOf("core", "cardio", "mobility")) 60 else 90,
                        isDuration = isStretch || typeChoice == "cardio" || typeChoice == "hiit",
                        description = tip, steps = listOf(tip.ifBlank { "保持呼吸平稳，动作可控，不勉强硬拉硬顶。" }),
                        tip = tip, aliases = listOf(name, "自定义动作"), trainingType = typeChoice, defaultWeightKg = if (equip.contains("徒手") || typeChoice != "strength") 0.0 else 5.0
                    )
                )
        },
        fillFraction = 0.85f
    ) {
                SoftTextField(value = name, onValueChange = { name = it }, label = { Text("动作名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text("大类", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf("strength" to "力量", "cardio" to "有氧", "hiit" to "HIIT", "stretch" to "拉伸放松").forEach { (k, lbl) ->
                        ChoiceChipSimple(lbl, typeChoice == k, { typeChoice = k })
                    }
                }
                if (typeChoice == "strength") {
                    HorizontalChipRow {
                        listOf("胸部", "背部", "肩部", "手臂", "腿部", "核心").forEach {
                            ChoiceChipSimple(it, cat == it, { cat = it })
                        }
                    }
                }
                SoftTextField(value = equip, onValueChange = { equip = it }, label = { Text("器械（如 固定器械 / 哑铃 / 徒手）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                SoftTextField(value = tip, onValueChange = { tip = it }, label = { Text("动作要领/私教提示（选填）") }, maxLines = 4, modifier = Modifier.fillMaxWidth())
    }
}
