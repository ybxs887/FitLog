package com.personal.fitlog.ui.train

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.PlanStandards
import com.personal.fitlog.model.*
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID
import com.personal.fitlog.ui.common.LocalSnackAction
import com.personal.fitlog.ui.common.SnackActionRequest

private val planEditorJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private fun exListToString(list: List<PlanExercise>): String =
    runCatching { planEditorJson.encodeToString(ListSerializer(PlanExercise.serializer()), list) }.getOrDefault("[]")

private fun stringToExList(s: String): List<PlanExercise> =
    runCatching { planEditorJson.decodeFromString(ListSerializer(PlanExercise.serializer()), s) }.getOrDefault(emptyList())

@Composable
fun PlanEditorScreen(
    state: AppState,
    app: FitApplication,
    initialPlan: WorkoutPlan?,
    onDismiss: () -> Unit,
    onSaved: (WorkoutPlan) -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val repo = app.repo
    val context = LocalContext.current

    val initialExs = remember {
        initialPlan?.exercises?.mapIndexed { idx, e -> if (e.id.isBlank()) e.copy(id = "pe_init_${idx}_" + UUID.randomUUID().toString().take(6)) else e } ?: emptyList()
    }

    var name by rememberSaveable { mutableStateOf(initialPlan?.name ?: "") }
    var note by rememberSaveable { mutableStateOf(initialPlan?.note ?: "") }
    var phase by rememberSaveable { mutableStateOf(if (initialPlan?.phase in listOf("P1", "P2", "CUSTOM")) initialPlan?.phase ?: "CUSTOM" else "CUSTOM") }
    var code by rememberSaveable { mutableStateOf(initialPlan?.code?.ifBlank { "自定义" } ?: "自定义") }

    val exs = rememberSaveable(
        saver = listSaver(
            save = { listOf(exListToString(it)) },
            restore = { saved -> mutableStateListOf<PlanExercise>().apply { stringToExList(saved.firstOrNull().orEmpty()).forEach { add(it) } } }
        )
    ) {
        mutableStateListOf<PlanExercise>().apply { initialExs.forEach { add(it) } }
    }

    var expandedIds by rememberSaveable { mutableStateOf(setOf<String>().let { init -> if (initialExs.isNotEmpty()) setOf(initialExs.first().id) else init }) }
    var showLibraryPicker by rememberSaveable { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf("") }
    val invalidKeys = remember { mutableStateMapOf<String, Boolean>() }
    val actionSnack = LocalSnackAction.current
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val currentSnapshot = exListToString(exs.toList()) + "|" + name + "|" + note + "|" + phase + "|" + code
    val initialSnapshot = remember {
        exListToString(initialExs) + "|" + (initialPlan?.name ?: "") + "|" + (initialPlan?.note ?: "") + "|" +
            (if (initialPlan?.phase in listOf("P1", "P2", "CUSTOM")) initialPlan?.phase ?: "CUSTOM" else "CUSTOM") + "|" + (initialPlan?.code?.ifBlank { "自定义" } ?: "自定义")
    }
    val isDirty = currentSnapshot != initialSnapshot

    fun requestClose() {
        if (isDirty) showDiscardConfirm = true else onDismiss()
    }

    BackHandler(enabled = showLibraryPicker) { showLibraryPicker = false }
    BackHandler(enabled = !showLibraryPicker && (isDirty || showDiscardConfirm)) {
        if (showDiscardConfirm) showDiscardConfirm = false else showDiscardConfirm = true
    }

    fun doSave() {
        if (invalidKeys.isNotEmpty()) {
            errorMsg = "请先修正超出范围的参数（${invalidKeys.keys.take(3).joinToString("、")}），本次未保存"
            toast(errorMsg)
            return
        }
        val cleanName = name.trim().replace(Regex("\\s+"), " ")
        if (cleanName.isBlank()) {
            errorMsg = "请先在上方填写训练日名称"
            toast("保存失败：请填写训练日名称")
            return
        }
        if (cleanName.length > PlanStandards.MAX_NAME_LEN) {
            errorMsg = "训练日名称最多 ${PlanStandards.MAX_NAME_LEN} 个字（当前 ${cleanName.length} 字），请缩短后再保存"
            toast("保存失败：训练日名称最多 ${PlanStandards.MAX_NAME_LEN} 个字")
            return
        }
        if (PlanStandards.duplicateNameIn(state.plans, cleanName, exceptId = initialPlan?.id) != null) {
            errorMsg = "「训练日」里已有同名训练日「$cleanName」，请换一个名称再保存"
            toast("保存失败：已有同名训练日「$cleanName」")
            return
        }
        if (exs.isEmpty()) {
            errorMsg = "请至少添加 1 个动作到训练日中"
            toast("保存失败：请至少添加 1 个动作")
            return
        }
        errorMsg = ""
        val cleanPhase = if (phase in listOf("P1", "P2", "CUSTOM")) phase else "CUSTOM"
        val finalCode = code.trim().ifBlank { if (cleanPhase == "CUSTOM") "自定义" else "A" }
        val baseId = initialPlan?.id ?: "plan_${System.currentTimeMillis()}"
        val saved = WorkoutPlan(
            id = baseId,
            name = cleanName,
            phase = cleanPhase,
            code = finalCode.take(8),
            note = note.trim(),
            exercises = exs.mapIndexed { idx, e -> e.copy(id = e.id.ifBlank { "pe_${baseId}_$idx" }, name = e.name.trim().ifBlank { "动作${idx + 1}" }) },
            isCustom = initialPlan?.isCustom ?: true,
            originPluginId = initialPlan?.originPluginId ?: "",
            userModified = initialPlan?.userModified ?: false,
            // V2.3.3: keep source/batch/createdAt of the edited plan; brand-new manual plans are stamped "manual"
            source = initialPlan?.source ?: PlanStandards.SRC_MANUAL,
            batchTitle = initialPlan?.batchTitle ?: "",
            createdAtMs = if (initialPlan != null) initialPlan.createdAtMs else System.currentTimeMillis()
        )
        onSaved(saved)
    }

    if (showLibraryPicker) {
        val pickerSnackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val pickerToast: (String) -> Unit = { msg ->
            scope.launch {
                pickerSnackbar.currentSnackbarData?.dismiss()
                pickerSnackbar.showSnackbar(msg, duration = SnackbarDuration.Short)
            }
        }
        Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
            Row(
                modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { showLibraryPicker = false }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回训练日编辑", tint = palette.onSurface)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("挑选动作加入训练日", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Text("当前训练日已有 ${exs.size} 个动作 · 点「+ 加入」连续添加，行内显示已加次数", fontSize = 11.sp, color = palette.onSurfaceVariant)
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                ExerciseLibraryView(
                    state = state, app = app, toast = pickerToast,
                    addButtonLabel = "+ 加入",
                    pinSearchBar = true,
                    detailAddLabel = "加入当前训练日",
                    onAddExercise = { pe ->
                        val newEx = pe.copy(id = "pe_" + UUID.randomUUID().toString().take(12))
                        exs.add(newEx)
                        FeedbackFx.tick(context, state.settings.hapticFeedback)
                    }
                )
                SnackbarHost(
                    hostState = pickerSnackbar,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
            Surface(color = palette.surface, shadowElevation = 6.dp) {
                PrimaryButton(
                    onClick = { showLibraryPicker = false },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("完成挑选，返回训练日编辑器（共 ${exs.size} 个动作）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { requestClose() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "取消编辑", tint = palette.onSurface)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(if (initialPlan == null) "新建训练日" else "编辑训练日", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text(if (isDirty) "有未保存的改动（点「保存」生效）" else "改动只在点「保存」后生效", fontSize = 11.sp, color = if (isDirty) palette.accentSoftText else palette.onSurfaceVariant)
            }
            PrimaryButton(
                onClick = { doSave() },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) { Text("保存", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold) }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (errorMsg.isNotBlank()) {
                item(key = "error_banner") {
                    Surface(color = FitRed.copy(alpha = 0.12f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(errorMsg, color = FitRed, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(10.dp))
                    }
                }
            }
            item(key = "basic_info") {
                SectionCard(contentPadding = PaddingValues(15.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SoftTextField(
                            value = name, onValueChange = { name = it },
                            label = { Text("训练日名称（如：背 + 后束日）") }, singleLine = true,
                            shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()
                        )
                        Text("分组", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.onSurfaceVariant)
                        HorizontalChipRow {
                            ChoiceChipSimple("阶段一 P1", phase == "P1", { phase = "P1" })
                            ChoiceChipSimple("阶段二 P2", phase == "P2", { phase = "P2" })
                            ChoiceChipSimple("自定义模板", phase == "CUSTOM", { phase = "CUSTOM" })
                        }
                        if (phase != "CUSTOM") {
                            SoftTextField(
                                value = code, onValueChange = { code = it.take(6) },
                                label = { Text("轮换代号（如 A / B / C / D，用于轮换顺序）") }, singleLine = true,
                                shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()
                            )
                        }
                        SoftTextField(
                            value = note, onValueChange = { note = it },
                            label = { Text("热身 / 有氧备注（选填）") }, singleLine = false, maxLines = 3,
                            shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item(key = "ex_header") {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("动作列表（${exs.size}）", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (exs.isNotEmpty()) {
                            val allOpen = exs.all { it.id in expandedIds }
                            Text(
                                if (allOpen) "全部收起" else "全部展开",
                                fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                    expandedIds = if (allOpen) emptySet() else exs.map { it.id }.toSet()
                                }.padding(horizontal = 6.dp, vertical = 6.dp)
                            )
                        }
                        TonalButton(
                            onClick = { showLibraryPicker = true },
                            containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
                        ) { Text("+ 从动作库添加", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }

            if (exs.isEmpty()) {
                item(key = "empty_ex") {
                    SectionCard { EmptyBoxHint("还没有动作\n点下方「添加动作到训练日」从动作库挑选") }
                }
            }

            itemsIndexed(exs, key = { _, e -> e.id }) { idx, e ->
                val isExpanded = e.id in expandedIds
                val mtEdit = com.personal.fitlog.core.Engine.metricTypeOf(e)
                val summaryReps = when (mtEdit) {
                    "cardio_dist_time" -> "${e.targetMinutes.takeIf { it > 0 } ?: e.minReps}分${if (e.targetDistanceKm > 0) "/${e.targetDistanceKm}km" else ""}"
                    "duration_sec" -> "${e.minReps}秒"
                    else -> if (e.minReps == e.maxReps) "${e.minReps}次" else "${e.minReps}-${e.maxReps}次"
                }
                val summaryKg = if (mtEdit in setOf("weight_reps", "assist_reps") && e.weightKg > 0.0) " · ${if (mtEdit == "assist_reps") "辅助" else ""}${com.personal.fitlog.core.Engine.formatNum(e.weightKg, 1)}kg" else ""
                SectionCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable {
                                expandedIds = if (isExpanded) expandedIds - e.id else expandedIds + e.id
                            }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${idx + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText, modifier = Modifier.width(20.dp))
                                Column {
                                    Text(e.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${e.sets}组 × $summaryReps$summaryKg · 休${e.restSec}s", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1)
                                }
                            }
                            IconButton(
                                onClick = { if (idx > 0) { val tmp = exs[idx - 1]; exs[idx - 1] = exs[idx]; exs[idx] = tmp } },
                                enabled = idx > 0, modifier = Modifier.size(40.dp)
                            ) { Text("↑", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (idx > 0) palette.onSurface else palette.onSurfaceVariant.copy(alpha = 0.3f)) }
                            IconButton(
                                onClick = { if (idx < exs.lastIndex) { val tmp = exs[idx + 1]; exs[idx + 1] = exs[idx]; exs[idx] = tmp } },
                                enabled = idx < exs.lastIndex, modifier = Modifier.size(40.dp)
                            ) { Text("↓", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (idx < exs.lastIndex) palette.onSurface else palette.onSurfaceVariant.copy(alpha = 0.3f)) }
                            IconButton(
                                onClick = { expandedIds = if (isExpanded) expandedIds - e.id else expandedIds + e.id },
                                modifier = Modifier.size(40.dp)
                            ) { Icon(if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = if (isExpanded) "收起参数" else "展开参数", tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
                            IconButton(
                                onClick = {
                                    val delIdx = idx
                                    val delEx = exs[idx]
                                    exs.removeAt(idx)
                                    expandedIds = expandedIds - e.id
                                    actionSnack?.invoke(SnackActionRequest(message = "已移除「${delEx.name}」", actionLabel = "撤销删除", longDuration = true, onAction = {
                                        if (exs.none { it.id == delEx.id }) exs.add(delIdx.coerceIn(0, exs.size), delEx)
                                    }))
                                },
                                modifier = Modifier.size(40.dp)
                            ) { Icon(Icons.Default.DeleteOutline, contentDescription = "删除该动作", tint = FitRed, modifier = Modifier.size(19.dp)) }
                        }

                        if (isExpanded) {
                            HorizontalDivider(color = palette.outline.copy(alpha = 0.5f), thickness = 0.6.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IntField(label = "组数", onValidityChange = { ok -> if (ok) invalidKeys.remove("组数") else invalidKeys["组数"] = true }, external = e.sets, minVal = 1, maxVal = 30, modifier = Modifier.weight(1f)) { newVal ->
                                    exs[idx] = e.copy(sets = newVal)
                                }
                                IntField(label = "休息(秒)", onValidityChange = { ok -> if (ok) invalidKeys.remove("休息(秒)") else invalidKeys["休息(秒)"] = true }, external = e.restSec, minVal = 10, maxVal = 600, modifier = Modifier.weight(1.2f)) { newVal ->
                                    exs[idx] = e.copy(restSec = newVal)
                                }
                                if (mtEdit == "cardio_dist_time") {
                                    IntField(label = "目标分钟", onValidityChange = { ok -> if (ok) invalidKeys.remove("目标分钟") else invalidKeys["目标分钟"] = true }, external = e.targetMinutes.takeIf { it > 0 } ?: 20, minVal = 1, maxVal = 300, modifier = Modifier.weight(1f)) { newVal ->
                                        exs[idx] = e.copy(targetMinutes = newVal, minReps = newVal, maxReps = newVal)
                                    }
                                } else if (e.isDuration) {
                                    IntField(label = "时长(秒)", onValidityChange = { ok -> if (ok) invalidKeys.remove("时长(秒)") else invalidKeys["时长(秒)"] = true }, external = e.minReps, minVal = 5, maxVal = 900, modifier = Modifier.weight(1f)) { newVal ->
                                        exs[idx] = e.copy(minReps = newVal, maxReps = newVal)
                                    }
                                } else {
                                    IntField(label = "最少次数", onValidityChange = { ok -> if (ok) invalidKeys.remove("最少次数") else invalidKeys["最少次数"] = true }, external = e.minReps, minVal = 1, maxVal = 200, modifier = Modifier.weight(1f)) { newVal ->
                                        exs[idx] = e.copy(minReps = newVal, maxReps = maxOf(e.maxReps, newVal))
                                    }
                                }
                            }

                            HorizontalChipRow {
                                listOf(45, 60, 90, 120, 180).forEach { sec ->
                                    val selected = e.restSec == sec
                                    TonalButton(
                                        onClick = { exs[idx] = e.copy(restSec = sec) },
                                        containerColor = if (selected) palette.buttonBg else palette.surfaceAlt,
                                        contentColor = if (selected) palette.buttonText else palette.onSurfaceVariant,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                                    ) { Text("${sec}s", fontSize = 11.sp) }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (mtEdit == "cardio_dist_time") {
                                    DoubleField(label = "目标公里km", onValidityChange = { ok -> if (ok) invalidKeys.remove("目标公里km") else invalidKeys["目标公里km"] = true }, external = if (e.targetDistanceKm > 0) e.targetDistanceKm else 3.0, modifier = Modifier.weight(1f)) { newVal ->
                                        exs[idx] = e.copy(targetDistanceKm = newVal.coerceIn(0.0, 200.0))
                                    }
                                    Spacer(Modifier.weight(1f))
                                } else if (mtEdit == "duration_sec" && e.isBodyweight) {
                                    Text("静态拉伸/支撑以秒数衡量，无需负重。", fontSize = 11.sp, color = palette.onSurfaceVariant, modifier = Modifier.weight(1.8f))
                                    Spacer(Modifier.weight(0.2f))
                                } else if (!e.isDuration) {
                                    IntField(label = "最多次数", onValidityChange = { ok -> if (ok) invalidKeys.remove("最多次数") else invalidKeys["最多次数"] = true }, external = e.maxReps, minVal = e.minReps, maxVal = 300, modifier = Modifier.weight(1f)) { newVal ->
                                        exs[idx] = e.copy(maxReps = maxOf(newVal, e.minReps))
                                    }
                                    DoubleField(label = if (e.perSide) "重量(每只kg)" else "重量(kg)", external = e.weightKg, modifier = Modifier.weight(1.1f)) { newVal ->
                                        exs[idx] = e.copy(weightKg = newVal.coerceAtLeast(0.0))
                                    }
                                } else {
                                    DoubleField(label = "负重kg(可0)", onValidityChange = { ok -> if (ok) invalidKeys.remove("负重kg(可0)") else invalidKeys["负重kg(可0)"] = true }, external = e.weightKg, modifier = Modifier.weight(1.1f)) { newVal ->
                                        exs[idx] = e.copy(weightKg = newVal.coerceAtLeast(0.0))
                                    }
                                }
                                DoubleField(label = "步长kg", onValidityChange = { ok -> if (ok) invalidKeys.remove("步长kg") else invalidKeys["步长kg"] = true }, external = e.stepKg, modifier = Modifier.weight(1f)) { newVal ->
                                    exs[idx] = e.copy(stepKg = newVal.coerceAtLeast(0.0).coerceAtMost(50.0))
                                }
                            }

                            Text("这个动作的记录方式（有氧按分钟+公里，静态支撑/拉伸按秒，力量按重量×次数）", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                            HorizontalChipRow {
                                listOf("weight_reps" to "重量×次", "bodyweight_reps" to "自重/负重", "assist_reps" to "辅助器械", "duration_sec" to "计时秒", "cardio_dist_time" to "有氧分+km").forEach { (k, lbl) ->
                                    ChoiceChipSimple(lbl, mtEdit == k, {
                                        exs[idx] = when (k) {
                                            "weight_reps" -> e.copy(metricType = k, isDuration = false, isBodyweight = false, minReps = e.minReps.coerceIn(1, 50), maxReps = e.maxReps.coerceIn(e.minReps.coerceIn(1, 50), 80), weightKg = if (e.weightKg > 0) e.weightKg else 10.0)
                                            "bodyweight_reps" -> e.copy(metricType = k, isDuration = false, isBodyweight = true, minReps = e.minReps.coerceIn(1, 60), maxReps = maxOf(e.maxReps, e.minReps.coerceIn(1, 60)))
                                            "assist_reps" -> e.copy(metricType = k, isDuration = false, isBodyweight = false, weightKg = if (e.weightKg > 0) e.weightKg else 20.0, minReps = 8, maxReps = 12)
                                            "duration_sec" -> e.copy(metricType = k, isDuration = true, minReps = 30, maxReps = 30, weightKg = 0.0)
                                            else -> e.copy(metricType = k, isDuration = false, isBodyweight = true, targetMinutes = e.targetMinutes.takeIf { it > 0 } ?: 20, targetDistanceKm = e.targetDistanceKm.takeIf { it > 0 } ?: 3.0, sets = 1, restSec = e.restSec)
                                        }
                                    })
                                }
                            }

                            SoftTextField(
                                value = e.notes, onValueChange = { v -> exs[idx] = e.copy(notes = v) },
                                label = { Text("动作备注（选填，如 每只重量 / 替代动作）", fontSize = 11.sp) },
                                singleLine = false, maxLines = 3, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            item(key = "bottom_add") {
                Spacer(Modifier.height(4.dp))
                TonalButton(
                    onClick = { showLibraryPicker = true },
                    containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("+ 添加动作到训练日", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(10.dp))
                if (errorMsg.isNotBlank()) {
                    Text(errorMsg, color = FitRed, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 6.dp))
                }
                PrimaryButton(
                    onClick = { doSave() },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("保存训练日模板", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(28.dp))
            }
        }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("放弃未保存的修改？") },
            text = { Text("你在训练日编辑器里改过内容，尚未点「保存」。直接离开将丢失这些修改。") },
            confirmButton = {
                Button(onClick = { showDiscardConfirm = false; onDismiss() }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("放弃修改并离开", color = Color.White) }
            },
            dismissButton = { TonalButton(onClick = { showDiscardConfirm = false }) { Text("继续编辑") } }
        )
    }
}

@Composable
private fun IntField(label: String, external: Int, minVal: Int, maxVal: Int, modifier: Modifier = Modifier, onValidityChange: (Boolean) -> Unit = {}, onChange: (Int) -> Unit) {
    var text by remember { mutableStateOf(external.toString()) }
    LaunchedEffect(external) {
        if ((text.toIntOrNull() ?: -99999) != external) text = external.toString()
    }
    val isIntOk = text.toIntOrNull()?.let { it in minVal..maxVal } == true
    LaunchedEffect(isIntOk) { onValidityChange(isIntOk) }
    SoftTextField(
        value = text,
        onValueChange = { raw ->
            val filtered = raw.filter { it.isDigit() }.take(4)
            text = filtered
            val v = filtered.toIntOrNull()
            if (v != null && v in minVal..maxVal) onChange(v)
        },
        label = { val ok = text.toIntOrNull()?.let { it in minVal..maxVal } == true; Text(if (ok) label else "$label(${minVal}~${maxVal})", fontSize = 11.sp, color = if (ok) LocalFitPalette.current.onSurfaceVariant else FitRed) },
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier.onFocusChanged { st ->
            if (!st.isFocused) {
                val v = text.toIntOrNull()
                if (v == null || v !in minVal..maxVal) text = external.toString() else onChange(v)
            }
        }
    )
}

@Composable
private fun DoubleField(label: String, external: Double, modifier: Modifier = Modifier, onValidityChange: (Boolean) -> Unit = {}, onChange: (Double) -> Unit) {
    fun fmt(d: Double) = if (d % 1.0 == 0.0) d.toInt().toString() else d.toString()
    var text by remember { mutableStateOf(fmt(external)) }
    LaunchedEffect(external) {
        if ((text.toDoubleOrNull() ?: -99999.0) != external) text = fmt(external)
    }
    val isDoubleOk = text.toDoubleOrNull()?.let { it.isFinite() && it in 0.0..2000.0 } == true
    LaunchedEffect(isDoubleOk) { onValidityChange(isDoubleOk) }
    SoftTextField(
        value = text,
        onValueChange = { raw ->
            val filtered = raw.filter { it.isDigit() || it == '.' }.take(7)
            text = filtered
            val v = filtered.toDoubleOrNull()
            if (v != null && v.isFinite() && v in 0.0..2000.0) onChange(v)
        },
        label = { val ok = text.toDoubleOrNull()?.let { it.isFinite() && it in 0.0..2000.0 } == true; Text(if (ok) label else "$label(0~2000)", fontSize = 11.sp, color = if (ok) LocalFitPalette.current.onSurfaceVariant else FitRed) },
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.onFocusChanged { st ->
            if (!st.isFocused) {
                val v = text.toDoubleOrNull()
                if (v == null || !v.isFinite() || v !in 0.0..2000.0) text = fmt(external) else onChange(v)
            }
        }
    )
}
