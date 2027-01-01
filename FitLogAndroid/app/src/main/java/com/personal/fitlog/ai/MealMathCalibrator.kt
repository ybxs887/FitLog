package com.personal.fitlog.ai

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-JVM nutrition accounting reconciler & tag-consistency cleaner for AI meal estimates.
 * Fixes common LLM mistakes:
 *  - item breakdown kcal sums != stated total kcal;
 *  - 4P + 4C + 9F energy != stated kcal (e.g. 160 vs 170);
 *  - contradictory tags ("高纤维" on a 9g-carb salad, or 3 green praise badges on a score-55 meal).
 */
object MealMathCalibrator {

    fun reconcile(a: MealAnalysis): MealAnalysis {
        var kcal = if (a.kcal.isFinite()) a.kcal.coerceAtLeast(0.0) else 0.0
        var p = if (a.proteinG.isFinite()) a.proteinG.coerceIn(0.0, 350.0) else 0.0
        var c = if (a.carbG.isFinite()) a.carbG.coerceIn(0.0, 650.0) else 0.0
        var f = if (a.fatG.isFinite()) a.fatG.coerceIn(0.0, 300.0) else 0.0
        val items = a.items.filter { it.food.isNotBlank() }.take(8).map { it.copy(kcal = it.kcal.coerceIn(0, 3000)) }

        val itemSum = items.sumOf { it.kcal }
        if (kcal <= 0.0) {
            kcal = if (itemSum > 0) itemSum.toDouble() else (4.0 * p + 4.0 * c + 9.0 * f)
        }

        // 1) Exact integer reconciliation of item kcal so breakdown sums == total kcal (largest remainder method)
        val reconciledItems: List<FoodItemEstimate> = if (items.isNotEmpty() && kcal > 0.0 && abs(itemSum - kcal) > 1.0) {
            val target = kcal.roundToInt().coerceAtLeast(items.size)
            val s = items.sumOf { it.kcal }.coerceAtLeast(1)
            val raw = items.map { it.kcal.toDouble() / s * target }
            val floors = raw.map { it.toInt() }.toMutableList()
            var rem = target - floors.sum()
            val order = raw.indices.sortedByDescending { raw[it] - floors[it] }
            var idx = 0
            while (rem > 0 && order.isNotEmpty()) {
                val i = order[idx % order.size]
                floors[i] = floors[i] + 1
                rem--; idx++
            }
            var guard = 0
            while (rem < 0 && guard < 10000) {
                val i = order[order.size - 1 - (guard % order.size)]
                if (floors[i] > 0) { floors[i] = floors[i] - 1; rem++ }
                guard++
            }
            items.mapIndexed { i, it -> it.copy(kcal = floors[i]) }
        } else items
        if (kcal > 0.0) kcal = reconciledItems.sumOf { it.kcal }.let { if (items.isNotEmpty()) it.toDouble() else kcal }

        // 2) Macro energy reconciliation: 4P + 4C + 9F should match kcal within tight tolerance
        if (kcal > 20.0) {
            val macroK = 4.0 * p + 4.0 * c + 9.0 * f
            if (abs(macroK - kcal) > maxOf(18.0, kcal * 0.11)) {
                if (macroK > 1.0) {
                    val sc = (kcal / macroK).coerceIn(0.35, 2.8)
                    p = (p * sc).roundToInt().toDouble()
                    c = (c * sc).roundToInt().toDouble()
                    f = (f * sc).roundToInt().toDouble()
                }
                // Local integer fine-tuning so integer gram values sum closest to target kcal
                val bp = p.toInt(); val bc = c.toInt(); val bf = f.toInt()
                var bestP = bp; var bestC = bc; var bestF = bf
                var bestErr = Double.MAX_VALUE
                for (dp in -4..4) for (dc in -6..6) for (df in -3..3) {
                    val np = (bp + dp).coerceAtLeast(0)
                    val nc = (bc + dc).coerceAtLeast(0)
                    val nf = (bf + df).coerceAtLeast(0)
                    val mk = 4.0 * np + 4.0 * nc + 9.0 * nf
                    val err = abs(mk - kcal)
                    if (err < bestErr) { bestErr = err; bestP = np; bestC = nc; bestF = nf }
                }
                p = bestP.toDouble(); c = bestC.toDouble(); f = bestF.toDouble()
            }
            kcal = kcal.roundToInt().toDouble()
        }

        // 3) Tag consistency cleanup
        val cleanTags = cleanTags(a.name, a.score.coerceIn(0, 100), p, c, a.tags)
        val cleanWarnings = a.warnings.map { it.trim().take(80) }.filter { it.isNotBlank() && !it.contains("误差常见 ±20%~30%") }.distinct().take(2) +
            "分量为 AI 假设估算（误差 ±20%~30%）"

        return a.copy(
            kcal = kcal, proteinG = p, carbG = c, fatG = f,
            score = a.score.coerceIn(20, 100),
            items = reconciledItems, tags = cleanTags.take(4), warnings = cleanWarnings.distinct().take(3)
        )
    }

    fun cleanTags(name: String, score: Int, proteinG: Double, carbG: Double, rawTags: List<String>): List<String> {
        val hasWholeGrainHint = Regex("燕麦|糙米|全麦|玉米|豆|薯|荞麦|杂粮|藜麦").containsMatchIn(name)
        val hypeWords = listOf("高纤维", "营养均衡", "超棒", "完美", "满分", "减脂神器", "增肌神器", "理想正餐", "优质增肌餐")
        var tags = rawTags.map { it.trim().removePrefix("✓").trim() }.filter { it.isNotBlank() }.distinct()
            .filter { t ->
                when {
                    t.contains("高纤维") -> carbG >= 35.0 || hasWholeGrainHint
                    t.contains("高蛋白") || t.contains("蛋白充足") || t.contains("蛋白丰富") -> proteinG >= 20.0
                    else -> true
                }
            }
        val conflictingOrHype = score < 68
        if (conflictingOrHype) {
            tags = tags.filter { t -> hypeWords.none { t.contains(it) } && listOf("充足", "均衡", "丰富", "满分", "神器").none { t.contains(it) } }.take(2)
        }
        if (tags.isEmpty()) {
            tags = listOf(
                when {
                    proteinG >= 22.0 -> "蛋白不错"
                    carbG >= 35.0 -> "含主食碳水"
                    name.contains("蔬") || name.contains("沙拉") -> "含蔬菜"
                    else -> "参考估算"
                }
            )
        }
        return tags
    }
}
