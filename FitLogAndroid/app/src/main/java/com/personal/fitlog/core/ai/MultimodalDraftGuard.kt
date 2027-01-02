package com.personal.fitlog.core.ai

import com.personal.fitlog.model.AiBlock
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * V2.15.0 (G2.3 AI-3): unified "recognize -> editable draft -> explicit confirm -> write" guard for multimodal inputs.
 * Applies to meal photos/text, body-scan report photos, and future voice/video inputs.
 * Pure JVM: recognition providers may be local OCR/rules or trial/BYOK vision models, but NOTHING may call repository
 * write APIs unless the draft is valid AND the user confirmed this exact draft. Drafts render as preview-only AiBlocks.
 */
data class MealDraft(
    val name: String,
    val kcal: Double,
    val proteinG: Double,
    val carbG: Double,
    val fatG: Double,
    val slotId: String = "",
    val source: String = "ai_vision", // ai_vision | ai_text | baidu_plus_llm | manual
    val editable: Boolean = true,
    val confirmed: Boolean = false
)

data class BodyScanDraft(
    val date: String,
    val weightKg: Double? = null,
    val bodyFatPct: Double? = null,
    val skeletalMuscleKg: Double? = null,
    val waistCm: Double? = null,
    val source: String = "ai_vision",
    val editable: Boolean = true,
    val confirmed: Boolean = false
)

object MultimodalDraftGuard {

    fun sanitizeMealDraft(d: MealDraft): MealDraft = d.copy(
        name = d.name.trim().replace(Regex("\\s+"), " ").take(40).ifBlank { "未命名餐食" },
        kcal = if (d.kcal.isFinite()) d.kcal.coerceIn(0.0, 5000.0) else 0.0,
        proteinG = if (d.proteinG.isFinite()) d.proteinG.coerceIn(0.0, 500.0) else 0.0,
        carbG = if (d.carbG.isFinite()) d.carbG.coerceIn(0.0, 1000.0) else 0.0,
        fatG = if (d.fatG.isFinite()) d.fatG.coerceIn(0.0, 500.0) else 0.0,
        slotId = d.slotId.trim().take(24)
    )

    /** Returns user-facing validation errors; empty list means the draft is valid to show/apply after confirmation. */
    fun validateMealDraft(raw: MealDraft): List<String> {
        val d = sanitizeMealDraft(raw)
        val out = mutableListOf<String>()
        if (raw.name.isBlank()) out += "餐食名称不能为空"
        if (d.kcal <= 0.0) out += "热量需大于 0 kcal"
        val macroKcal = d.proteinG * 4.0 + d.carbG * 4.0 + d.fatG * 9.0
        if (d.kcal >= 50.0 && macroKcal > 0.0) {
            val diff = abs(macroKcal - d.kcal) / d.kcal
            if (diff > 0.45) out += "三大营养素折算热量（${macroKcal.roundToInt()} kcal）与总热量（${d.kcal.roundToInt()} kcal）差异过大，请检查分量"
        }
        if (d.proteinG < 0 || d.carbG < 0 || d.fatG < 0) out += "营养素不能为负数"
        return out
    }

    fun validateBodyScanDraft(raw: BodyScanDraft): List<String> {
        val out = mutableListOf<String>()
        val dateOk = runCatching { java.time.LocalDate.parse(raw.date.trim()) }.isSuccess
        if (!dateOk) out += "日期格式应为 YYYY-MM-DD"
        val w = raw.weightKg
        if (w != null && (!w.isFinite() || w !in 25.0..300.0)) out += "体重需在 25~300 kg（或留空）"
        val bf = raw.bodyFatPct
        if (bf != null && (!bf.isFinite() || bf !in 3.0..70.0)) out += "体脂率需在 3%~70%（或留空）"
        val sm = raw.skeletalMuscleKg
        if (sm != null && (!sm.isFinite() || sm !in 5.0..80.0)) out += "骨骼肌需在 5~80 kg（或留空）"
        val waist = raw.waistCm
        if (waist != null && (!waist.isFinite() || waist !in 40.0..200.0)) out += "腰围需在 40~200 cm（或留空）"
        if (listOfNotNull(w, bf, sm, waist).isEmpty()) out += "至少识别或填写一项体测指标"
        return out
    }

    /**
     * Single write gate for every multimodal flow. The host MUST pass userConfirmed=true only after the user taps the
     * explicit confirm button on the editable draft, and invalid drafts can never be written.
     */
    fun canWriteMeal(raw: MealDraft, userConfirmed: Boolean): Boolean =
        userConfirmed && validateMealDraft(raw).isEmpty()

    fun canWriteBodyScan(raw: BodyScanDraft, userConfirmed: Boolean): Boolean =
        userConfirmed && validateBodyScanDraft(raw).isEmpty()

    fun mealDraftBlock(raw: MealDraft, slotLabel: String = ""): AiBlock {
        val d = sanitizeMealDraft(raw)
        val lines = buildList {
            add("${d.name} · ${d.kcal.roundToInt()} kcal（蛋白 ${d.proteinG.roundToInt()}g / 碳水 ${d.carbG.roundToInt()}g / 脂肪 ${d.fatG.roundToInt()}g）")
            if (slotLabel.isNotBlank()) add("餐次：$slotLabel")
            if (d.slotId.isNotBlank()) add("餐次ID：${d.slotId}")
            add("来源：${when (d.source) { "ai_vision" -> "AI 看图识别"; "ai_text" -> "AI 文字估算"; "baidu_plus_llm" -> "百度标签+AI 复核"; else -> "手动" }} · 草稿可继续修改")
            add("确认前不会写入今日饮食账本")
        }
        return AiBlock(type = AiBlock.TYPE_MEAL_DRAFT, id = "draft_meal", title = "识别草稿（可编辑）", evidence = lines, modelLabel = "待确认 · 草稿").copy(
            actionLabel = "确认后才写入", actionType = "confirm_required"
        )
    }

    fun bodyDraftBlock(raw: BodyScanDraft): AiBlock {
        val lines = buildList {
            add("日期：${raw.date}")
            raw.weightKg?.let { add("体重：${round1(it)} kg") }
            raw.bodyFatPct?.let { add("体脂率：${round1(it)}%") }
            raw.skeletalMuscleKg?.let { add("骨骼肌：${round1(it)} kg") }
            raw.waistCm?.let { add("腰围：${round1(it)} cm") }
            add("来源：${if (raw.source == "ai_vision") "体测单/体态照片识别" else "手动/其他"} · 可编辑草稿")
            add("确认前不会写入身体数据与体测")
        }
        return AiBlock(type = AiBlock.TYPE_MEAL_DRAFT, id = "draft_body", title = "体测草稿（可编辑）", evidence = lines, modelLabel = "待确认 · 草稿")
    }

    private fun round1(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else String.format(java.util.Locale.US, "%.1f", v)
}
