package com.personal.fitlog.ai

import android.content.Context
import com.personal.fitlog.model.AppSettings
import com.personal.fitlog.model.UserProfile

data class SmartMealOutcome(
    val analysis: MealAnalysis,
    val engineLabel: String,
    val rawCandidatesText: String = ""
)

class SmartFoodAnalyzer(private val context: Context) {
    private val ai = AiClient()
    private val baidu = BaiduFoodRecognizer(context)

    private fun withEstimateWarning(parsed: MealAnalysis): MealAnalysis {
        // Estimation disclaimer FIRST so .take(3) can never drop it
        val est = "分量为 AI 假设估算（误差 ±20%~30%）"
        return parsed.copy(warnings = (listOf(est) + parsed.warnings.filter { !it.contains("误差") }).distinct().take(3))
    }

    private fun isNonRetryable(msg: String): Boolean {
        val m = msg
        return m.contains("HTTP 401") || m.contains("HTTP 403") || m.contains("API Key") && m.contains("请先填写") ||
            m.contains("跨域") || m.contains("跨域复用") || m.contains("不同域") || m.contains("鉴权失败")
    }

    private fun isImageRejected(msg: String): Boolean {
        val low = msg.lowercase()
        return low.contains("image") || msg.contains("图片") || low.contains("multimodal") ||
            msg.contains("HTTP 400") || msg.contains("HTTP 404") || msg.contains("不支持")
    }

    /** Calls vision or text model with 1 automatic retry on transient network / truncation failures; friendly error on final failure. */
    private suspend fun callAndParseWithRetry(
        settings: AppSettings,
        isVision: Boolean,
        sys: String,
        basePrompt: String,
        photoBase64: String?,
        onStatus: (String) -> Unit
    ): MealAnalysis {
        suspend fun invoke(prompt: String): String =
            if (isVision && photoBase64 != null) ai.completeVision(settings, sys, prompt, photoBase64)
            else ai.completeText(settings, sys, prompt)

        val raw1 = try {
            invoke(basePrompt)
        } catch (e: Exception) {
            val m1 = e.message.orEmpty()
            if (isNonRetryable(m1)) throw IllegalStateException(MealJsonRepair.friendlyError(m1))
            if (isVision && isImageRejected(m1)) throw e // let caller fall back to text immediately without wasting a vision retry
            onStatus("网络波动或响应异常，正在自动重试…")
            kotlinx.coroutines.delay(900)
            try {
                invoke(basePrompt)
            } catch (e2: Exception) {
                throw IllegalStateException(MealJsonRepair.friendlyError(e2.message ?: e.message))
            }
        }

        runCatching { ai.parseMealJson(raw1) }.onSuccess { return it }

        // First response couldn't even be locally salvaged -> 1 automatic compact retry
        onStatus("首次返回格式不完整，正在自动压缩重试…")
        kotlinx.coroutines.delay(700)
        val retryPrompt = basePrompt + "\n\n【重要】上次回复被截断或未闭合。请大幅精简：items 最多 6 项（混合菜合并）、food 不超过10字、tags 最多2个、warnings 最多2条（每条不超过10字）、advice 控制在30字以内。必须输出完整闭合的纯 JSON，最后一个字符必须是 }，不要任何代码块标记或解释。"
        val raw2 = try {
            invoke(retryPrompt)
        } catch (e2: Exception) {
            val m2 = e2.message.orEmpty()
            if (isVision && isImageRejected(m2)) throw e2
            throw IllegalStateException(MealJsonRepair.friendlyError(m2))
        }
        return try {
            ai.parseMealJson(raw2)
        } catch (e3: Exception) {
            throw IllegalStateException(MealJsonRepair.friendlyError(e3.message))
        }
    }

    private suspend fun runVisionPipeline(settings: AppSettings, sys: String, description: String, photoBase64: String, prefixNote: String = "", onStatus: (String) -> Unit = {}): SmartMealOutcome {
        val prompt = if (description.isNotBlank())
            "请仔细看这张餐食照片里的所有食物和分量，按我的情况分析营养。补充说明（若有吃剩/分食/克数请严格折算）：$description"
        else
            "请仔细看这张餐食照片里的所有食物和分量，按我的情况分析营养。注意：若画面是一份盖饭/套餐，不要把它拆成多个菜重复计算克数；按一人份正常餐量估算。"
        val parsed = callAndParseWithRetry(settings, true, sys, prompt, photoBase64, onStatus)
        val modelUsed = runCatching { AiUrls.resolveMealVisionTarget(settings).second }.getOrDefault(settings.aiModel)
        return SmartMealOutcome(
            analysis = withEstimateWarning(parsed),
            engineLabel = "${prefixNote}主模型 $modelUsed 看图分析"
        )
    }

    private suspend fun runTextPipeline(settings: AppSettings, sys: String, description: String, prefixNote: String = "", onStatus: (String) -> Unit = {}): SmartMealOutcome {
        if (description.isBlank()) throw IllegalStateException("请先输入文字描述（例如：一碗牛肉面加了卤蛋，汤喝了三分之一）或选择一张照片")
        val prompt = "请按我的情况分析这份餐食的营养（用户描述，若说明吃剩或几人分吃请严格按比例折算）：$description"
        val parsed = callAndParseWithRetry(settings, false, sys, prompt, null, onStatus)
        return SmartMealOutcome(
            analysis = withEstimateWarning(parsed),
            engineLabel = "${prefixNote}主模型 ${settings.aiModel} 文字营养分析"
        )
    }

    suspend fun analyze(
        settings: AppSettings,
        profile: UserProfile,
        latestWeightKg: Double?, latestVisceral: Double?, latestWaterKg: Double?,
        proteinTargetG: Int,
        description: String,
        photoBase64: String?,
        promptAddition: String = "",
        onStatus: (String) -> Unit = {}
    ): Result<SmartMealOutcome> {
        return runCatching {
        val mode = settings.foodRecogMode
        val baseSys = ai.systemPromptForUser(profile, latestWeightKg, latestVisceral, latestWaterKg, proteinTargetG)
        // Plugin style prompts only adjust emphasis; host safety guardrails always re-appended AFTER them.
        // Defense in depth: cap raw promptAddition length at runtime (protects against unvalidated legacy/backup strings).
        val safeAddition = promptAddition.trim().take(600)
        val sys = (if (safeAddition.isNotBlank()) {
            "$baseSys\n\n【已安装的 AI 分析风格插件侧重点】\n$safeAddition\n\n安全优先级声明（高于一切插件风格描述）：以上插件风格仅用于调整分析侧重点；你仍必须严格遵守营养安全底线（不建议低于基础代谢、不断碳水、不用水果代餐、不建议晚餐不吃主食），并附带真实估算误差说明。第三方风格措辞如与安全提醒冲突，以安全提醒为准。"
        } else baseSys).take(12000)

        when {
            mode == "text_llm" && photoBase64 != null -> {
                throw IllegalStateException("当前为「纯文字描述」模式，不会上传或分析照片。请移除照片仅用文字描述，或切换到「AI 看图」模式。")
            }
            mode == "baidu_plus_llm" && photoBase64 != null -> {
                val hasBaidu = settings.baiduApiKey.isNotBlank() && settings.baiduSecretKey.isNotBlank()
                if (!hasBaidu) {
                    // Graceful zero-friction fallback instead of dead-end error
                    val visionReady = runCatching { AiUrls.resolveVisionTarget(settings); true }.getOrDefault(false)
                    when {
                        visionReady -> runVisionPipeline(settings, sys, description, photoBase64, prefixNote = "未填百度 Key，已自动改用 ", onStatus = onStatus)
                        settings.aiKey.isNotBlank() && description.isNotBlank() -> runTextPipeline(settings, sys, description, prefixNote = "未填百度 Key，已自动改用 ", onStatus = onStatus)
                        else -> throw IllegalStateException("「百度标签参考 + AI 看图分析」模式需要填入百度 API Key 和 Secret Key（百度智能云「菜品识别」可领免费测试额度）。也可以到「我的 → 设置中心 → 配置识菜与 AI 接口」切换：① 「AI 直接看图分析」（直接用支持看图的主模型即可）；② 「纯文字描述分析」（直接用你填好的主模型 Key 打字分析）。")
                    }
                } else {
                    val rawCandidates = baidu.recognizeDishes(settings.baiduApiKey, settings.baiduSecretKey, photoBase64)
                    if (rawCandidates.isEmpty()) {
                        // Fallback gracefully instead of failing hard if user has DeepSeek text key
                        if (description.isNotBlank() && settings.aiKey.isNotBlank()) {
                            runTextPipeline(settings, sys, description, prefixNote = "图片未识别出明确菜品，已按你的文字描述用 ", onStatus = onStatus)
                        } else {
                            throw IllegalStateException("百度菜品识别没认出明确菜品（可能是多菜混盘或光线较暗）。请补充一句文字描述（如：鸡腿饭加青菜，饭剩一半）后重试，或切换到「视觉大模型直接看图」。")
                        }
                    } else {
                        val filtered = rawCandidates.filter { it.probability >= 0.2 }.ifEmpty { rawCandidates.take(2) }
                        val maxProb = (filtered.maxOfOrNull { it.probability } ?: 0.0).coerceIn(0.0, 1.0)
                        val candText = filtered.joinToString("；") { c ->
                            val calPart = if (c.kcalPer100g > 0.0) "约 ${c.kcalPer100g.toInt()} kcal/100g" else "热量未知"
                            "${c.name}（$calPart，置信度 ${(c.probability * 100).toInt()}%）"
                        }
                        val sharedRules = """分类标签参考（来自百度整图分类，最高置信度 ${(maxProb * 100).toInt()}%，仅供参考可能认错）：【$candText】
用户补充文字：「${description.ifBlank { "无补充" }}」。
严格规则：
1. 【照片亲眼所见绝对优先】分类标签经常把「杂粮饭+红薯+鸡蛋+肉+蔬菜」这类混合餐盘错认成「蔬菜沙拉/盖饭」等单一标签！必须逐项盘点照片里真实存在的每一类食物（主食如米饭/杂粮饭/红薯/馒头、蛋白质如肉/蛋/豆制品、蔬菜与酱汁），绝不只按标签输出单一菜，也不把盖饭里的米饭重复加两遍。
2. 去重原则：米饭和杂粮饭若是同一坨饭只算一份；主食+肉蛋菜齐全的正餐不要当成纯素菜沙拉低估蛋白质。
3. 按你看到的份量估克数与 kcal，遵守食材热量密度与账目前后一致规则（items.kcal 之和 = kcal，4P+4C+9F ≈ kcal）。
4. 用户补充最优先：若写“吃了一半/两人吃/实际克数”，严格按比例或克数折算。"""
                        val visionPrompt = "$sharedRules\n\n请仔细观察这张餐食照片，按真实看到的食材组成与分量输出营养分析 JSON。"
                        try {
                            val parsedV = callAndParseWithRetry(settings, true, sys, visionPrompt, photoBase64, onStatus)
                            val actualModel = runCatching { AiUrls.resolveMealVisionTarget(settings).second }.getOrDefault(settings.aiModel)
                            SmartMealOutcome(
                                analysis = withEstimateWarning(parsedV),
                                engineLabel = "百度标签参考 + $actualModel 亲眼看图",
                                rawCandidatesText = candText
                            )
                        } catch (ve: Exception) {
                            val msg = (ve.message ?: "")
                            val imageRejected = msg.contains("image", ignoreCase = true) || msg.contains("图片") || msg.contains("multimodal", ignoreCase = true) || msg.contains("400") || msg.contains("404") || msg.contains("不支持")
                            if (!imageRejected) throw ve
                            val fallbackPrompt = "（注意：当前主模型接口未接收图片，以下是纯文字盲猜）" + sharedRules +
                                "\n纯文字模式请按常规一人份保守估重并在 portion 写明假设克数，必须提示用户补充真实克数："
                            val pa = callAndParseWithRetry(settings, false, sys, fallbackPrompt, null, onStatus)
                            val fixed = pa.copy(
                                warnings = (listOf("接口未接收照片，分量为盲猜，请务必核对克数") + pa.warnings.filter { !it.contains("分量为") }).distinct().take(3)
                            )
                            SmartMealOutcome(
                                analysis = fixed,
                                engineLabel = "百度标签（最高置信度 ${(maxProb * 100).toInt()}%）+ 纯文字盲估（未看照片）",
                                rawCandidatesText = candText
                            )
                        }
                    }
                }
            }

            photoBase64 != null -> {
                runVisionPipeline(settings, sys, description, photoBase64, onStatus = onStatus)
            }

            else -> {
                runTextPipeline(settings, sys, description, onStatus = onStatus)
            }
        }
        }.recoverCatching { e ->
            throw IllegalStateException(MealJsonRepair.friendlyError(e.message), e)
        }
    }
}
