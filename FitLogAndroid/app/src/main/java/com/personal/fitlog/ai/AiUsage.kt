package com.personal.fitlog.ai

/**
 * V2.14.0: local-only usage metering for user-provided OpenAI-compatible API keys.
 * Public trial shows remaining ¥ from the author gateway; own keys have no central account, so FitLog reads the
 * `usage` object returned by the provider, accumulates tokens locally, and estimates cost using user-set unit prices.
 * Actual billing always follows the provider's own dashboard.
 */
data class AiUsageEvent(
    val model: String,
    val promptTokens: Long,
    val completionTokens: Long,
    val hasUsage: Boolean,
    val atMs: Long
)

object AiUsageBus {
    /** Registered by FitApplication to persist events into AppSettings. Never uploads anything. */
    @Volatile var onUsage: ((AiUsageEvent) -> Unit)? = null

    fun report(event: AiUsageEvent) {
        runCatching { onUsage?.invoke(event) }
    }
}

data class DeepSeekBalance(
    val available: Boolean,
    val totalYuan: Double,
    val currency: String = "CNY",
    val grantedYuan: Double = 0.0,
    val toppedUpYuan: Double = 0.0
)

object AiUsageMath {
    fun hasPricing(inputYuanPerM: Double, outputYuanPerM: Double): Boolean =
        inputYuanPerM > 0.0 || outputYuanPerM > 0.0

    /** Unit prices are CNY (yuan) per 1,000,000 tokens, matching most Chinese provider price pages. */
    fun costYuan(promptTokens: Long, completionTokens: Long, inputYuanPerM: Double, outputYuanPerM: Double): Double {
        if (!hasPricing(inputYuanPerM, outputYuanPerM)) return 0.0
        return promptTokens.coerceAtLeast(0) / 1_000_000.0 * inputYuanPerM.coerceAtLeast(0.0) +
            completionTokens.coerceAtLeast(0) / 1_000_000.0 * outputYuanPerM.coerceAtLeast(0.0)
    }

    fun formatYuan(yuan: Double): String {
        val v = if (yuan.isFinite()) yuan.coerceAtLeast(0.0) else 0.0
        return if (v >= 1.0) String.format(java.util.Locale.US, "%.2f", v)
        else String.format(java.util.Locale.US, "%.4f", v)
    }

    fun formatTokens(tokens: Long): String {
        val n = tokens.coerceAtLeast(0)
        return when {
            n >= 1_000_000 -> String.format(java.util.Locale.US, "%.2fM", n / 1_000_000.0)
            n >= 1_000 -> String.format(java.util.Locale.US, "%.1fk", n / 1_000.0)
            else -> n.toString()
        }
    }

    /** Short summary for headers/settings rows. */
    fun shortSummary(settings: com.personal.fitlog.model.AppSettings): String {
        if (settings.aiUsageCalls <= 0) return "暂无用量记录"
        return if (hasPricing(settings.aiPriceInputYuanPerM, settings.aiPriceOutputYuanPerM)) {
            val cost = costYuan(settings.aiUsagePromptTokens, settings.aiUsageCompletionTokens, settings.aiPriceInputYuanPerM, settings.aiPriceOutputYuanPerM)
            "预估已用 ¥${formatYuan(cost)}"
        } else {
            "${formatTokens(settings.aiUsagePromptTokens + settings.aiUsageCompletionTokens)} tokens"
        }
    }
}
