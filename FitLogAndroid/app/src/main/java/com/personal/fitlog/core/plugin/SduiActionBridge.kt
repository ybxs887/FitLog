package com.personal.fitlog.core.plugin

import com.personal.fitlog.core.PlanStandards
import com.personal.fitlog.core.ai.MealDraft
import com.personal.fitlog.core.ai.MultimodalDraftGuard
import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.core.coach.FitCommandBus
import com.personal.fitlog.model.AiBlock
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.WorkoutPlan
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * V2.15.0 (G4): bridge from declarative SDUI preview_* actions to the host preview-confirm-write bus.
 * - preview() NEVER mutates AppState; it only parses/validates the plugin payload and returns an AiBlock preview.
 * - confirmPlan() goes through FitCommandBus.apply (single transaction + persistent undo).
 * - confirmMeal() goes through FitCommandBus.applyMeal (validation + explicit confirmation + persistent undo).
 * - Plugins cannot call arbitrary repository methods; only whitelisted preview_* actions can reach here.
 */
object SduiActionBridge {
    @Serializable
    data class PlanPayload(
        val title: String = "",
        val why: String = "",
        val targetPlanId: String = "",
        val plans: List<PlanPayloadPlan> = emptyList()
    )

    @Serializable
    data class PlanPayloadPlan(
        val id: String = "",
        val name: String = "",
        val code: String = "A",
        val note: String = "",
        val phase: String = "CUSTOM",
        val exercises: List<PlanPayloadExercise> = emptyList()
    )

    @Serializable
    data class PlanPayloadExercise(
        val id: String = "",
        val name: String = "",
        val libId: String = "",
        val sets: Int = 3,
        val minReps: Int = 8,
        val maxReps: Int = 12,
        val weightKg: Double = 0.0,
        val stepKg: Double = 2.5,
        val restSec: Int = 90,
        val isDuration: Boolean = false,
        val isBodyweight: Boolean = false,
        val pattern: String = "push",
        val notes: String = "",
        val perSide: Boolean = false,
        val metricType: String = "",
        val targetMinutes: Int = 0,
        val targetDistanceKm: Double = 0.0
    )

    @Serializable
    data class MealPayload(
        val name: String = "",
        val kcal: Double = 0.0,
        val proteinG: Double = 0.0,
        val carbG: Double = 0.0,
        val fatG: Double = 0.0,
        val slotId: String = ""
    )

    data class Preview(
        val ok: Boolean,
        val error: String = "",
        val pluginId: String = "",
        val componentId: String = "",
        val actionType: String = "",
        val label: String = "",
        val applyKey: String = "",
        val block: AiBlock? = null,
        val change: AiCoachEngine.CoachChange? = null,
        val mealDraft: MealDraft? = null
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; isLenient = true }

    private fun actionKey(pluginId: String, comp: SduiComponent, nowMs: Long): String =
        "sdui:${pluginId.take(40)}:${comp.id.take(40)}:${comp.actionType}:${nowMs}"

    /**
     * Parse + validate a preview_* action into a host preview (no writes).
     * @param libraryIds valid FitLog action library IDs for plan exercises.
     */
    fun preview(
        component: SduiComponent,
        pluginId: String,
        state: AppState,
        libraryIds: Set<String>,
        nowMs: Long = System.currentTimeMillis()
    ): Preview {
        val action = component.actionType.trim().lowercase()
        if (!SduiCatalog.isPreviewWriteAction(action)) {
            return Preview(false, error = "不是预览写入动作：${component.actionType}（白名单只允许 preview_*）", pluginId = pluginId, componentId = component.id, actionType = action)
        }
        val screenErrors = SduiCatalog.validateScreen(SduiScreen(id = "preview", title = "preview", components = listOf(component.copy(actionTarget = component.actionTarget))))
        if (screenErrors.isNotEmpty()) {
            return Preview(false, error = screenErrors.first(), pluginId = pluginId, componentId = component.id, actionType = action)
        }
        val key = actionKey(pluginId, component, nowMs)
        return when (action) {
            "preview_add_plans", "preview_update_plan", "preview_replace_plans" -> previewPlan(component, pluginId, action, state, libraryIds, key, nowMs)
            "preview_log_meal" -> previewMeal(component, pluginId, action, key)
            else -> Preview(false, error = "不支持的预览动作：$action", pluginId = pluginId, componentId = component.id, actionType = action)
        }
    }

    private fun previewPlan(
        component: SduiComponent, pluginId: String, action: String, state: AppState,
        libraryIds: Set<String>, key: String, nowMs: Long
    ): Preview {
        val payload = runCatching { json.decodeFromString(PlanPayload.serializer(), component.actionTarget) }.getOrElse {
            return Preview(false, error = "计划预览载荷不是有效 JSON：${it.message?.take(60)}", pluginId = pluginId, componentId = component.id, actionType = action)
        }
        val title = payload.title.trim().take(30)
        val why = payload.why.trim().take(120)
        if (title.isBlank()) return Preview(false, error = "计划预览缺少标题", pluginId = pluginId, componentId = component.id, actionType = action)
        if (why.isBlank()) return Preview(false, error = "计划预览缺少理由 why", pluginId = pluginId, componentId = component.id, actionType = action)
        if (payload.plans.isEmpty() || payload.plans.size > 4) return Preview(false, error = "计划预览需包含 1~4 套课表", pluginId = pluginId, componentId = component.id, actionType = action)
        val type = when (action) {
            "preview_add_plans" -> "add_plans"
            "preview_update_plan" -> "update_plans"
            else -> "replace_plans"
        }
        if (type == "update_plans") {
            val tp = payload.targetPlanId.ifBlank { payload.plans.firstOrNull()?.id.orEmpty() }
            if (tp.isBlank() || state.plans.none { it.id == tp }) return Preview(false, error = "要修改的课表不存在：$tp", pluginId = pluginId, componentId = component.id, actionType = action)
        }
        val cleanPlans = mutableListOf<WorkoutPlan>()
        payload.plans.forEachIndexed { pi, raw ->
            if (raw.name.isBlank()) return Preview(false, error = "第 ${pi + 1} 套课表缺少名称", pluginId = pluginId, componentId = component.id, actionType = action)
            if (raw.exercises.size !in 2..16) return Preview(false, error = "第 ${pi + 1} 套课表动作数需在 2~16 个之间", pluginId = pluginId, componentId = component.id, actionType = action)
            val cleanEx = raw.exercises.mapIndexed { ei, e ->
                if (e.libId.isBlank() || e.libId !in libraryIds) return Preview(false, error = "课表动作 libId 不在动作库：${e.libId}", pluginId = pluginId, componentId = component.id, actionType = action)
                if (e.sets !in 1..20 || e.minReps !in 1..300 || e.maxReps !in 1..600 || e.restSec !in 10..600 || e.weightKg !in 0.0..500.0 || !e.weightKg.isFinite()) {
                    return Preview(false, error = "动作「${e.name}」组次/重量/休息超出安全范围", pluginId = pluginId, componentId = component.id, actionType = action)
                }
                com.personal.fitlog.model.PlanExercise(
                    id = e.id.ifBlank { "${pluginId}_${component.id}_p${pi}_e$ei" }.take(64),
                    name = e.name.trim().take(40),
                    libId = e.libId.trim(),
                    sets = e.sets, minReps = e.minReps, maxReps = maxOf(e.minReps, e.maxReps),
                    weightKg = e.weightKg, stepKg = e.stepKg.coerceIn(0.0, 50.0),
                    restSec = e.restSec, isDuration = e.isDuration, isBodyweight = e.isBodyweight,
                    pattern = if (e.pattern in setOf("push", "pull", "legs", "core", "cardio", "mobility")) e.pattern else "push",
                    notes = e.notes.take(200), perSide = e.perSide, metricType = e.metricType.take(24),
                    targetMinutes = e.targetMinutes.coerceIn(0, 600), targetDistanceKm = e.targetDistanceKm.coerceIn(0.0, 200.0)
                )
            }
            cleanPlans += WorkoutPlan(
                id = if (type == "update_plans") raw.id.ifBlank { payload.targetPlanId } else raw.id.ifBlank { "${pluginId}_${component.id}_p$pi" },
                name = PlanStandards.composeName(raw.name.trim(), title),
                phase = if (type == "update_plans") raw.phase else "CUSTOM",
                code = raw.code.trim().ifBlank { ('A' + pi).toString() }.take(8),
                note = raw.note.take(180),
                isCustom = true,
                source = "plugin:$pluginId",
                batchTitle = title,
                createdAtMs = nowMs,
                exercises = cleanEx
            )
        }
        val change = AiCoachEngine.CoachChange(
            type = type, title = title, why = why,
            plans = cleanPlans, targetPlanId = payload.targetPlanId.trim()
        )
        val lines = buildList {
            add("动作：${when (type) { "add_plans" -> "追加新课表"; "update_plans" -> "精准修改一套课表"; else -> "整体替换课表" }}（来源：$pluginId）")
            cleanPlans.forEach { pl -> add("• ${pl.name}（${pl.exercises.size} 个动作）") }
            add("理由：$why")
            add("确认前不会写入；确认后写入单事务并保留持久化「一键撤销」")
        }
        val block = AiBlock(type = AiBlock.TYPE_PLAN_DIFF, id = component.id, title = title, evidence = lines, modelLabel = "待确认 · 预览")
            .copy(actionLabel = component.actionLabel.ifBlank { "确认应用" }, actionType = "confirm_required")
        return Preview(true, pluginId = pluginId, componentId = component.id, actionType = action, label = title, applyKey = key, block = block, change = change)
    }

    private fun previewMeal(component: SduiComponent, pluginId: String, action: String, key: String): Preview {
        val payload = runCatching { json.decodeFromString(MealPayload.serializer(), component.actionTarget) }.getOrElse {
            return Preview(false, error = "餐食预览载荷不是有效 JSON：${it.message?.take(60)}", pluginId = pluginId, componentId = component.id, actionType = action)
        }
        val draft = MealDraft(
            name = payload.name, kcal = payload.kcal, proteinG = payload.proteinG, carbG = payload.carbG, fatG = payload.fatG,
            slotId = payload.slotId, source = "plugin_recorded", editable = true, confirmed = false
        )
        val errors = MultimodalDraftGuard.validateMealDraft(draft)
        if (errors.isNotEmpty()) return Preview(false, error = errors.joinToString("；"), pluginId = pluginId, componentId = component.id, actionType = action)
        val block = MultimodalDraftGuard.mealDraftBlock(draft).copy(id = component.id, modelLabel = "待确认 · 草稿 · 插件")
        return Preview(true, pluginId = pluginId, componentId = component.id, actionType = action, label = "记入餐食：${draft.name.take(20)}", applyKey = key, block = block, mealDraft = draft)
    }

    /** Confirms a plan preview via FitCommandBus single transaction + persistent undo. */
    fun confirmPlan(state: AppState, preview: Preview, nowMs: Long = System.currentTimeMillis()): FitCommandBus.ApplyResult {
        val ch = preview.change ?: return FitCommandBus.ApplyResult(false, message = "没有可应用的预览计划")
        if (!preview.ok) return FitCommandBus.ApplyResult(false, message = preview.error.ifBlank { "预览无效" })
        return FitCommandBus.apply(state, listOf(ch), applyKey = preview.applyKey, label = preview.label, nowMs = nowMs)
    }

    /** Confirms a meal preview via FitCommandBus.applyMeal; caller must pass userConfirmed=true only after an explicit confirm tap. */
    fun confirmMeal(state: AppState, preview: Preview, today: String, nowMs: Long = System.currentTimeMillis(), userConfirmed: Boolean = false): FitCommandBus.MealApplyResult {
        val draft = preview.mealDraft ?: return FitCommandBus.MealApplyResult(false, message = "没有可应用的预览餐食")
        if (!preview.ok) return FitCommandBus.MealApplyResult(false, message = preview.error.ifBlank { "预览无效" })
        if (!userConfirmed) return FitCommandBus.MealApplyResult(false, message = "需要用户确认后才能写入")
        return FitCommandBus.applyMeal(state, draft.copy(confirmed = true), today, preview.applyKey, label = preview.label, nowMs = nowMs)
    }
}
