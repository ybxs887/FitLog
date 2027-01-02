package com.personal.fitlog.core.coach

import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.PlanStandards
import com.personal.fitlog.core.ai.MealDraft
import com.personal.fitlog.core.ai.MultimodalDraftGuard
import com.personal.fitlog.model.*
import java.time.LocalDate

/**
 * V2.14.0: unified, pure-JVM AI write command bus.
 * All AI-authored plan changes go through: validate (done by AiCoachEngine) -> preview in UI -> user confirm ->
 * apply() in ONE deterministic transaction -> persistent undo record (AppState.lastAiUndo) -> one-tap undo.
 *
 * No UI code may mutate plans/draft directly from model output; add_plans is no longer auto-applied on receipt.
 */
object FitCommandBus {

    data class ApplyResult(
        val applied: Boolean,
        val alreadyApplied: Boolean = false,
        val message: String = "",
        val newState: AppState = AppState(),
        val undo: AiUndoRecord? = null,
        val addedPlanIds: List<String> = emptyList(),
        val addedPlanRefs: List<String> = emptyList(),
        val skippedDuplicates: Int = 0,
        val changeSummaries: List<String> = emptyList()
    )

    fun draftForPlan(plan: WorkoutPlan): WorkoutDraft {
        val usedDraftExIds = mutableSetOf<String>()
        val now = System.currentTimeMillis()
        val today = LocalDate.now().toString()
        return WorkoutDraft(
            planId = plan.id, planName = plan.name, phase = plan.phase, code = plan.code,
            date = today, startEpochMs = now, startedAtMs = null,
            exercises = plan.exercises.map { rawEx ->
                val e = com.personal.fitlog.core.CardioMetricCatalog.normalizePlanExercise(rawEx)
                var exId = e.id.ifBlank { "ex_${plan.id}_u" }
                var suffix = 1
                val baseCand = exId
                while (usedDraftExIds.contains(exId)) { exId = "${baseCand}_$suffix"; suffix++ }
                usedDraftExIds.add(exId)
                DraftExercise(
                    planExId = exId, name = e.name, libId = e.libId, pattern = e.pattern,
                    targetSets = e.sets, minReps = e.minReps, maxReps = e.maxReps,
                    stepKg = e.stepKg, restSec = e.restSec, isDuration = e.isDuration, isBodyweight = e.isBodyweight,
                    notes = e.notes, perSide = e.perSide && !e.name.contains("高脚杯"),
                    metricType = Engine.metricTypeOf(e),
                    targetMinutes = e.targetMinutes,
                    targetDistanceKm = e.targetDistanceKm,
                    targetSpeedKmh = e.targetSpeedKmh,
                    targetInclinePct = e.targetInclinePct,
                    targetResistanceLevel = e.targetResistanceLevel,
                    targetCadence = e.targetCadence,
                    sets = List(e.sets) {
                        val mt = Engine.metricTypeOf(e)
                        SetEntry(
                            kg = if (e.isBodyweight) 0.0 else e.weightKg, reps = e.minReps, warmup = false, done = false,
                            minutes = if (mt == "cardio_dist_time") (if (e.targetMinutes > 0) e.targetMinutes.toDouble() else 20.0) else 0.0,
                            distanceKm = if (mt == "cardio_dist_time") e.targetDistanceKm.coerceAtLeast(0.0) else 0.0
                        )
                    }
                )
            },
            cardioNote = ""
        )
    }

    /**
     * Applies validated changes deterministically. If nothing can be applied, returns applied=false with original state.
     * @param changeIndices original indices of [changes] in the proposal (for UI "▶ 练这套" refs)
     */
    fun apply(
        state: AppState,
        changes: List<AiCoachEngine.CoachChange>,
        applyKey: String,
        label: String = "",
        changeIndices: List<Int> = changes.indices.toList(),
        nowMs: Long = System.currentTimeMillis()
    ): ApplyResult {
        if (changes.isEmpty()) return ApplyResult(false, message = "没有可应用的变更", newState = state)
        if (applyKey.isNotBlank() && (state.lastAiUndo?.applyKey == applyKey || state.appliedAiKeys.contains(applyKey))) {
            return ApplyResult(false, alreadyApplied = true, message = "该 AI 变更已经应用过，无需重复应用", newState = state, undo = state.lastAiUndo)
        }
        val undo = AiUndoRecord(
            id = "aiundo_${nowMs}",
            label = label.ifBlank { changes.joinToString(" / ") { it.title } }.take(80),
            applyKey = applyKey,
            createdAtMs = nowMs,
            plans = state.plans,
            draft = state.draft,
            selectedPlanId = state.selectedPlanId,
            activePhase = state.activePhase
        )
        var cur = state
        val addedIds = mutableListOf<String>()
        val addedRefs = mutableListOf<String>()
        var skipped = 0
        val summaries = mutableListOf<String>()
        var anyApplied = false

        changes.forEachIndexed { listIdx, ch ->
            val originalIdx = changeIndices.getOrElse(listIdx) { listIdx }
            when (ch.type) {
                "add_plans" -> {
                    val outcome = CoachOfflinePlanner.prepareAutoAddPlansDetailed(listOf(ch), cur.plans, nowMs + listIdx)
                    skipped += outcome.skippedDuplicates
                    if (outcome.added.isNotEmpty()) {
                        anyApplied = true
                        val merged = cur.plans + outcome.added
                        val hasChecked = cur.draft?.exercises?.any { e -> e.sets.any { it.done } } == true
                        cur = if (hasChecked) {
                            cur.copy(plans = merged)
                        } else {
                            val first = outcome.added.first()
                            cur.copy(plans = merged, activePhase = first.phase, selectedPlanId = first.id, draft = draftForPlan(first))
                        }
                        addedIds += outcome.added.map { it.id }
                        outcome.entries.filter { !it.skippedDuplicate && it.planId.isNotBlank() }.forEach { e ->
                            addedRefs += "${originalIdx}|${e.planIndex}|${e.planId}"
                        }
                        summaries += "新增 ${outcome.added.size} 套课表：" + outcome.added.joinToString("、") { it.name }
                    }
                }
                "update_plans" -> {
                    val newP = ch.plans.firstOrNull()
                    val targetId = ch.targetPlanId.ifBlank { newP?.id.orEmpty() }
                    val existing = cur.plans.firstOrNull { it.id == targetId }
                    if (newP != null && existing != null) {
                        val updated = newP.copy(
                            id = existing.id, phase = existing.phase, code = existing.code,
                            name = if (newP.name.isBlank()) existing.name else newP.name
                        )
                        val hasChecked = cur.draft?.exercises?.any { e -> e.sets.any { it.done } } == true
                        val refreshDraft = cur.draft != null && cur.draft.planId == updated.id && !hasChecked
                        cur = cur.copy(
                            plans = cur.plans.map { if (it.id == updated.id) updated else it },
                            draft = if (refreshDraft) draftForPlan(updated) else cur.draft
                        )
                        anyApplied = true
                        summaries += "修改课表：${updated.name}"
                        addedIds += updated.id
                        addedRefs += "${originalIdx}|0|${updated.id}"
                    }
                }
                "replace_plans" -> {
                    val batch = ch.title.trim().take(30).ifBlank { "AI 定制" }
                    val ts = nowMs + listIdx
                    val existingIds = cur.plans.map { it.id }.toMutableSet()
                    val mapped = ch.plans.mapIndexed { idx, p ->
                        var newId = "ai_plan_${ts}_$idx"
                        var n = 1
                        while (newId in existingIds) { newId = "ai_plan_${ts}_${idx}_$n"; n++ }
                        existingIds.add(newId)
                        p.copy(
                            id = newId, phase = "CUSTOM", isCustom = true, originPluginId = "",
                            name = PlanStandards.composeName(p.name, batch),
                            note = p.note.take(180),
                            source = PlanStandards.SRC_AI,
                            batchTitle = p.batchTitle.trim().ifBlank { batch }.take(30),
                            createdAtMs = ts
                        )
                    }
                    if (mapped.isNotEmpty()) {
                        val hasChecked = cur.draft?.exercises?.any { e -> e.sets.any { it.done } } == true
                        val first = mapped.first()
                        val curDraft = cur.draft
                        cur = if (hasChecked && curDraft != null) {
                            // Keep the in-progress plan template so draft/session pointers never dangle while training.
                            val activeOld = cur.plans.firstOrNull { it.id == curDraft.planId }
                            val safePlans = if (activeOld != null) mapped + activeOld else mapped
                            cur.copy(plans = safePlans)
                        } else {
                            cur.copy(plans = mapped, selectedPlanId = first.id, activePhase = first.phase, draft = draftForPlan(first))
                        }
                        anyApplied = true
                        summaries += "整体替换为 ${mapped.size} 套课表：${ch.title}" + (if (hasChecked && cur.draft != null) "（当前进行中的课表保留至训练归档）" else "")
                        addedIds += mapped.map { it.id }
                        mapped.forEachIndexed { idx, pl -> addedRefs += "${originalIdx}|$idx|${pl.id}" }
                    }
                }
            }
        }
        if (!anyApplied) {
            val msg = when {
                skipped > 0 -> "这些课表与「训练日」已有课表完全一致，未重复添加"
                else -> "没有可应用的课表变更（目标课表可能已不存在）"
            }
            return ApplyResult(false, message = msg, newState = state, skippedDuplicates = skipped, changeSummaries = summaries)
        }
        val finalState = cur.copy(
            lastAiUndo = undo,
            appliedAiKeys = if (applyKey.isBlank()) cur.appliedAiKeys else (cur.appliedAiKeys + applyKey).takeLast(200)
        )
        return ApplyResult(
            applied = true,
            message = summaries.joinToString("；"),
            newState = finalState,
            undo = undo,
            addedPlanIds = addedIds,
            addedPlanRefs = addedRefs,
            skippedDuplicates = skipped,
            changeSummaries = summaries
        )
    }

    /**
     * V2.14.0 invariant applied by FitRepository.update on every state mutation:
     * if the user manually changes plans or draft after an AI apply, clear the undo slot so an old snapshot can never
     * overwrite later edits or checked workout progress. Unrelated updates (meals, scans, settings) keep the undo slot.
     */
    fun reconcileAfterUpdate(prev: AppState, next: AppState): AppState {
        val staleUndo = next.lastAiUndo != null && next.lastAiUndo == prev.lastAiUndo &&
            (next.plans != prev.plans || next.draft != prev.draft ||
                next.selectedPlanId != prev.selectedPlanId || next.activePhase != prev.activePhase)
        return if (staleUndo) next.copy(lastAiUndo = null) else next
    }

    /** Restore/import must never resurrect an AI undo snapshot or idempotency keys from another device/backup. */
    fun stripUndoForRestore(state: AppState): AppState = state.copy(lastAiUndo = null, appliedAiKeys = emptyList())

    /** Export must not leak undo snapshots into backups (restore would strip anyway). */
    fun stripUndoForExport(state: AppState): AppState = state.copy(lastAiUndo = null, appliedAiKeys = emptyList())

    data class MealApplyResult(
        val applied: Boolean,
        val alreadyApplied: Boolean = false,
        val message: String = "",
        val newState: AppState = AppState(),
        val undo: AiUndoRecord? = null,
        val mealId: String = ""
    )

    /**
     * V2.15.0 (G4): single-transaction meal draft write for SDUI preview_log_meal / plugin actions.
     * Requires a valid MealDraft (MultimodalDraftGuard) and records the same persistent undo slot; undo restores
     * nutritionDays snapshot (plans/draft unaffected).
     */
    fun applyMeal(
        state: AppState,
        draftInput: MealDraft,
        today: String,
        applyKey: String,
        label: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): MealApplyResult {
        val errors = MultimodalDraftGuard.validateMealDraft(draftInput)
        if (errors.isNotEmpty()) return MealApplyResult(false, message = "餐食草稿校验失败：" + errors.first())
        if (!MultimodalDraftGuard.canWriteMeal(draftInput, userConfirmed = true)) return MealApplyResult(false, message = "餐食草稿未确认")
        if (applyKey.isNotBlank() && (state.lastAiUndo?.applyKey == applyKey || state.appliedAiKeys.contains(applyKey))) {
            return MealApplyResult(false, alreadyApplied = true, message = "该餐食变更已经应用过，无需重复应用", newState = state, undo = state.lastAiUndo)
        }
        val d = MultimodalDraftGuard.sanitizeMealDraft(draftInput)
        val day = state.nutritionDays[today] ?: DayNutrition(date = today, mode = "auto")
        val mealId = "ai_meal_${nowMs}"
        val item = MealItem(
            id = mealId, slotId = d.slotId.ifBlank { "lunch" }, name = d.name,
            kcal = d.kcal, proteinG = d.proteinG, carbG = d.carbG, fatG = d.fatG, timeMs = nowMs,
            note = "经预览确认写入（${if (label.isBlank()) "AI/插件" else label.take(30)}）"
        )
        val newDays = state.nutritionDays + (today to day.copy(meals = day.meals + item))
        val undo = AiUndoRecord(
            id = "aiundo_meal_$nowMs", label = label.ifBlank { "写入餐食：${d.name}" }.take(80), applyKey = applyKey,
            createdAtMs = nowMs, plans = state.plans, draft = state.draft,
            selectedPlanId = state.selectedPlanId, activePhase = state.activePhase,
            nutritionDays = state.nutritionDays
        )
        val finalState = state.copy(
            nutritionDays = newDays,
            lastAiUndo = undo,
            appliedAiKeys = if (applyKey.isBlank()) state.appliedAiKeys else (state.appliedAiKeys + applyKey).takeLast(200)
        )
        return MealApplyResult(true, message = "已把「${d.name}」记入今日饮食账本（可一键撤销）", newState = finalState, undo = undo, mealId = mealId)
    }

    /** Restores plans/draft/phase pointers from state.lastAiUndo and clears the undo slot. */
    fun undo(state: AppState): AppState? {
        val u = state.lastAiUndo ?: return null
        return state.copy(
            plans = u.plans, draft = u.draft,
            selectedPlanId = u.selectedPlanId, activePhase = u.activePhase,
            nutritionDays = if (u.nutritionDays != null) u.nutritionDays else state.nutritionDays,
            lastAiUndo = null,
            // explicit undo re-opens the same card for re-apply; keep other keys so stale duplicate messages stay blocked
            appliedAiKeys = state.appliedAiKeys.filterNot { it == u.applyKey }
        )
    }
}
