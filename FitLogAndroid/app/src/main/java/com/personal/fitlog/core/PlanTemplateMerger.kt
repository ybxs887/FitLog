package com.personal.fitlog.core

import com.personal.fitlog.model.DraftExercise
import com.personal.fitlog.model.PlanExercise

/**
 * 将训练草稿中临时加入的动作安全合并回训练日模板。
 *
 * 规则：
 * 1. 优先用非空 libId 匹配；自建动作/旧数据没有 libId 时，用规范化动作名匹配。
 * 2. 已存在于模板的动作绝不重复追加，也不覆盖模板里的组次/重量。
 * 3. 仅追加模板中缺失的动作；草稿里的当前重量只作为新动作的初始参考。
 */
object PlanTemplateMerger {

    fun normalizeName(name: String): String =
        name.trim().lowercase()
            .replace(Regex("[\\s\u3000]+"), "")
            .replace(Regex("[·•,，。.;；:：!！?？()（）\\[\\]【】\"'“”‘’_-]"), "")

    fun identityKey(libId: String, name: String): String {
        val id = libId.trim()
        return if (id.isNotEmpty()) "lib:$id" else "name:${normalizeName(name)}"
    }

    fun sameExercise(libIdA: String, nameA: String, libIdB: String, nameB: String): Boolean =
        identityKey(libIdA, nameA) == identityKey(libIdB, nameB)

    /** 返回草稿中尚未存在于模板的动作（同时对草稿内部重复动作去重）。 */
    fun missingDraftExercises(
        templateExercises: List<PlanExercise>,
        draftExercises: List<DraftExercise>
    ): List<DraftExercise> {
        val existingKeys = templateExercises
            .map { identityKey(it.libId, it.name) }
            .toMutableSet()
        val draftSeen = mutableSetOf<String>()
        return draftExercises.filter { de ->
            val key = identityKey(de.libId, de.name)
            key !in existingKeys && draftSeen.add(key)
        }
    }

    fun draftToPlanExercise(
        draft: DraftExercise,
        index: Int,
        nowEpochMs: Long = System.currentTimeMillis()
    ): PlanExercise {
        val firstWorkingKg = draft.sets
            .firstOrNull { !it.warmup && it.kg > 0.0 }?.kg
            ?: draft.sets.firstOrNull { it.kg > 0.0 }?.kg
            ?: 0.0
        val baseId = draft.planExId.trim().ifBlank { "pe_sync_${nowEpochMs}_$index" }
        return PlanExercise(
            id = baseId,
            name = draft.name.trim(),
            libId = draft.libId,
            sets = draft.targetSets.coerceAtLeast(1),
            minReps = draft.minReps.coerceAtLeast(1),
            maxReps = draft.maxReps.coerceAtLeast(draft.minReps.coerceAtLeast(1)),
            weightKg = firstWorkingKg,
            stepKg = draft.stepKg.takeIf { it > 0.0 } ?: 2.5,
            restSec = draft.restSec.coerceAtLeast(15),
            isDuration = draft.isDuration,
            isBodyweight = draft.isBodyweight || firstWorkingKg <= 0.0,
            pattern = draft.pattern,
            notes = draft.notes,
            perSide = draft.perSide,
            metricType = draft.metricType,
            targetMinutes = draft.targetMinutes,
            targetDistanceKm = draft.targetDistanceKm
        )
    }

    /** 合并草稿缺失动作，返回新的模板动作列表；无缺失时返回原列表引用。 */
    fun mergeDraftExercises(
        templateExercises: List<PlanExercise>,
        draftExercises: List<DraftExercise>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): List<PlanExercise> {
        val missing = missingDraftExercises(templateExercises, draftExercises)
        if (missing.isEmpty()) return templateExercises

        val usedIds = templateExercises.mapTo(mutableSetOf()) { it.id }
        val additions = missing.mapIndexed { index, draft ->
            var pe = draftToPlanExercise(draft, index, nowEpochMs)
            if (pe.id.isBlank() || pe.id in usedIds) {
                pe = pe.copy(id = "pe_sync_${nowEpochMs}_$index")
            }
            var suffix = 1
            while (pe.id in usedIds) {
                pe = pe.copy(id = "pe_sync_${nowEpochMs}_${index}_$suffix")
                suffix++
            }
            usedIds.add(pe.id)
            pe
        }
        return templateExercises + additions
    }

    /** 合并单个待加入动作；同 libId/名称已存在时不追加。 */
    fun mergePlanExercise(
        templateExercises: List<PlanExercise>,
        addition: PlanExercise,
        nowEpochMs: Long = System.currentTimeMillis()
    ): List<PlanExercise> {
        if (templateExercises.any { sameExercise(it.libId, it.name, addition.libId, addition.name) }) {
            return templateExercises
        }
        val usedIds = templateExercises.mapTo(mutableSetOf()) { it.id }
        var pe = addition
        if (pe.id.isBlank() || pe.id in usedIds) {
            pe = pe.copy(id = "pe_sync_${nowEpochMs}")
        }
        var suffix = 1
        while (pe.id in usedIds) {
            pe = pe.copy(id = "pe_sync_${nowEpochMs}_$suffix")
            suffix++
        }
        return templateExercises + pe
    }
}
