package com.personal.fitlog.core.plugin

import kotlinx.serialization.Serializable

/**
 * V2.15.0 (G4.1): declarative SDUI schema + action whitelist.
 * Plugins describe screens with a small closed component catalog; UI renders host widgets only.
 * Actions are a closed whitelist: navigation/toast/copy are harmless; any data-write action MUST be a preview_*
 * action that routes through FitCommandBus preview -> user confirm -> single transaction -> persistent undo.
 * Plugins can never execute code, open arbitrary URLs, or write data directly.
 */
@Serializable
data class SduiComponent(
    val type: String = "",
    val id: String = "",
    val label: String = "",
    val text: String = "",
    val value: String = "",
    val unit: String = "",
    val options: List<String> = emptyList(),
    val actionType: String = "",
    val actionLabel: String = "",
    val actionTarget: String = ""
)

@Serializable
data class SduiScreen(
    val schema: String = SduiCatalog.SCHEMA,
    val id: String = "",
    val title: String = "",
    val components: List<SduiComponent> = emptyList()
)

object SduiCatalog {
    const val SCHEMA = "fitlog.sdui/v1"
    const val MAX_COMPONENTS = 40

    val ALLOWED_COMPONENTS = setOf(
        "section", "card", "text", "metric", "progress", "input", "slider", "chips", "button", "result", "divider", "table", "quote", "calc"
    )
    /** Harmless actions. */
    val SAFE_ACTIONS = setOf("toast", "copy_text", "open_diet", "open_train", "open_plans", "open_ai_coach", "open_toolbox", "open_body", "open_market", "refresh_calc")
    /** Write-like actions are allowed ONLY as preview_* (must go through FitCommandBus confirm + undo). */
    val PREVIEW_WRITE_ACTIONS = setOf("preview_add_plans", "preview_update_plan", "preview_replace_plans", "preview_log_meal", "preview_log_body")
    val ALLOWED_ACTIONS = SAFE_ACTIONS + PREVIEW_WRITE_ACTIONS
    /** Explicitly forbidden action names even if they look like writes. */
    val FORBIDDEN_ACTIONS = setOf(
        "write_plans", "add_plans_direct", "update_plans_direct", "delete_plan", "delete_history", "clear_data",
        "write_meal_direct", "log_meal_direct", "set_key", "read_keys", "http_get", "http_post", "open_url", "exec", "js"
    )

    fun actionAllowed(actionType: String): Boolean {
        val a = actionType.trim().lowercase()
        return a in ALLOWED_ACTIONS && a !in FORBIDDEN_ACTIONS
    }

    fun isPreviewWriteAction(actionType: String): Boolean = actionType.trim().lowercase() in PREVIEW_WRITE_ACTIONS

    fun validateScreen(screen: SduiScreen): List<String> {
        val errors = mutableListOf<String>()
        if (screen.schema != SCHEMA) errors += "SDUI schema 不受支持（需要 $SCHEMA）"
        if (screen.id.isBlank() || screen.id.length > 48) errors += "SDUI 页面 id 不合法"
        if (screen.title.isBlank() || screen.title.length > 40) errors += "SDUI 标题须为 1~40 字"
        if (screen.components.isEmpty()) errors += "SDUI 页面至少需要 1 个组件"
        if (screen.components.size > MAX_COMPONENTS) errors += "SDUI 组件数量超过 $MAX_COMPONENTS 个上限"
        val ids = mutableSetOf<String>()
        screen.components.forEachIndexed { idx, c ->
            val where = "组件#$idx"
            if (c.type !in ALLOWED_COMPONENTS) errors += "${where} 类型不在白名单：${c.type}"
            if (c.id.isNotBlank() && !ids.add(c.id)) errors += "${where} id 重复：${c.id}"
            if (c.label.length > 40) errors += "${where} 标签过长"
            if (c.text.length > 500) errors += "${where} 文本过长"
            if (c.value.length > 200) errors += "${where} 数值字符串过长"
            if (c.unit.length > 16) errors += "${where} 单位过长"
            if (c.options.size > 20 || c.options.any { it.length > 40 }) errors += "${where} 选项数量或长度超限"
            if (c.actionType.isNotBlank()) {
                if (!actionAllowed(c.actionType)) errors += "${where} 动作不在白名单：${c.actionType}"
                if (c.actionLabel.isBlank() || c.actionLabel.length > 24) errors += "${where} 动作按钮文案不合法"
                if (c.actionTarget.length > 4000) errors += "${where} 动作目标过长"
                if (isPreviewWriteAction(c.actionType) && c.actionTarget.isBlank()) errors += "${where} 写入预览动作必须提供目标描述"
                // Never allow executable/script/URL payloads in targets
                val lowTarget = c.actionTarget.lowercase()
                if (lowTarget.startsWith("javascript:") || lowTarget.startsWith("http://") || lowTarget.startsWith("https://") || lowTarget.contains("<script")) {
                    errors += "${where} 动作目标不允许包含脚本或外部 URL"
                }
            } else if (c.type == "button") {
                errors += "${where} button 必须声明白名单动作"
            }
        }
        return errors
    }
}
