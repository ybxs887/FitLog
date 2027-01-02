package com.personal.fitlog.ui.nutrition

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.ai.*
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.LogicV2
import com.personal.fitlog.data.PhotoStorage
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.MealAiDetail
import com.personal.fitlog.model.MealAiItem
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt

/** Reusable panel: pick/take meal photo OR type description -> runs SmartFoodAnalyzer -> shows nutrition analysis card. */
@Composable
fun FoodAiAnalyzerPanel(
    state: AppState,
    compactModeSelector: Boolean = false,
    resultHint: String = "已生成营养参考，请核对分量与数值",
    showInlineCard: Boolean = true,
    refineRequest: Pair<String, Int>? = null,
    onOpenAiConfig: () -> Unit = {},
    onStatusChange: (busy: Boolean, statusText: String, error: String) -> Unit = { _, _, _ -> },
    ensureTrialInstallId: () -> String = { state.settings.aiTrialInstallId },
    onTrialRemaining: (Double) -> Unit = {},
    onBaiduRemaining: (Int) -> Unit = {},
    initialSlotId: String? = null,
    onSlotChange: (String) -> Unit = {},
    onResult: (MealAnalysis, List<String>, String) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalFitPalette.current
    val scope = rememberCoroutineScope()
    val analyzer = remember { SmartFoodAnalyzer(context) }
    val settings = state.settings

    var mode by remember(settings.foodRecogMode) { mutableStateOf(settings.foodRecogMode) }
    var desc by remember { mutableStateOf("") }
    var photoNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var showClearPhotosConfirm by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<SmartMealOutcome?>(null) }
    val promptPlugins = remember(state.installedPlugins) { state.installedPlugins.filter { it.kind == "ai_prompt_pack" && it.enabled } }
    var selectedPromptId by rememberSaveable { mutableStateOf("") }

    // V2.20.x AI-native meal context: pick which meal this is (plain labels, no hardcoded clock times) and
    // send today's earlier meals as text summaries so the model can judge this meal against the rest of the day.
    val slotOptions = remember(settings.mealSlots) {
        fun clean(raw: String) = raw.replace(Regex("^\\d{1,2}:\\d{2}\\s*"), "").trim()
        val base = settings.mealSlots.map { it.id to clean(it.label).ifBlank { it.id } }
        val withBreakfast = if (base.any { it.first == "breakfast" }) base else listOf("breakfast" to "早餐") + base
        (withBreakfast + ("other" to "加餐")).distinctBy { it.first }
    }
    fun autoSlot(): String {
        val h = java.time.LocalTime.now().hour
        val want = when {
            h in 4..10 -> "breakfast"
            h in 11..14 -> "lunch"
            h in 17..21 -> "dinner"
            else -> "other"
        }
        return want.takeIf { w -> slotOptions.any { it.first == w } } ?: slotOptions.first().first
    }
    var selectedSlotId by rememberSaveable { mutableStateOf("") }
    val fallbackSlotId = initialSlotId?.takeIf { id -> slotOptions.any { it.first == id } } ?: autoSlot()
    val effectiveSlotId = selectedSlotId.takeIf { id -> slotOptions.any { it.first == id } } ?: fallbackSlotId
    val effectiveSlotLabel = slotOptions.firstOrNull { it.first == effectiveSlotId }?.second ?: "加餐"
    val todayStr = LocalDate.now().toString()
    val priorMeals = remember(state.nutritionDays, todayStr, slotOptions) {
        state.nutritionDays[todayStr]?.meals.orEmpty().filter { it.name.isNotBlank() }.map { m ->
            val slot = slotOptions.firstOrNull { it.first == m.slotId }?.second ?: m.slotId
            "- $slot：${m.name.take(40)}（约 ${m.kcal.roundToInt()} kcal / 蛋白 ${m.proteinG.roundToInt()}g）"
        }
    }
    val priorMealsText = priorMeals.joinToString("\n")

    // Surface busy / status / error upward so a host dialog can show refine progress & errors even when input form is collapsed
    LaunchedEffect(busy, statusText, error) {
        onStatusChange(busy, statusText, error)
    }

    // Clear stale prompt selection immediately if plugin disabled/uninstalled so it never ghost-reactivates later
    LaunchedEffect(promptPlugins) {
        if (selectedPromptId.isNotBlank() && promptPlugins.none { it.id == selectedPromptId }) selectedPromptId = ""
    }
    val effectivePromptId = selectedPromptId.takeIf { id -> promptPlugins.any { it.id == id } } ?: ""

    fun runAnalysis() {
        if (photoNames.isEmpty() && desc.isBlank()) {
            error = "请先拍一张餐食照片、从相册选图，或在下方文字描述吃了什么"
            return
        }
        if (photoNames.isNotEmpty() && mode == "text_llm") {
            error = "当前是「文字描述」模式，不会上传照片。请移除照片仅用文字描述，或切到「AI 看图」模式。"
            return
        }
        error = ""
        busy = true
        statusText = when {
            settings.aiTrialMode && mode == "baidu_plus_llm" && photoNames.isNotEmpty() -> "公共额度：百度菜品识别 + AI 看图复核中..."
            settings.aiTrialMode && photoNames.isNotEmpty() -> "公共额度 · deepseek-flash 正在看图分析..."
            settings.aiTrialMode -> "公共额度 · deepseek-flash 正在分析营养..."
            mode == "baidu_plus_llm" && photoNames.isNotEmpty() -> "第1步：百度菜品识别中..."
            mode == "vision_llm" && photoNames.isNotEmpty() -> "视觉模型正在看图..."
            else -> "${settings.aiModel} 正在分析营养..."
        }
        scope.launch {
            val b64 = if (photoNames.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val f = PhotoStorage.fileFor(context, photoNames.first())
                        if (f != null) android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP) else null
                    }.getOrNull()
                }
            } else null

            val effSettings = settings.copy(foodRecogMode = if (photoNames.isEmpty()) "text_llm" else mode)
            val trialInstallId = if (effSettings.aiTrialMode) runCatching { ensureTrialInstallId() }.getOrDefault("") else ""
            val sortedSc = state.bodyScans.sortedByDescending { it.date }
            val wKg = sortedSc.firstOrNull { it.weightKg != null }?.weightKg
            val vFat = sortedSc.firstOrNull { it.visceralFat != null }?.visceralFat
            val wWater = sortedSc.firstOrNull { it.bodyWaterKg != null }?.bodyWaterKg
            val proTarget = if (LogicV2.effectiveTrainDay(state, LocalDate.now().toString())) settings.trainDayProteinG else settings.restDayProteinG

            if (photoNames.isNotEmpty() && mode == "baidu_plus_llm") {
                statusText = if (settings.aiTrialMode) "公共额度：食材识别后，deepseek-flash 正在生成成分拆解与建议..."
                else "百度识别后，${settings.aiModel} 正在生成成分拆解与建议..."
            }

            analyzer.analyze(
                effSettings, state.userProfile,
                wKg, vFat, wWater,
                proTarget, desc, b64,
                installId = trialInstallId,
                promptAddition = promptPlugins.firstOrNull { it.id == effectivePromptId }?.promptAddition ?: "",
                mealSlotLabel = effectiveSlotLabel,
                priorMealsText = priorMealsText,
                onStatus = { st -> statusText = st },
                onTrialRemaining = { rem -> onTrialRemaining(rem) },
                onBaiduRemaining = { rem -> onBaiduRemaining(rem) }
            ).onSuccess { res ->
                outcome = res
                onResult(res.analysis, photoNames, res.engineLabel)
            }.onFailure { e ->
                error = com.personal.fitlog.ai.MealJsonRepair.friendlyError(e.message)
            }
            busy = false
            statusText = ""
        }
    }

    LaunchedEffect(refineRequest?.second) {
        val req = refineRequest
        if (req != null && req.second > 0 && req.first.isNotBlank() && !busy) {
            val cleanExtra = req.first.trim()
            // Prepend fresh correction note so model sees user's explicit gram numbers first
            desc = ("用户纠正真实分量（以此为准严格重算）：$cleanExtra" + if (desc.isNotBlank()) "。原补充：$desc" else "")
            runAnalysis()
        }
    }

    if (showClearPhotosConfirm) {
        AlertDialog(
            onDismissRequest = { showClearPhotosConfirm = false },
            title = { Text("清空已选照片？") },
            text = { Text("将移除当前已选的 ${photoNames.size} 张餐食照片，需要重新拍照或从相册选择。") },
            confirmButton = {
                Button(onClick = { photoNames = emptyList(); showClearPhotosConfirm = false }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("清空") }
            },
            dismissButton = { TextButton(onClick = { showClearPhotosConfirm = false }) { Text("取消") } }
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text("这餐是", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
        HorizontalChipRow(modifier = Modifier.padding(vertical = 6.dp)) {
            slotOptions.forEach { (id, label) ->
                ChoiceChipSimple(label, effectiveSlotId == id, {
                    selectedSlotId = id
                    onSlotChange(id)
                    error = ""
                })
            }
        }
        if (priorMeals.isNotEmpty()) {
            var showPrior by remember { mutableStateOf(false) }
            Text(
                "AI 会按「${effectiveSlotLabel}」分析，并带上今天此前 ${priorMeals.size} 条餐食的文字摘要一起参考（不重发此前照片，只统计这餐的热量）",
                fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp
            )
            Text(
                if (showPrior) "收起今日已记录餐食摘要 ▴" else "查看将带上的今日餐食摘要（${priorMeals.size} 条）▾",
                fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { showPrior = !showPrior }.padding(vertical = 6.dp)
            )
            if (showPrior) {
                Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                    Text(priorMeals.joinToString("\n"), fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp, modifier = Modifier.padding(10.dp))
                }
            }
        } else {
            Text("AI 会按「${effectiveSlotLabel}」分析；今天此前还没有记录餐食，不会虚构已吃内容。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text("选择识别方式", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
        HorizontalChipRow(modifier = Modifier.padding(vertical = 6.dp)) {
            ChoiceChipSimple("百度识菜", mode == "baidu_plus_llm", { mode = "baidu_plus_llm" })
            ChoiceChipSimple("AI 看图", mode == "vision_llm", { mode = "vision_llm" })
            ChoiceChipSimple("文字描述", mode == "text_llm", { mode = "text_llm" })
        }
        // V2.7.0: public quota reminder + per-device remaining (shared by AI coach & meal recognition)
        if (settings.aiTrialMode) {
            val trialLeft = settings.aiTrialRemainingFen
            val trialOut = trialLeft <= 0.0001
            Surface(
                color = if (trialOut) FitRed.copy(alpha = 0.08f) else palette.accentSoft,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (trialOut) "公共额度已用完" else "公共额度 · 约剩 ¥${String.format(java.util.Locale.US, "%.2f", trialLeft.coerceAtLeast(0.0))}",
                            fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = if (trialOut) FitRed else palette.accentSoftText
                        )
                        Text(
                            if (trialOut) "可填写自己的 Key 继续使用" else "无需 Key，与 AI 私教共用",
                            fontSize = 10.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp
                        )
                    }
                    TagPill("公共额度", bg = palette.surface, fg = if (trialOut) FitRed else palette.accentSoftText)
                }
            }
        }
        val modeHint = when (mode) {
            "baidu_plus_llm" -> if (settings.aiTrialMode && (settings.baiduApiKey.isBlank() || settings.baiduSecretKey.isBlank()))
                "百度识菜标签 + AI 看图复核，识别更稳"
            else "百度标签作参考 + AI 看照片复核"
            "vision_llm" -> {
                if (settings.aiTrialMode) "AI 直接看图，估算热量与分量"
                else {
                    val vTarget = runCatching { AiUrls.resolveMealVisionTarget(settings).second }.getOrDefault(settings.aiModel)
                    "直接看图模型：$vTarget"
                }
            }
            else -> if (settings.aiTrialMode) "文字描述估算营养，不上传照片"
            else "纯文字描述估算营养，不上传照片（${settings.aiModel}）"
        }
        Text(modeHint, fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)

        // Inline missing-key helper with one-tap direct open of AI settings dialog
        val trialExhausted = settings.aiTrialMode && settings.aiTrialRemainingFen <= 0.0001
        val missingKeyMsg: String? = when {
            trialExhausted -> "公共试用额度已用完，填写自己的 API Key 可继续识菜"
            settings.aiTrialMode -> null
            mode == "baidu_plus_llm" -> if (settings.baiduApiKey.isBlank() || settings.baiduSecretKey.isBlank()) "百度识菜 Key 未填写（或自动降级到已配好的看图/文字模型）" else null
            mode == "vision_llm" -> {
                val visionOk = runCatching { AiUrls.resolveMealVisionTarget(settings); true }.getOrDefault(false)
                if (!visionOk) "视觉模型 Key 未配置" else null
            }
            else -> if (settings.aiKey.isBlank()) "主模型 API Key 未配置" else null
        }
        if (missingKeyMsg != null) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(palette.surfaceAlt).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(missingKeyMsg, fontSize = 11.sp, color = palette.onSurface, modifier = Modifier.weight(1f))
                Box(modifier = Modifier.heightIn(min = 40.dp).widthIn(min = 64.dp).clip(RoundedCornerShape(6.dp)).clickable { onOpenAiConfig() }, contentAlignment = Alignment.Center) { Text("去填写 Key ›", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText) }
            }
        }

        if (promptPlugins.isNotEmpty()) {
            HorizontalChipRow(modifier = Modifier.padding(top = 8.dp)) {
                ChoiceChipSimple("标准营养分析", effectivePromptId == "", { selectedPromptId = "" })
                promptPlugins.forEach { p ->
                    val shortStyle = p.name.removeSuffix("风格").removeSuffix("分析").let { if (it.endsWith("营养")) it.dropLast(2) else it }
                    ChoiceChipSimple("✦ $shortStyle", effectivePromptId == p.id, { selectedPromptId = p.id })
                }
            }
        }

        if (photoNames.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            PhotoCollageGrid(photoNames.take(4))
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("已选 ${photoNames.size} 张（分析取第 1 张）", fontSize = 11.sp, color = palette.accentSoftText)
                Box(modifier = Modifier.heightIn(min = 40.dp).clickable { showClearPhotosConfirm = true }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { Text("移除图片", fontSize = 11.sp, color = FitRed) }
            }
        }

        Spacer(Modifier.height(8.dp))
        val onCamSaved = rememberCameraCapture(
            onSaved = { name -> photoNames = (photoNames + name).take(6) },
            onError = { error = it }
        )
        val onGallery = rememberGalleryMultiPicker(maxCount = 4, onPicked = { uris ->
            scope.launch {
                val names = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri -> runCatching { PhotoStorage.importImage(context, uri) }.getOrNull() }
                }
                photoNames = (photoNames + names).take(6)
            }
        })

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalButton(onClick = onCamSaved, enabled = !busy, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("拍照", fontSize = 12.5.sp)
            }
            TonalButton(onClick = onGallery, enabled = !busy, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("相册选图", fontSize = 12.5.sp)
            }
        }

        Spacer(Modifier.height(8.dp))
        SoftTextField(
            value = desc, onValueChange = { desc = it },
            label = { Text(if (mode == "text_llm") "吃了什么？如 1拳米饭+去皮鸡腿150g+炒西兰花" else "补充说明（选填，如 鸡腿去皮了 / 两人吃）") },
            modifier = Modifier.fillMaxWidth(), minLines = 1, maxLines = 3
        )
        Spacer(Modifier.height(10.dp))
        PrimaryButton(
            onClick = { runAnalysis() },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().height(46.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(if (busy) statusText else "✨ 开始智能识菜", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            if (settings.aiTrialMode) "仅在你主动分析时上传本次照片/文字、所选餐次与今天已记录餐食的文字摘要（不重发此前照片）；公共额度服务不保存正文。"
            else "本次照片/文字、所选餐次与今天已记录餐食的文字摘要会发送到你配置的模型接口，用于本次营养估算（不重发此前照片）。",
            fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp
        )

        if (error.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Surface(color = FitRed.copy(alpha = 0.08f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text("这次没识别成功（照片和补充说明已保留，可直接重试）", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = FitRed)
                    Text(error, fontSize = 11.5.sp, lineHeight = 16.sp, color = FitRed, modifier = Modifier.padding(top = 3.dp), maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }

        if (showInlineCard) {
            outcome?.let { o ->
                Spacer(Modifier.height(12.dp))
                Text("✓ $resultHint", fontSize = 12.sp, color = palette.accentSoftText, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                MealAnalysisCard(o.analysis, o.engineLabel, o.rawCandidatesText)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MealAnalysisCard(
    analysis: MealAnalysis,
    engineLabel: String,
    rawCandidates: String = "",
    showMacros: Boolean = true,
    showTitle: Boolean = true
) {
    val palette = LocalFitPalette.current
    val tierColor = when {
        analysis.score >= 80 -> palette.accentSoft
        analysis.score >= 65 -> palette.surfaceAlt
        else -> if (palette.isDark) Color(0xFF422006) else Color(0xFFFEF3C7)
    }
    val tierFg = when {
        analysis.score >= 80 -> palette.accentSoftText
        analysis.score >= 65 -> palette.onSurface
        else -> if (palette.isDark) Color(0xFFFCD34D) else Color(0xFFB45309)
    }
    val tierNote = when {
        analysis.score >= 80 -> "较优"
        analysis.score >= 65 -> "中等"
        else -> "需调整"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceAlt,
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    if (showTitle) {
                        Text(analysis.name, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface, lineHeight = 20.sp)
                    }
                    if (engineLabel.isNotBlank()) {
                        Text(engineLabel, fontSize = 9.5.sp, color = palette.accentSoftText, lineHeight = 13.sp)
                    }
                }
                Spacer(Modifier.width(6.dp))
                Surface(shape = RoundedCornerShape(50), color = tierColor) {
                    Text("评分 ${analysis.score} · $tierNote", fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, color = tierFg, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), maxLines = 1)
                }
            }
            if (showMacros) {
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MacroMiniBox("热量 kcal", "${analysis.kcal.toInt()}", Modifier.weight(1.15f))
                    MacroMiniBox("蛋白 g", "${analysis.proteinG.roundToInt()}", Modifier.weight(1f))
                    MacroMiniBox("碳水 g", "${analysis.carbG.roundToInt()}", Modifier.weight(1f))
                    MacroMiniBox("脂肪 g", "${analysis.fatG.roundToInt()}", Modifier.weight(1f))
                }
            }

            if (analysis.items.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("分量与热量拆解（假设分量）", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.onSurfaceVariant)
                analysis.items.forEach { item ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${item.food} ${item.portion}", fontSize = 11.5.sp, color = palette.onSurface, modifier = Modifier.weight(1f), lineHeight = 16.sp)
                        Text("${item.kcal} kcal", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }

            if (analysis.tags.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    analysis.tags.forEach { tg ->
                        val positive = analysis.score >= 65
                        TagPill(if (positive) "✓ $tg" else "• $tg", bg = if (positive) palette.accentSoft else palette.surface, fg = if (positive) palette.accentSoftText else palette.onSurfaceVariant)
                    }
                }
            }
            if (analysis.warnings.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                val warnBg = if (palette.isDark) Color(0xFF3A2A0D) else Color(0xFFFEF6E0)
                val warnFg = if (palette.isDark) Color(0xFFFDE68A) else Color(0xFF92400E)
                Surface(color = warnBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        analysis.warnings.forEach { w ->
                            Text("⚠ $w", fontSize = 11.sp, color = warnFg, lineHeight = 16.sp)
                        }
                    }
                }
            }
            if (analysis.advice.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(color = palette.surface, shape = RoundedCornerShape(10.dp)) {
                    Text(analysis.advice, fontSize = 12.sp, color = palette.onSurface, lineHeight = 18.sp, modifier = Modifier.padding(10.dp))
                }
            }
            if (rawCandidates.isNotBlank()) {
                Text("识别候选：${rawCandidates.take(90)}", fontSize = 9.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp), lineHeight = 14.sp, maxLines = 2)
            }
            Text("※ 估算参考非医疗诊断；看实际体重与腰围趋势调整。", fontSize = 9.5.sp, color = palette.onSurfaceVariant, lineHeight = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun MacroMiniBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(10.dp)) {
        Column(modifier = Modifier.padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = LocalFitPalette.current.accentSoftText)
            Text(label, fontSize = 9.5.sp, color = LocalFitPalette.current.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** 把识图分析结果压成可持久化的存档快照（带长度上限，避免异常长文本膨胀状态文件）。 */
fun MealAnalysis.toMealAiDetail(engineLabel: String): MealAiDetail = MealAiDetail(
    score = score,
    engineLabel = engineLabel.trim().take(120),
    items = items.take(12).map { MealAiItem(food = it.food.trim().take(80), portion = it.portion.trim().take(60), kcal = it.kcal.coerceAtLeast(0)) },
    tags = tags.map { it.trim().take(40) }.filter { it.isNotBlank() }.take(10),
    warnings = warnings.map { it.trim().take(240) }.filter { it.isNotBlank() }.take(8),
    advice = advice.trim().take(800)
)

/** 从存档快照还原分析卡所需的数据结构；总量用当前餐食记录值，保证与账本一致。 */
fun MealAiDetail.toMealAnalysis(
    name: String,
    kcal: Double,
    proteinG: Double,
    carbG: Double,
    fatG: Double
): MealAnalysis = MealAnalysis(
    name = name,
    kcal = kcal,
    proteinG = proteinG,
    carbG = carbG,
    fatG = fatG,
    score = score.coerceIn(0, 100),
    items = items.map { FoodItemEstimate(food = it.food, portion = it.portion, kcal = it.kcal) },
    tags = tags,
    warnings = warnings,
    advice = advice
)
