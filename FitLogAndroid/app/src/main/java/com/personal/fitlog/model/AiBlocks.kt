package com.personal.fitlog.model

import kotlinx.serialization.Serializable

/**
 * V2.15.0 (G2.2 AI-2): declarative AI-native blocks rendered by host UI.
 * Types:
 *  - insight_card: local rule / AI insight with evidence list + model label + optional action
 *  - evidence: standalone evidence bullet list (e.g. under a coach answer)
 *  - plan_diff: preview-only plan change summary (apply MUST go through FitCommandBus confirm)
 *  - meal_draft: editable meal draft summary (write only after user confirms)
 * All fields are plain data; blocks never carry executable code or bypass the confirm/undo bus.
 */
@Serializable
data class AiBlock(
    val type: String = TYPE_INSIGHT_CARD,
    val id: String = "",
    val title: String = "",
    val body: String = "",
    val evidence: List<String> = emptyList(),
    val modelLabel: String = "本地规则 · 离线可用",
    val actionLabel: String = "",
    val actionType: String = "",
    val actionTarget: String = "",
    val meta: String = ""
) {
    companion object {
        const val TYPE_INSIGHT_CARD = "insight_card"
        const val TYPE_EVIDENCE = "evidence"
        const val TYPE_PLAN_DIFF = "plan_diff"
        const val TYPE_MEAL_DRAFT = "meal_draft"
        val ALLOWED_TYPES = setOf(TYPE_INSIGHT_CARD, TYPE_EVIDENCE, TYPE_PLAN_DIFF, TYPE_MEAL_DRAFT)

        fun insightCard(
            id: String, title: String, body: String, evidence: List<String>,
            modelLabel: String = "本地规则 · 离线可用",
            actionLabel: String = "", actionType: String = "", actionTarget: String = ""
        ) = AiBlock(
            type = TYPE_INSIGHT_CARD, id = id, title = title, body = body, evidence = evidence,
            modelLabel = modelLabel, actionLabel = actionLabel, actionType = actionType, actionTarget = actionTarget
        )

        fun evidence(items: List<String>, title: String = "依据", modelLabel: String = "本地规则 · 离线可用") =
            AiBlock(type = TYPE_EVIDENCE, title = title, evidence = items, modelLabel = modelLabel)

        fun planDiff(title: String, lines: List<String>) =
            AiBlock(type = TYPE_PLAN_DIFF, title = title, evidence = lines, modelLabel = "待确认 · 预览")

        fun mealDraft(title: String, lines: List<String>) =
            AiBlock(type = TYPE_MEAL_DRAFT, title = title, evidence = lines, modelLabel = "待确认 · 草稿")
    }
}
