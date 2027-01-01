package com.personal.fitlog.core

import com.personal.fitlog.model.WorkoutPlan
import java.math.BigDecimal

/**
 * V2.3.3 unified plan naming / source attribution / dedupe standards (pure JVM, unit-testable).
 *
 * Naming convention for generated / batched plans:
 *   "<batchTitle> · <day name>"  (e.g. "减脂推拉腿三练 · A 上肢推（胸+肩+三头）")
 * - Total length always <= 30 chars.
 * - Never double-prefix when the name already starts with the batch title or already contains " · ".
 *
 * Dedupe convention:
 * - Same name + identical exercise content (libId / sets / reps / weight / cardio dose) => true duplicate, skip.
 * - Same name + different content => keep the new plan and append （2）/（3）... so a regenerated plan is never
 *   silently dropped just because an older plan happened to share its name.
 */
object PlanStandards {
    const val MAX_NAME_LEN = 30

    // Source attribution values stored in WorkoutPlan.source (empty = legacy data from older versions)
    const val SRC_LEGACY = ""
    const val SRC_MANUAL = "manual"
    const val SRC_DRAFT = "draft"
    const val SRC_MUSCLE = "muscle"
    const val SRC_AI = "ai"
    const val SRC_AI_OFFLINE = "ai_offline"
    const val SRC_PLUGIN = "plugin"
    const val SRC_STARTER = "starter"

    private val wsRegex = Regex("\\s+")

    /** Trims & collapses inner whitespace, capped to [maxLen]. */
    fun cleanName(raw: String, maxLen: Int = MAX_NAME_LEN): String =
        raw.trim().replace(wsRegex, " ").take(maxLen)

    /**
     * Composes "<batchTitle> · <name>" within [maxLen]. If the name already carries a batch prefix
     * (starts with batchTitle or already contains " · "), returns it unchanged (still capped to maxLen).
     */
    fun composeName(name: String, batchTitle: String, maxLen: Int = MAX_NAME_LEN): String {
        val n = cleanName(name, maxLen)
        val b = cleanName(batchTitle).take(12)
        if (n.isBlank()) return b.ifBlank { "自定义课表" }.take(maxLen)
        if (b.isBlank() || n.startsWith(b) || n.contains(" · ")) return n
        val full = "$b · $n"
        if (full.length <= maxLen) return full
        val room = maxLen - 3 - b.length
        return if (room >= 6) "$b · ${n.take(room).trimEnd()}" else n
    }

    /** Best-effort source for legacy plans that were saved before WorkoutPlan.source existed. */
    fun inferSource(plan: WorkoutPlan): String {
        if (plan.source.isNotBlank()) return plan.source
        if (plan.originPluginId.isNotBlank()) return SRC_PLUGIN
        return when {
            plan.id.startsWith("ai_coach_") || plan.id.startsWith("off_") || plan.id.startsWith("ai_plan_") -> SRC_AI
            plan.id.startsWith("tpl_") -> SRC_STARTER
            plan.id.startsWith("muscle_plan_") -> SRC_MUSCLE
            else -> SRC_LEGACY
        }
    }

    /** Short display tag shown in "我的计划" cards. Empty = legacy/built-in plan without a source tag. */
    fun sourceLabel(plan: WorkoutPlan): String = when (inferSource(plan)) {
        SRC_AI, SRC_AI_OFFLINE -> "AI 定制"
        SRC_PLUGIN -> "插件包"
        SRC_STARTER -> "示例模板"
        SRC_MUSCLE -> "肌肉地图"
        SRC_DRAFT -> "自由训练"
        SRC_MANUAL -> "自建"
        else -> ""
    }

    private fun num(v: Double): String =
        if (v.isFinite()) BigDecimal.valueOf(v).stripTrailingZeros().toPlainString() else v.toString()

    /** Comparable exercise content signature (order-sensitive; ignores name/note/rest so "same workout" means same dose). */
    fun contentSignature(plan: WorkoutPlan): String = plan.exercises.joinToString("|") { e ->
        listOf(
            e.libId.ifBlank { e.name.trim() },
            e.sets.toString(),
            e.minReps.toString(),
            e.maxReps.toString(),
            num(e.weightKg),
            e.targetMinutes.toString(),
            num(e.targetDistanceKm),
            if (e.isDuration) "dur" else "rep",
            e.metricType
        ).joinToString(",")
    }

    /**
     * Resolves the name for an incoming plan against existing plans (including earlier plans accepted in the same batch).
     * @return (finalName, isExactDuplicate). isExactDuplicate=true means an existing plan has the SAME name AND the
     *         SAME exercise content, so the caller should skip this plan. Otherwise finalName is guaranteed unused.
     */
    fun resolveUniqueName(baseName: String, signature: String, existing: List<WorkoutPlan>): Pair<String, Boolean> {
        val base = cleanName(baseName).ifBlank { "未命名计划" }
        fun sameName(n: String) = existing.filter { it.name.trim() == n }
        val direct = sameName(base)
        if (direct.any { contentSignature(it) == signature }) return base to true
        if (direct.isEmpty()) return base to false
        var n = 2
        while (n <= 99) {
            val suffix = "（$n）"
            val cand = withSuffix(base, suffix)
            val matches = sameName(cand)
            if (matches.any { contentSignature(it) == signature }) return cand to true
            if (matches.isEmpty()) return cand to false
            n++
        }
        var tail = 100
        while (tail <= 999) {
            val cand = withSuffix(base, "（$tail）")
            if (sameName(cand).isEmpty()) return cand to false
            tail++
        }
        return withSuffix(base, "（新）") to false
    }

    private fun withSuffix(base: String, suffix: String): String =
        base.take((MAX_NAME_LEN - suffix.length).coerceAtLeast(1)).trimEnd() + suffix

    /** Picks a non-colliding name from existing names only (used by manual/muscle/draft save entries). */
    fun uniqueName(baseName: String, existingNames: Collection<String>): String {
        val used = existingNames.map { it.trim() }.toSet()
        val base = cleanName(baseName).ifBlank { "未命名计划" }
        if (base !in used) return base
        var n = 2
        while (n <= 999) {
            val cand = withSuffix(base, "（$n）")
            if (cand !in used) return cand
            n++
        }
        return withSuffix(base, "（新）")
    }

    /** Returns an existing plan with the same (trimmed) name except [exceptId], or null when the name is free. */
    fun duplicateNameIn(existing: List<WorkoutPlan>, name: String, exceptId: String? = null): WorkoutPlan? {
        val target = name.trim()
        if (target.isEmpty()) return null
        return existing.firstOrNull { it.id != exceptId && it.name.trim() == target }
    }
}
