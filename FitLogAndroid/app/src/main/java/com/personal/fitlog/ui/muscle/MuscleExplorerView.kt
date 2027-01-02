package com.personal.fitlog.ui.muscle

import kotlinx.coroutines.launch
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
import com.personal.fitlog.core.muscle.MuscleTaxonomyData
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
    val taxonomy = if (ver >= 0) MuscleCatalogRepo.taxonomy else null
    val all = remember(state.customExercises) { repo.allLibrary() }

    var selectedTerm by remember { mutableStateOf<String?>(null) } // legacy slug, "group:xxx" or "tax:<nodeId>"
    var openGroupId by remember { mutableStateOf<String?>(null) }
    var openRegionId by remember { mutableStateOf<String?>(null) }
    var openTaxGroupId by remember { mutableStateOf<String?>(null) }
    var fineMode by rememberSaveable { mutableStateOf(true) }
    var taxQuery by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var bodyGender by rememberSaveable { mutableStateOf(if (state.userProfile.gender == "female") "female" else "male") }
    var detailLib by remember { mutableStateOf<LibraryExercise?>(null) }
    var showBuilder by remember { mutableStateOf(false) }

    fun openTaxonomyNode(nodeId: String?, legacySlug: String? = null) {
        if (nodeId == null || taxonomy == null) return
        val path = taxonomy.pathOf(nodeId)
        openRegionId = path.firstOrNull { it.level == MuscleTaxonomyData.LEVEL_REGION }?.id
        openTaxGroupId = path.firstOrNull { it.level == MuscleTaxonomyData.LEVEL_GROUP }?.id
        val slug = legacySlug ?: taxonomy.byId[nodeId]?.legacySlugs?.firstOrNull()
        if (slug != null) openGroupId = catalog?.muscleBySlug?.get(slug)?.group
    }

    LaunchedEffect(initialMuscleSlug, catalog, taxonomy) {
        if (initialMuscleSlug != null && catalog != null) {
            query = ""
            selectedTerm = initialMuscleSlug
            openGroupId = catalog.muscleBySlug[initialMuscleSlug]?.group
            taxonomy?.finestNodeForLegacySlug(initialMuscleSlug)?.let { openTaxonomyNode(it.id, initialMuscleSlug) }
            onConsumeInitialMuscle()
        }
    }

    // Per-node action counts using G3 matchScore (direct fine tags first, legacy-slot fallback), coarse group/region = union.
    // V2.19.0: computed off the main thread (produceState + Dispatchers.Default) so opening the muscle map never
    // blocks the first frame; cached taxonomy indexes make the full 86-node pass fast.
    val taxCounts by produceState<Map<String, Int>>(emptyMap(), all, catalog, taxonomy) {
        val c = catalog
        val tx = taxonomy
        value = if (c != null && tx != null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val counts = HashMap<String, Int>(tx.nodes.size)
            for (n in tx.nodes) counts[n.id] = all.count { ex -> tx.matchScore(ex, c, n.id, all) > 0 }
            counts
        } else emptyMap()
    }

    val targetedEx: List<Pair<LibraryExercise, Boolean>> = remember(all, selectedTerm, catalog, taxonomy) {
        val term = selectedTerm
        if (term == null || catalog == null) emptyList()
        else if (term.startsWith(MuscleTaxonomyData.TAX_PREFIX)) {
            val nodeId = term.removePrefix(MuscleTaxonomyData.TAX_PREFIX)
            val node = taxonomy?.byId?.get(nodeId)
            if (node == null) emptyList() else {
                val slugs = catalog.shownMuscles(listOf(term), taxonomy).toSet()
                all.mapNotNull { ex ->
                    val score = taxonomy.matchScore(ex, catalog, node.id, all)
                    if (score <= 0) null else {
                        val info = catalog.infoForExercise(ex)
                        val isPrimary = score >= 2 || info.prim.any { it in slugs }
                        Triple(ex, isPrimary, score.toFloat())
                    }
                }.sortedWith(compareByDescending<Triple<LibraryExercise, Boolean, Float>> { it.second }.thenByDescending { it.third }.thenBy { it.first.name })
                    .map { Pair(it.first, it.second) }
            }
        } else {
            val terms = listOf(term)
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

    val selectedLabel = selectedTerm?.let { catalog?.termLabel(it, taxonomy) } ?: ""
    val selectedTaxNode = selectedTerm?.takeIf { it.startsWith(MuscleTaxonomyData.TAX_PREFIX) }
        ?.let { taxonomy?.byId?.get(it.removePrefix(MuscleTaxonomyData.TAX_PREFIX)) }
    val selectedDesc: String? = when {
        selectedTaxNode != null -> {
            val path = taxonomy?.pathOf(selectedTaxNode.id).orEmpty().joinToString(" → ") { it.name }
            val levelLabel = when (selectedTaxNode.level) {
                MuscleTaxonomyData.LEVEL_REGION -> "部位"
                MuscleTaxonomyData.LEVEL_GROUP -> "肌群"
                else -> "细分束"
            }
            val slots = if (selectedTaxNode.level == MuscleTaxonomyData.LEVEL_MUSCLE) {
                if (selectedTaxNode.legacySlugs.isEmpty()) "对应身体地图：深层结构（不显示在体表地图）"
                else "对应身体地图：${selectedTaxNode.legacySlugs.joinToString("、")}"
            } else ""
            listOf(
                "层级：$levelLabel · $path",
                if (selectedTaxNode.latin.isNotBlank()) "拉丁名：${selectedTaxNode.latin}" else "",
                if (selectedTaxNode.english.isNotBlank()) "英文名：${selectedTaxNode.english}" else "",
                slots
            ).filter { it.isNotBlank() }.joinToString("\n")
        }
        selectedTerm != null && !selectedTerm!!.startsWith("group:") -> catalog?.muscleBySlug?.get(selectedTerm)?.desc
        else -> null
    }
    val selectedMapSlugs = remember(selectedTerm, catalog, taxonomy) {
        if (selectedTerm == null || catalog == null) emptySet()
        else if (selectedTerm!!.startsWith(MuscleTaxonomyData.TAX_PREFIX)) catalog.shownMuscles(listOf(selectedTerm!!), taxonomy).toSet()
        else catalog.shownMuscles(listOf(selectedTerm!!)).toSet()
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = rememberCoroutineScope()
    // 0-based index of the "selected CTA" card: optional header + intro + map + selector
    val resultsIndex = (if (headerContent != null) 1 else 0) + 4
    LazyColumn(
        state = listState,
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
                ) { Text(if (bodyGender == "male") "切换为女性轮廓" else "切换为男性轮廓", fontSize = 11.sp) }
            }
        }

        item(key = "interactive_body_map_card") {
            SectionCard(contentPadding = PaddingValues(14.dp)) {
                InteractiveBodyMap(
                    weights = emptyMap(),
                    selectedSlugs = selectedMapSlugs,
                    onMuscleClick = { slug ->
                        if (selectedTerm == slug) {
                            selectedTerm = null
                        } else {
                            selectedTerm = slug // legacy 21-slot coarse selection from the body map
                            openGroupId = catalog?.muscleBySlug?.get(slug)?.group
                            taxonomy?.finestNodeForLegacySlug(slug)?.let { openTaxonomyNode(it.id, slug) }
                            // Auto-scroll so the selected muscle + action count + results are immediately visible.
                            scope.launch { kotlinx.coroutines.delay(180); runCatching { listState.animateScrollToItem(resultsIndex) } }
                        }
                    },
                    body = bodyGender
                )
                if (selectedTerm != null) {
                    Spacer(Modifier.height(6.dp))
                    Surface(color = palette.accentSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("已选：$selectedLabel", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText, modifier = Modifier.weight(1f))
                            Text("${targetedEx.size} 个动作 · 下滑查看结果", fontSize = 11.sp, color = palette.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text("点按人体上的肌肉部位（正面/背面均可点）", fontSize = 11.sp, color = palette.onSurfaceVariant)
                }
            }
        }

        item(key = "muscle_taxonomy_selector") {
            SectionCard(contentPadding = PaddingValues(13.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("按肌群层级选择", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                            Text("部位 → 肌群 → 细分束：可只选粗粒度，也可下钻到细分束", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                        }
                        if (selectedTerm != null) {
                            TextButton(
                                onClick = { selectedTerm = null; openGroupId = null; openRegionId = null; openTaxGroupId = null; taxQuery = "" },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) { Text("清除选择", fontSize = 11.5.sp) }
                        }
                    }
                    SegmentedControl(
                        options = listOf("coarse" to "粗粒度（部位/肌群）", "fine" to "细粒度（细分束）"),
                        selectedKey = if (fineMode) "fine" else "coarse",
                        onSelect = { key ->
                            fineMode = key == "fine"
                            if (!fineMode) {
                                // Switching to coarse: a selected fine leaf collapses to its parent muscle group.
                                val cur = selectedTerm
                                if (cur != null && cur.startsWith(MuscleTaxonomyData.TAX_PREFIX)) {
                                    val n = taxonomy?.byId?.get(cur.removePrefix(MuscleTaxonomyData.TAX_PREFIX))
                                    if (n != null && n.level == MuscleTaxonomyData.LEVEL_MUSCLE) {
                                        selectedTerm = if (n.parentId.isNotBlank()) MuscleTaxonomyData.TAX_PREFIX + n.parentId else cur
                                        openTaxGroupId = n.parentId.ifBlank { openTaxGroupId }
                                    }
                                }
                            }
                        }
                    )
                    SoftTextField(
                        value = taxQuery, onValueChange = { taxQuery = it.take(30) },
                        placeholder = { Text("搜索肌群或细分束（如：上胸、臀中肌、gluteus）", fontSize = 12.sp) },
                        singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()
                    )
                    if (catalog == null || taxonomy == null) {
                        Text("肌群层级数据加载中…", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                    } else if (taxQuery.isNotBlank()) {
                        val hits = taxonomy.search(taxQuery).take(12)
                        if (hits.isEmpty()) {
                            Text("没有找到匹配的肌群或细分束，试试「胸」「上胸」「臀中肌」「gluteus」或英文名。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                        } else {
                            hits.forEach { n ->
                                val term = MuscleTaxonomyData.TAX_PREFIX + n.id
                                val on = selectedTerm == term
                                val path = taxonomy.pathOf(n.id).joinToString(" → ") { it.name }
                                val cnt = taxCounts[n.id] ?: 0
                                val levelLabel = when (n.level) {
                                    MuscleTaxonomyData.LEVEL_REGION -> "部位"
                                    MuscleTaxonomyData.LEVEL_GROUP -> "肌群"
                                    else -> "细分束"
                                }
                                Surface(
                                    color = if (on) palette.accentSoft else palette.surfaceAlt,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        if (on) selectedTerm = null else {
                                            selectedTerm = term
                                            openTaxonomyNode(n.id)
                                        }
                                    }
                                ) {
                                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${n.name} · $levelLabel", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = if (on) palette.accentSoftText else palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("$path · $cnt 个动作", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text(if (on) "已选" else "选择", fontSize = 11.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = palette.accentSoftText)
                                    }
                                }
                            }
                        }
                    } else {
                        HorizontalChipRow {
                            taxonomy.regions.forEach { r ->
                                val term = MuscleTaxonomyData.TAX_PREFIX + r.id
                                val on = selectedTerm == term
                                val isOpen = openRegionId == r.id
                                val cnt = taxCounts[r.id] ?: 0
                                ChoiceChipSimple(
                                    text = "${r.name} $cnt" + (if (isOpen) " ▴" else " ▾"),
                                    selected = on || isOpen,
                                    onClick = {
                                        if (isOpen && on) { openRegionId = null; openTaxGroupId = null; selectedTerm = null }
                                        else { openRegionId = r.id; openTaxGroupId = null; selectedTerm = term; taxQuery = "" }
                                    }
                                )
                            }
                        }
                        val openRegion = openRegionId?.let { taxonomy.byId[it] }
                        if (openRegion != null) {
                            val groups = taxonomy.childrenOf(openRegion.id)
                            Text("肌群（${openRegion.name}）", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                            HorizontalChipRow {
                                groups.forEach { g ->
                                    val term = MuscleTaxonomyData.TAX_PREFIX + g.id
                                    val on = selectedTerm == term
                                    val isOpen = openTaxGroupId == g.id
                                    val cnt = taxCounts[g.id] ?: 0
                                    ChoiceChipSimple(
                                        text = "${g.name} $cnt" + (if (isOpen) " ▴" else " ▾"),
                                        selected = on || isOpen,
                                        onClick = {
                                            if (isOpen && on) { openTaxGroupId = null }
                                            else { openTaxGroupId = g.id; selectedTerm = term }
                                        }
                                    )
                                }
                            }
                            val openGroup = openTaxGroupId?.let { taxonomy.byId[it] }
                            if (openGroup != null && openGroup.parentId == openRegion.id) {
                                val leaves = taxonomy.childrenOf(openGroup.id)
                                if (fineMode) {
                                    Text("细分束（点选精准筛选；动作库无细分标签时回退到所属肌群）", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                                    HorizontalChipRow {
                                        leaves.forEach { m ->
                                            val term = MuscleTaxonomyData.TAX_PREFIX + m.id
                                            val on = selectedTerm == term
                                            val cnt = taxCounts[m.id] ?: 0
                                            val deep = m.legacySlugs.isEmpty()
                                            // V2.22: leaves without direct tags fall back to the parent muscle for matching, so showing the
                                            // parent's count here looked like every subhead had 33 exercises. Label them "未细分" instead.
                                            val directlyTagged = taxonomy.hasDirectCoverage(m.id, all)
                                            val cntLabel = when {
                                                !directlyTagged && cnt > 0 -> "未细分"
                                                cnt > 0 -> "$cnt"
                                                else -> "—"
                                            }
                                            ChoiceChipSimple(
                                                text = "${m.name} $cntLabel" + (if (deep) " ·深层" else ""),
                                                selected = on,
                                                onClick = {
                                                    if (on) selectedTerm = MuscleTaxonomyData.TAX_PREFIX + openGroup.id
                                                    else {
                                                        selectedTerm = term
                                                        openGroupId = m.legacySlugs.firstOrNull()?.let { catalog.muscleBySlug[it]?.group } ?: openGroupId
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    if (leaves.any { it.legacySlugs.isEmpty() }) {
                                        Text("标「深层」的肌群（肩袖、盆底肌）没有体表地图槽位，动作库可能暂无对应动作，仅作学习索引。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp)
                                    }
                                } else {
                                    Text("粗粒度模式：已选肌群「${openGroup.name}」。切换到「细粒度（细分束）」可继续下钻到 ${leaves.size} 个细分束。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                                }
                            }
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
                            TextButton(onClick = { selectedTerm = null; openGroupId = null; openRegionId = null; openTaxGroupId = null }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) { Text("清除选择", fontSize = 12.sp) }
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
                    val fallbackLeaf = selectedTaxNode?.takeIf { it.level == MuscleTaxonomyData.LEVEL_MUSCLE && catalog != null && taxonomy != null && !taxonomy.hasDirectCoverage(it.id, all) }
                    if (fallbackLeaf != null) {
                        Text("该细分束在动作库中暂无独立标签，以下按所属肌群回退显示（结果会包含整个肌群的动作）。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    }
                    if (targetedEx.isEmpty() && selectedTaxNode?.legacySlugs.isNullOrEmpty() && selectedTerm?.startsWith(MuscleTaxonomyData.TAX_PREFIX) == true) {
                        Text("该深层肌群当前没有对应动作，仅作学习索引。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    }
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
                            Text(eqInfo?.name ?: lib.equipment, fontSize = 11.5.sp, color = palette.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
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
                taxonomy?.finestNodeForLegacySlug(slug)?.let { openTaxonomyNode(it.id, slug) }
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
