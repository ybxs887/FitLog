package com.personal.fitlog.ui.train

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.PlanStandards
import com.personal.fitlog.core.muscle.MuscleCatalogRepo
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.WorkoutPlan
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.muscle.MiniBodyMapThumb
import com.personal.fitlog.ui.theme.*

@Composable
fun PlansLibraryView(
    state: AppState,
    app: FitApplication,
    onStartPlan: (String) -> Unit,
    onEditPlan: (String?) -> Unit, // null = new plan
    toast: (String) -> Unit,
    onOpenTemplateLibrary: () -> Unit = {},
    onOpenMarket: () -> Unit = {}
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    var filterPhase by remember { mutableStateOf("ALL") }
    var deleteTarget by remember { mutableStateOf<WorkoutPlan?>(null) }
    var renameTarget by remember { mutableStateOf<WorkoutPlan?>(null) }
    var noteDialogPlan by remember { mutableStateOf<WorkoutPlan?>(null) }
    var showImport by remember { mutableStateOf(false) }

    val hasP2 = remember(state.plans) { state.plans.any { it.phase == "P2" } }
    val visiblePlans = remember(state.plans, filterPhase) {
        state.plans.filter { p ->
            when (filterPhase) {
                "ALL" -> true
                "CUSTOM" -> p.phase == "CUSTOM" || p.isCustom
                else -> p.phase == filterPhase
            }
        }
    }
    val exById = remember { app.repo.allLibrary().associateBy { it.id } }
    val ctxMuscle = androidx.compose.ui.platform.LocalContext.current
    val mVer by MuscleCatalogRepo.readyVersion.collectAsState()
    LaunchedEffect(Unit) { runCatching { MuscleCatalogRepo.ensureLoaded(ctxMuscle) } }
    val catalog = if (mVer >= 0) MuscleCatalogRepo.catalog else null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "plan_actions_top") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    PrimaryButton(
                        onClick = { onEditPlan(null) },
                        modifier = Modifier.weight(1.05f).height(44.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) { Text("+ 新建训练日", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                    TonalButton(
                        onClick = onOpenTemplateLibrary,
                        modifier = Modifier.weight(1f).height(44.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) { Text("示例模板库", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                    TonalButton(
                        onClick = { showImport = true },
                        modifier = Modifier.weight(0.95f).height(44.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) { Text("导入/导出", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                }

                HorizontalChipRow {
                    val chips = mutableListOf("ALL" to "全部 (${state.plans.size})", "P1" to "阶段一")
                    if (hasP2) chips.add("P2" to "阶段二")
                    chips.add("CUSTOM" to "自定义/插件包")
                    chips.forEach { (k, lbl) ->
                        ChoiceChipSimple(lbl, filterPhase == k, { filterPhase = k })
                    }
                }
            }
        }

        if (visiblePlans.isEmpty()) {
            item(key = "plans_empty_templates") {
                SectionCard(contentPadding = PaddingValues(18.dp)) {
                    Column {
                        Text(
                            if (state.plans.isEmpty()) "当前没有任何训练日模板" else "「${when (filterPhase) { "P1" -> "阶段一"; "P2" -> "阶段二"; "CUSTOM" -> "自定义/插件包"; else -> "当前" }}」分组下暂无训练日",
                            fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("可以随时套用新手示例模板开练，或在示例模板库里替换/追加整套模板；模板可随时继续修改，不影响历史记录。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                        Spacer(Modifier.height(12.dp))
                        PrimaryButton(
                            onClick = {
                                val msg = repo.applyStarterTemplatePack(com.personal.fitlog.core.SeedData.starterTemplateOptions().first(), replaceExisting = false)
                                filterPhase = "ALL"
                                toast(msg)
                            },
                            modifier = Modifier.fillMaxWidth().height(44.dp)
                        ) { Text("一键使用「新手推拉腿 A/B/C」", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                        Spacer(Modifier.height(8.dp))
                        TonalButton(onClick = onOpenTemplateLibrary, modifier = Modifier.fillMaxWidth()) {
                            Text("查看其他示例模板 ›", fontSize = 12.5.sp)
                        }
                        if (state.plans.isNotEmpty() && filterPhase != "ALL") {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "切回查看全部已有训练日（${state.plans.size} 个）›",
                                fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { filterPhase = "ALL" }.padding(vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        items(visiblePlans, key = { it.id }) { p ->
            val isCurrent = state.draft?.planId == p.id
            val draftDone = if (isCurrent) state.draft?.exercises?.sumOf { e -> e.sets.count { it.done && !it.warmup } } ?: 0 else 0
            var expandEx by remember(p.id) { mutableStateOf(false) }
            val weights = remember(p.id, catalog) {
                if (catalog != null) catalog.weightsForPlanExercises(p.exercises) { pe -> pe.libId.takeIf { id -> id.isNotBlank() }?.let { exById[it] } } else emptyMap()
            }
            SectionCard(contentPadding = PaddingValues(16.dp)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                TagPill(
                                    when (p.phase) { "P1" -> "阶段一"; "P2" -> "阶段二"; else -> "自定义" },
                                    bg = palette.surfaceAlt, fg = palette.onSurfaceVariant
                                )
                                // V2.3.3 source attribution tag (AI / 插件包 / 示例模板 / 肌肉地图 / 自由训练 / 自建)
                                val srcLabel = PlanStandards.sourceLabel(p)
                                if (srcLabel.isNotBlank()) {
                                    val src = PlanStandards.inferSource(p)
                                    val srcBg = when (src) {
                                        PlanStandards.SRC_AI, PlanStandards.SRC_AI_OFFLINE -> palette.accentSoft
                                        PlanStandards.SRC_PLUGIN -> palette.accent
                                        else -> palette.surfaceAlt
                                    }
                                    val srcFg = when (src) {
                                        PlanStandards.SRC_AI, PlanStandards.SRC_AI_OFFLINE -> palette.accentSoftText
                                        PlanStandards.SRC_PLUGIN -> palette.accentText
                                        else -> palette.onSurfaceVariant
                                    }
                                    TagPill(srcLabel, bg = srcBg, fg = srcFg)
                                }
                                if (isCurrent) TagPill(if (draftDone > 0) "练中 $draftDone 组" else "当前训练日", bg = palette.accentSoft, fg = palette.accentSoftText)
                                if (p.note.isNotBlank()) {
                                    Text("说明 ⓘ", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { noteDialogPlan = p }.padding(horizontal = 4.dp, vertical = 3.dp))
                                }
                            }
                        }
                        if (weights.isNotEmpty()) {
                            MiniBodyMapThumb(weights = weights, modifier = Modifier.size(width = 54.dp, height = 56.dp))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val totalSets = p.exercises.sumOf { it.sets }
                    Text("${p.exercises.size} 个动作 · 共 $totalSets 组", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                    // V2.3.3 optional metadata line: batch/scheme title (when not already inside the name) + added date
                    val metaBatch = p.batchTitle.trim()
                    val metaDate = if (p.createdAtMs > 0L) java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(java.util.Date(p.createdAtMs)) else ""
                    val metaParts = mutableListOf<String>()
                    if (metaBatch.isNotBlank() && !p.name.contains(metaBatch)) metaParts.add("方案：$metaBatch")
                    if (metaDate.isNotBlank()) metaParts.add("$metaDate 加入")
                    if (metaParts.isNotEmpty()) {
                        Text(metaParts.joinToString(" · "), fontSize = 10.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                    }

                    if (p.exercises.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)) {
                                val shown = if (expandEx) p.exercises else p.exercises.take(3)
                                shown.forEach { ex ->
                                    val repTxt = if (ex.isDuration) "${ex.sets}×${ex.minReps}秒" else "${ex.sets}×${if (ex.minReps == ex.maxReps) "${ex.minReps}" else "${ex.minReps}~${ex.maxReps}"}次"
                                    val kgTxt = if (ex.weightKg > 0.0) " · ${Engine.formatNum(ex.weightKg, 1)}kg" else ""
                                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(ex.name, fontSize = 11.5.sp, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Text("$repTxt$kgTxt", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText, maxLines = 1)
                                    }
                                }
                                if (p.exercises.size > 3) {
                                    Text(
                                        if (expandEx) "收起动作摘要 ▴" else "展开其余 ${p.exercises.size - 3} 个动作 ▾",
                                        fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText,
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { expandEx = !expandEx }.padding(vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(
                            onClick = { onStartPlan(p.id) },
                            modifier = Modifier.weight(1.1f).height(42.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) { Text(if (isCurrent && draftDone > 0) "继续训练" else "开始训练", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                        TonalButton(
                            onClick = { onEditPlan(p.id) },
                            modifier = Modifier.weight(0.88f).height(42.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) { Text("编辑训练日", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                        TonalButton(
                            onClick = { renameTarget = p },
                            modifier = Modifier.weight(0.62f).height(42.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                        ) { Text("改名", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                        IconButton(onClick = { deleteTarget = p }, modifier = Modifier.size(42.dp)) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "删除训练日", tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        item(key = "plugin_pack_real_entry") {
            TonalButton(onClick = onOpenMarket, modifier = Modifier.fillMaxWidth()) {
                Text("去插件市场安装更多课表包 ›", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText)
            }
        }
    }

    if (showImport) {
        ImportExportDialog(state = state, repo = repo, onDismiss = { showImport = false }, toast = toast)
    }

    noteDialogPlan?.let { p ->
        AlertDialog(
            onDismissRequest = { noteDialogPlan = null },
            title = { Text(p.name, fontSize = 16.sp) },
            text = { Text(p.note.ifBlank { "这个训练日暂无额外热身/有氧说明。" }, fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TonalButton(onClick = { noteDialogPlan = null }) { Text("知道了") } }
        )
    }

    deleteTarget?.let { p ->
        val hasChecked = state.draft?.planId == p.id && (state.draft?.exercises?.any { ex -> ex.sets.any { it.done } } == true)
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除训练日「${p.name}」？") },
            text = {
                Text(
                    if (hasChecked) "当前这个训练日有尚未归档的勾组：删除模板后未归档的本次训练草稿会保留，你可以继续练完并归档。已归档历史记录完全不受影响。"
                    else "只会删除这套训练日模板，不会删除已归档的历史训练记录。" + if (state.plans.size <= 1) "删除后训练日列表会暂时为空，之后可在空白处一键套用示例模板恢复。" else "",
                    fontSize = 12.5.sp, lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(onClick = { repo.deletePlan(p.id); deleteTarget = null; toast("已删除训练日模板「${p.name}」") }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("删除", color = Color.White) }
            },
            dismissButton = { TonalButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }

    // V2.3.3 quick rename: inline validation inside the dialog (AlertDialog/SafeFormDialog block Activity Toast/Snackbar)
    renameTarget?.let { target ->
        var newName by remember(target.id) { mutableStateOf(target.name) }
        var renameErr by remember(target.id) { mutableStateOf("") }
        val attemptRename = {
            val clean = newName.trim().replace(Regex("\\s+"), " ")
            when {
                clean.isBlank() -> renameErr = "训练日名称不能为空"
                clean.length > PlanStandards.MAX_NAME_LEN -> renameErr = "训练日名称最多 ${PlanStandards.MAX_NAME_LEN} 个字（当前 ${clean.length} 字）"
                PlanStandards.duplicateNameIn(state.plans, clean, exceptId = target.id) != null -> renameErr = "已有同名训练日「$clean」，请换一个名称"
                else -> {
                    repo.savePlanTemplate(target.copy(name = clean))
                    renameTarget = null
                    toast(if (clean == target.name.trim()) "名称未变化" else "已改名为「$clean」")
                }
            }
        }
        SafeFormDialog(
            title = "重命名训练日",
            onDismiss = { renameTarget = null },
            confirmText = "保存名称",
            onConfirm = { attemptRename() },
            errorMessage = renameErr.ifBlank { null }
        ) {
            Text("给这个训练日起一个一眼能认出的短名字（最多 ${PlanStandards.MAX_NAME_LEN} 字）。动作、组次重量、来源标签与训练进度都不受影响。", fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
            Spacer(Modifier.height(10.dp))
            SoftTextField(
                value = newName,
                onValueChange = { newName = it; renameErr = "" },
                label = { Text("训练日名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Text("${newName.trim().length}/${PlanStandards.MAX_NAME_LEN} 字", fontSize = 11.sp, color = palette.onSurfaceVariant)
        }
    }
}
