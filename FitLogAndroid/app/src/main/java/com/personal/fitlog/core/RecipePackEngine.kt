package com.personal.fitlog.core

import com.personal.fitlog.model.RecipeSpec
import kotlin.math.roundToInt

/**
 * V2.15.0 (G4.2): official Tier-1 recipe_pack pure-JVM logic.
 * Recipes are declarative data (ingredients/steps/estimated macros/allergens). They never execute code or access network.
 * Logging a recipe goes through the host diet log (repo.addMeal); recipe data lives only inside the plugin package.
 */
object RecipePackEngine {
    const val MAX_RECIPES = 20
    const val MAX_INGREDIENTS = 15
    const val MAX_STEPS = 10
    val SLOT_IDS = setOf("breakfast", "lunch", "pre_workout", "dinner", "other")
    val SLOT_LABELS = mapOf(
        "breakfast" to "早餐",
        "lunch" to "午餐",
        "pre_workout" to "练前加餐",
        "dinner" to "晚餐",
        "other" to "其他/加餐"
    )
    val TAG_FILTERS = listOf("全部", "高蛋白", "低卡", "素食", "快手")
    val SERVING_OPTIONS = listOf(0.5, 1.0, 1.5, 2.0)
    private val ID_RE = Regex("^[a-z0-9_]{2,40}$")

    data class Macros(val kcal: Double, val proteinG: Double, val carbG: Double, val fatG: Double)

    fun slotLabel(slotId: String): String = SLOT_LABELS[slotId] ?: slotId

    /** Scale per-serving macros by a serving multiplier (0.5x..2x in UI, clamped 0.25..5.0). */
    fun scale(recipe: RecipeSpec, multiplier: Double): Macros {
        val k = if (multiplier.isFinite()) multiplier.coerceIn(0.25, 5.0) else 1.0
        return Macros(
            kcal = recipe.kcal * k,
            proteinG = recipe.proteinG * k,
            carbG = recipe.carbG * k,
            fatG = recipe.fatG * k
        )
    }

    fun macroSummary(recipe: RecipeSpec, multiplier: Double = 1.0): String {
        val m = scale(recipe, multiplier)
        return "${m.kcal.roundToInt()} kcal · 蛋白 ${fmt(m.proteinG)}g · 碳水 ${fmt(m.carbG)}g · 脂肪 ${fmt(m.fatG)}g"
    }

    private fun fmt(v: Double): String = if (kotlin.math.abs(v - v.roundToInt()) < 0.05) v.roundToInt().toString() else String.format(java.util.Locale.US, "%.1f", v)

    fun filter(recipes: List<RecipeSpec>, query: String, tag: String): List<RecipeSpec> {
        val q = query.trim().lowercase()
        return recipes.filter { r ->
            val tagOk = tag.isBlank() || tag == "全部" || r.tags.any { it == tag }
            val qOk = q.isEmpty() || r.name.lowercase().contains(q) || r.tags.any { it.lowercase().contains(q) } ||
                r.ingredients.any { it.name.lowercase().contains(q) } || r.steps.any { it.lowercase().contains(q) }
            tagOk && qOk
        }
    }

    /** Compact note stored with the logged meal item (ingredients + allergen/advisory reminder). */
    fun mealNote(recipe: RecipeSpec, multiplier: Double): String {
        val m = scale(recipe, multiplier)
        val ing = recipe.ingredients.joinToString("、") { "${it.name}${it.amount}" }
        val parts = mutableListOf<String>()
        if (ing.isNotBlank()) parts += "食材（${fmt(multiplier)} 份）：$ing"
        if (recipe.allergens.isNotEmpty()) parts += "过敏原提示：${recipe.allergens.joinToString("、")}"
        parts += "热量与营养为估算值，实际以食材份量与包装标签为准"
        return parts.joinToString("；").take(200)
    }

    /** Ingredient checklist lines for the detail sheet. */
    fun ingredientLines(recipe: RecipeSpec, multiplier: Double): List<String> {
        val k = multiplier.coerceIn(0.25, 5.0)
        return recipe.ingredients.map { ing ->
            val amount = ing.amount.trim()
            val scaled = Regex("^(\\d+(?:\\.\\d+)?)\\s*(.*)$").find(amount)
            if (scaled != null && k != 1.0) {
                val num = scaled.groupValues[1].toDoubleOrNull()
                if (num != null) {
                    val nv = num * k
                    val txt = if (kotlin.math.abs(nv - nv.roundToInt()) < 0.05) nv.roundToInt().toString() else String.format(java.util.Locale.US, "%.1f", nv)
                    "${ing.name} ${txt}${scaled.groupValues[2]}"
                } else "${ing.name} $amount"
            } else "${ing.name}${if (amount.isBlank()) "" else " $amount"}"
        }
    }

    /** Metadata & nutrition-sanity validation. Empty list = valid. */
    fun validateRecipe(r: RecipeSpec): List<String> {
        val errors = ArrayList<String>()
        if (!ID_RE.matches(r.id)) errors += "食谱 ID 格式不合法：${r.id}（仅小写字母/数字/下划线 2~40 位）"
        if (r.name.isBlank() || r.name.length > 40) errors += "食谱「${r.name.ifBlank { r.id }}」名称须为 1~40 字"
        if (r.slotId !in SLOT_IDS) errors += "食谱「${r.name}」餐次标识无效：${r.slotId}"
        if (r.servings !in 1..12) errors += "食谱「${r.name}」份数须为 1~12"
        if (!r.kcal.isFinite() || r.kcal !in 0.0..2000.0) errors += "食谱「${r.name}」热量不合理"
        if (!r.proteinG.isFinite() || r.proteinG !in 0.0..150.0 || !r.carbG.isFinite() || r.carbG !in 0.0..300.0 || !r.fatG.isFinite() || r.fatG !in 0.0..120.0) {
            errors += "食谱「${r.name}」三大营养素克数超出合理范围"
        } else {
            val macroKcal = 4.0 * r.proteinG + 4.0 * r.carbG + 9.0 * r.fatG
            if (r.kcal < macroKcal * 0.5 - 80.0 || r.kcal > macroKcal * 1.8 + 120.0) {
                errors += "食谱「${r.name}」热量与三大营养素严重不匹配（宏量折算约 ${macroKcal.roundToInt()} kcal，标注 ${r.kcal.roundToInt()} kcal）"
            }
        }
        if (r.minutes !in 1..180) errors += "食谱「${r.name}」耗时须为 1~180 分钟"
        if (r.tags.size > 6 || r.tags.any { it.isBlank() || it.length > 10 }) errors += "食谱「${r.name}」标签过多或过长（最多 6 个，每个 ≤10 字）"
        if (r.allergens.size > 8 || r.allergens.any { it.isBlank() || it.length > 16 }) errors += "食谱「${r.name}」过敏原提示过多或过长（最多 8 个，每个 ≤16 字）"
        if (r.ingredients.isEmpty() || r.ingredients.size > MAX_INGREDIENTS) {
            errors += "食谱「${r.name}」食材须为 1~$MAX_INGREDIENTS 项"
        } else {
            r.ingredients.forEach { ing ->
                if (ing.name.isBlank() || ing.name.length > 30) errors += "食谱「${r.name}」食材名称不合法（1~30 字）"
                if (ing.amount.length > 20) errors += "食谱「${r.name}」食材用量过长"
            }
        }
        if (r.steps.size > MAX_STEPS) errors += "食谱「${r.name}」步骤不能超过 $MAX_STEPS 步"
        if (r.steps.any { it.isBlank() || it.length > 160 }) errors += "食谱「${r.name}」步骤须为 1~160 字"
        if (r.tips.length > 200) errors += "食谱「${r.name}」小贴士不能超过 200 字"
        return errors
    }
}
