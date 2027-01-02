package com.personal.fitlog.ui.muscle

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.muscle.MuscleCatalogRepo
import com.personal.fitlog.core.muscle.MuscleJsonParser
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import com.personal.fitlog.ui.train.ExerciseDetailDialog
import com.personal.fitlog.ui.train.LibraryThumb
import com.personal.fitlog.ui.train.planExerciseFromLibrary

@Composable
fun MuscleExplorerView(
    state: AppState,
    app: FitApplication,
    toast: (String) -> Unit,
    initialMuscleSlug: String? = null,
    onConsumeInitialMuscle: () -> Unit = {},
    onStartBuiltPlan: (String) -> Unit = {},
    onOpenAcademy: () -> Unit = {},
    headerContent: (@Composable () -> Unit)? = null
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    val context = androidx.compose.ui.platform.LocalContext.current
    val ver by MuscleCatalogRepo.readyVersion.collectAsState()
    LaunchedEffect(Unit) { runCatching { MuscleCatalogRepo.ensureLoaded(context) } }

    val catalog = if (ver >= 0) MuscleCatalogRepo.catalog else null
    val all = remember(state.customExercises) { repo.allLibrary() }

    var selectedTerm by remember { mutableStateOf<String?>(null) } // slug or "group:xxx"
    var openGroupId by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var bodyGender by rememberSaveable { mutableStateOf(if (state.userProfile.gender == "female") "female" else "male") }
    var detailLib by remember { mutableStateOf<LibraryExercise?>(null) }
    var showBuilder by remember { mutableStateOf(false) }

    LaunchedEffect(initialMuscleSlug, catalog) {
        if (initialMuscleSlug != null && catalog != null) {
            query = ""
            selectedTerm = initialMuscleSlug
            openGroupId = catalog.muscleBySlug[initialMuscleSlug]?.group
            onConsumeInitialMuscle()
        }
    }

    // One-pass counts per muscle across library
    val muscleCounts = remember(all, catalog) {
        val counts = HashMap<String, Int>()
        if (catalog != null) {
            catalog.muscles.forEach { counts[it.slug] = 0 }
            for (ex in all) {
                val w = catalog.infoForExercise(ex).weights
                for ((k, v) in w) if (v > 0f && counts.containsKey(k)) counts[k] = (counts[k] ?: 0) + 1
            }
        }
        counts
    }

    val targetedEx: List<Pair<LibraryExercise, Boolean>> = remember(all, selectedTerm, catalog) {
        if (selectedTerm == null || catalog == null) emptyList()
        else {
            val terms = listOf(selectedTerm!!)
            val shownSlugs = catalog.shownMuscles(terms)
            all.mapNotNull { ex ->
                val info = catalog.infoForExercise(ex)
                if (MuscleJsonParser.matchesTerms(info.weights, terms, catalog)) {
                    val isPrimary = info.prim.any { it in shownSlugs }
                    Triple(ex, isPrimary, info.weights.filterKeys { it in shownSlugs }.values.maxOrNull() ?: 0f)
                } else null
            }.sortedWith(compareByDescending<Triple<LibraryExercise, Boolean, Float>> { it.second }.thenByDescending { it.third })
                .map { Pair(it.first, it.second) }
        }
    }

    val visibleEx = remember(targetedEx, query) {
        if (query.isBlank()) targetedEx
        else targetedEx.filter { it.first.name.contains(query, ignoreCase = true) || it.first.equipment.contains(query, ignoreCase = true) || (it.second && query.contains("主练")) }
    }

    val selectedLabel = selectedTerm?.let { catalog?.termLabel(it) } ?: ""
    val selectedDesc = selectedTerm?.let { t -> if (!t.startsWith("group:")) catalog?.muscleBySlug?.get(t)?.desc else null }
    val selectedMapSlugs = remember(selectedTerm, catalog) {
        if (selectedTerm == null || catalog == null) emptySet() else catalog.shownMuscles(listOf(selectedTerm!!)).toSet()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (headerContent != null) {
            item(key = "explorer_external_header") { headerContent() }
        }
        item(key = "explorer_intro") {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("选一块肌肉看动作，或直接用它组一节训练", fontSize = 11.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.weight(1f))
                TonalButton(
                    onClick = { bodyGender = if (bodyGender == "male") "female" else "male" },
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)
                ) { Text(if (bodyGender == "male") "男性轮廓" else "女性轮廓", fontSize = 11.sp) }
            }
        }

        item(key = "interactive_body_map_card") {
            SectionCard(contentPadding = PaddingValues(14.dp)) {
                InteractiveBodyMap(
                    weights = emptyMap(),
                    selectedSlugs = selectedMapSlugs,
                    onMuscleClick = { slug ->
                        if (selectedTerm == slug) selectedTerm = null else {
                            selectedTerm = slug
                            openGroupId = catalog?.muscleBySlug?.get(slug)?.group
                        }
                    },
                    body = bodyGender
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text("点按人体上的肌肉部位（正面/背面均可点）", fontSize = 11.sp, color = palette.onSurfaceVariant)
                }
            }
        }

        item(key = "muscle_group_chips") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalChipRow {
                    if (catalog != null) {
                        catalog.groups.forEach { g ->
                            val isOpen = openGroupId == g.id
                            val groupSelected = selectedTerm == "group:${g.id}"
                            TonalButton(
                                onClick = {
                                    openGroupId = if (isOpen && groupSelected) null else g.id
                                    selectedTerm = if (groupSelected) null else "group:${g.id}"
                                },
                                containerColor = if (groupSelected) palette.buttonBg else if (isOpen) palette.accentSoft else palette.surfaceAlt,
                                contentColor = if (groupSelected) palette.buttonText else palette.onSurface,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)
                            ) { Text(g.name + (if (isOpen) " ▴" else " ▾"), fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                        }
                    }
                }
                HorizontalChipRow {
                    if (catalog != null) {
                        val shownMuscles = openGroupId?.let { gid -> catalog.groupById[gid]?.slugs }
                            ?: listOf("chest", "front-delts", "side-delts", "rear-delts", "biceps", "triceps", "lats", "upper-back", "quadriceps", "gluteal", "abs")
                        shownMuscles.forEach { slug ->
                            val md = catalog.muscleBySlug[slug] ?: return@forEach
                            val on = selectedTerm == slug
                            val cnt = muscleCounts[slug] ?: 0
                            ChoiceChipSimple(
                                text = "${md.name} $cnt",
                                selected = on,
                                onClick = {
                                    if (selectedTerm == slug) selectedTerm = null else {
                                        selectedTerm = slug
                                        openGroupId = md.group
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        if (selectedTerm != null) {
            item(key = "selected_cta_card") {
                SectionCard(contentPadding = PaddingValues(15.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(selectedLabel, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                            TextButton(onClick = { selectedTerm = null; openGroupId = null }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) { Text("清除选择", fontSize = 12.sp) }
                        }
                        if (selectedDesc != null) {
                            Spacer(Modifier.height(5.dp))
                            Text(selectedDesc, fontSize = 12.sp, color = palette.onSurface, lineHeight = 18.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        val primCount = targetedEx.count { it.second }
                        Text("共 ${targetedEx.size} 个相关动作（主练 $primCount 个 · 协同参与 ${targetedEx.size - primCount} 个）", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(
                            onClick = { showBuilder = true },
                            enabled = selectedTerm != null,
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) { Text("✨ 用它组一节训练", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }

            item(key = "filtered_header") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("$selectedLabel · 训练动作", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    SoftTextField(
                        value = query, onValueChange = { query = it },
                        placeholder = { Text("在结果内按名称或器械筛选...", fontSize = 12.sp) },
                        singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            items(visibleEx, key = { it.first.id }) { (lib, isPrimary) ->
                val info = catalog?.infoForExercise(lib)
                val eqInfo = catalog?.equipmentFor(lib)
                SectionCard(contentPadding = PaddingValues(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LibraryThumb(lib, modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).clickable { detailLib = lib })
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f).clickable { detailLib = lib }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(lib.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                Spacer(Modifier.width(5.dp))
                                TagPill(if (isPrimary) "主练" else "协同", bg = if (isPrimary) palette.accentSoft else palette.surfaceAlt, fg = if (isPrimary) palette.accentSoftText else palette.onSurfaceVariant)
                            }
                            if (info != null && info.pText.isNotBlank()) {
                                Text("主练：${info.pText}", fontSize = 11.sp, color = palette.accentSoftText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                            }
                            Text(eqInfo?.name ?: lib.equipment, fontSize = 10.5.sp, color = palette.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        TonalButton(
                            onClick = {
                                repo.addToDraftOnly(planExerciseFromLibrary(lib))
                                toast("已把「${lib.name}」加入本次训练")
                            },
                            containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp)
                        ) { Text("+ 本次", fontSize = 12.sp, maxLines = 1) }
                    }
                }
            }
            if (visibleEx.isEmpty()) {
                item(key = "no_ex_in_muscle") { SectionCard { EmptyBoxHint("这个筛选条件下没有匹配的动作，试试清空筛选词或换个部位") } }
            }
        } else {
            item(key = "muscle_guide_hint") {
                SectionCard {
                    Text("探索全身肌肉怎么练", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text("例如：点「肩部」再点「三角肌中束」能找到所有侧平举动作；点「胸部」能区分主练胸上束/中束的动作。选好后点「用它组一节训练」，自动帮你配一套复合优先、避开疲劳部位的训练计划。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 19.sp)
                    Spacer(Modifier.height(8.dp))
                    TonalButton(onClick = onOpenAcademy, modifier = Modifier.fillMaxWidth()) {
                        Text("先去「健身知识中心 → 系统课程」看发力与动作基础课 ›", fontSize = 12.sp, color = palette.accentSoftText)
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
            onAddToPlan = { pe -> repo.addToDraftOnly(pe); toast("已把「${lib.name}」加入本次训练") },
            addButtonLabel = "加入本次训练",
            savedLinks = state.customTutorials[lib.id] ?: emptyList(),
            onAddLink = { t, u -> repo.addTutorialLink(lib.id, t, u); toast("已收藏链接") },
            onRemoveLink = { idx -> repo.removeTutorialLink(lib.id, idx) },
            onExploreMuscle = { slug ->
                detailLib = null
                selectedTerm = slug
                openGroupId = catalog?.muscleBySlug?.get(slug)?.group
            },
            history = state.history
        )
    }

    if (showBuilder && selectedTerm != null) {
        SessionBuilderDialog(
            state = state, app = app, term = selectedTerm!!,
            onDismiss = { showBuilder = false },
            onStartPlan = { pid ->
                showBuilder = false
                onStartBuiltPlan(pid)
            },
            toast = toast
        )
    }
}
