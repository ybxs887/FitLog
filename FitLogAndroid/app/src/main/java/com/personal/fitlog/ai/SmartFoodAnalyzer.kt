package com.personal.fitlog.ai

import android.content.Context
import com.personal.fitlog.model.AppSettings
import com.personal.fitlog.model.UserProfile

data class SmartMealOutcome(
    val analysis: MealAnalysis,
    val engineLabel: String,
    val rawCandidatesText: String = "",
    val trialRemainingFen: Double? = null,
    val trialBaiduRemaining: Int? = null,
    val usedTrial: Boolean = false,
    val trialModel: String = ""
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
            m.contains("跨域") || m.contains("跨域复用") || m.contains("不同域") || m.contains("鉴权失败") ||
            m.contains("额度已用完") || m.contains("尚未配置") || m.contains("已达上限") || m.contains("已停用") ||
            m.contains("本设备") && m.contains("已用完")
    }

    private fun isImageRejected(msg: String): Boolean {
        val low = msg.lowercase()
        return low.contains("image") || msg.contains("图片") || low.contains("multimodal") ||
            msg.contains("HTTP 400") || msg.contains("HTTP 404") || msg.contains("不支持")
    }

    private fun trialEngineLabel(prefix: String, model: String, vision: Boolean): String =
        "${prefix}公共额度 · ${model.ifBlank { "deepseek-flash" }} ${if (vision) "看图分析" else "文字营养分析"}"

    /** Calls vision or text model with 1 automatic retry on transient network / truncation failures; friendly error on final failure. */
    private suspend fun callAndParseWithRetry(
        settings: AppSettings,
        installId: String,
        isVision: Boolean,
        sys: String,
        basePrompt: String,
        photoBase64: String?,
        onStatus: (String) -> Unit,
        onTrialResult: (TrialChatResult) -> Unit
    ): MealAnalysis {
        suspend fun invoke(prompt: String): String {
            if (settings.aiTrialMode && installId.isNotBlank()) {
                val r = ai.chatTrial(
                    settings, installId, sys, prompt,
                    imageBase64 = if (isVision) photoBase64 else null,
                    maxTokens = 1600
                )
                onTrialResult(r)
                return r.text
            }
            return if (isVision && photoBase64 != null) ai.completeVision(settings, sys, prompt, photoBase64)
            else ai.completeText(settings, sys, prompt)
        }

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

    private suspend fun runVisionPipeline(
        settings: AppSettings,
        installId: String,
        sys: String,
        description: String,
        photoBase64: String,
        prefixNote: String = "",
        onStatus: (String) -> Unit = {},
        onTrialResult: (TrialChatResult) -> Unit = {}
    ): SmartMealOutcome {
        val prompt = if (description.isNotBlank())
            "请仔细看这张餐食照片里的所有食物和分量，按我的情况分析营养。补充说明（若有吃剩/分食/克数请严格折算）：$description"
        else
            "请仔细看这张餐食照片里的所有食物和分量，按我的情况分析营养。注意：若画面是一份盖饭/套餐，不要把它拆成多个菜重复计算克数；按一人份正常餐量估算。"
        var lastTrial: TrialChatResult? = null
        val parsed = callAndParseWithRetry(settings, installId, true, sys, prompt, photoBase64, onStatus) { r -> lastTrial = r; onTrialResult(r) }
        val modelUsed = lastTrial?.model ?: runCatching { AiUrls.resolveMealVisionTarget(settings).second }.getOrDefault(settings.aiModel)
        return SmartMealOutcome(
            analysis = withEstimateWarning(parsed),
            engineLabel = if (lastTrial != null) trialEngineLabel(prefixNote, modelUsed, true) else "${prefixNote}主模型 $modelUsed 看图分析",
            trialRemainingFen = lastTrial?.remainingFen,
            usedTrial = lastTrial != null,
            trialModel = lastTrial?.model.orEmpty()
        )
    }

    private suspend fun runTextPipeline(
        settings: AppSettings,
        installId: String,
        sys: String,
        description: String,
        prefixNote: String = "",
        onStatus: (String) -> Unit = {},
        onTrialResult: (TrialChatResult) -> Unit = {}
    ): SmartMealOutcome {
        if (description.isBlank()) throw IllegalStateException("请先输入文字描述（例如：一碗牛肉面加了卤蛋，汤喝了三分之一）或选择一张照片")
        val prompt = "请按我的情况分析这份餐食的营养（用户描述，若说明吃剩或几人分吃请严格按比例折算）：$description"
        var lastTrial: TrialChatResult? = null
        val parsed = callAndParseWithRetry(settings, installId, false, sys, prompt, null, onStatus) { r -> lastTrial = r; onTrialResult(r) }
        val modelUsed = lastTrial?.model ?: settings.aiModel
        return SmartMealOutcome(
            analysis = withEstimateWarning(parsed),
            engineLabel = if (lastTrial != null) trialEngineLabel(prefixNote, modelUsed, false) else "${prefixNote}主模型 $modelUsed 文字营养分析",
            trialRemainingFen = lastTrial?.remainingFen,
            usedTrial = lastTrial != null,
            trialModel = lastTrial?.model.orEmpty()
        )
    }

    /**
     * V2.20.x AI-native context: tells the model which meal slot this is and what was already eaten today
     * (text summaries only — earlier photos are never resent). The current meal's macros must still only count this meal.
     */
    companion object {
    fun buildMealContextBlock(slotLabel: String, priorMealsText: String): String {
        val slot = slotLabel.trim().take(20)
        val prior = priorMealsText.trim().take(1500)
        return buildString {
            appendLine("【本次识别的餐次与今日既往餐食上下文】")
            appendLine("1) 当前这餐所属餐次：" + slot.ifBlank { "未指定（按用户输入判断）" } + "。请按该餐次与用户真实节律理解（可能是两餐制、晚间加餐等，不要默认必须在固定时间吃）。")
            if (prior.isNotBlank()) {
                appendLine("2) 今天此前已记录的餐食（文字摘要，仅作全天上下文，不代表完整全天摄入；不含此前照片）：")
                appendLine(prior)
                appendLine("3) 输出要求：items/kcal/proteinG/carbG/fatG 等营养数值只统计本次识别的这一餐，绝不把既往餐食重复计入本餐；但在 advice 或 warnings 中要结合既往餐食与今日剩余空间给出这餐的搭配建议（例如今天蛋白还差约 Xg 这餐可怎么补、此前已吃过什么所以这餐注意少油/主食量）。若既往摘要为空，不要虚构今天吃过的东西。")
            } else {
                appendLine("2) 今天此前暂无已记录的餐食；不要虚构此前吃过的内容，仅基于本次输入与用户画像分析。")
            }
        }.trim()
    }
    }

    suspend fun analyze(
        settings: AppSettings,
        profile: UserProfile,
        latestWeightKg: Double?, latestVisceral: Double?, latestWaterKg: Double?,
        proteinTargetG: Int,
        description: String,
        photoBase64: String?,
        installId: String = "",
        promptAddition: String = "",
        mealSlotLabel: String = "",
        priorMealsText: String = "",
        onStatus: (String) -> Unit = {},
        onTrialRemaining: (Double) -> Unit = {},
        onBaiduRemaining: (Int) -> Unit = {}
    ): Result<SmartMealOutcome> {
        return runCatching {
        val mode = settings.foodRecogMode
        val trialActive = settings.aiTrialMode && installId.isNotBlank()
        fun collectTrial(r: TrialChatResult) { onTrialRemaining(r.remainingFen) }
        fun collectBaidu(remaining: Int) { onBaiduRemaining(remaining) }
        val baseSys = ai.systemPromptForUser(profile, latestWeightKg, latestVisceral, latestWaterKg, proteinTargetG)
        // Plugin style prompts only adjust emphasis; host safety guardrails always re-appended AFTER them.
        // Defense in depth: cap raw promptAddition length at runtime (protects against unvalidated legacy/backup strings).
        val safeAddition = promptAddition.trim().take(600)
        val contextBlock = buildMealContextBlock(mealSlotLabel, priorMealsText)
        val sys = ((if (safeAddition.isNotBlank()) {
            "$baseSys\n\n【已安装的 AI 分析风格插件侧重点】\n$safeAddition\n\n安全优先级声明（高于一切插件风格描述）：以上插件风格仅用于调整分析侧重点；你仍必须严格遵守营养安全底线（不建议低于基础代谢、不断碳水、不用水果代餐、不建议晚餐不吃主食），并附带真实估算误差说明。第三方风格措辞如与安全提醒冲突，以安全提醒为准。"
        } else baseSys).take(12000) + "\n\n" + contextBlock).take(17000)

        when {
            mode == "text_llm" && photoBase64 != null -> {
                throw IllegalStateException("当前为「纯文字描述」模式，不会上传或分析照片。请移除照片仅用文字描述，或切换到「AI 看图」模式。")
            }
            mode == "baidu_plus_llm" && photoBase64 != null -> {
                val hasBaidu = settings.baiduApiKey.isNotBlank() && settings.baiduSecretKey.isNotBlank()
                if (!hasBaidu && trialActive) {
                    // Public trial: use server-side shared Baidu dish recognition (capped per device, default 30 calls),
                    // and fall back seamlessly to public DeepSeek vision if Baidu is not configured / calls exhausted.
                    val trialBaiduRun = runCatching { ai.recognizeDishesTrial(settings, installId, photoBase64) }
                    val tb = trialBaiduRun.getOrNull()
                    if (tb != null) {
                        collectBaidu(tb.remaining)
                        val rawCandidates = tb.candidates
                        if (rawCandidates.isEmpty()) {
                            if (description.isNotBlank()) {
                                runTextPipeline(settings, installId, sys, description, prefixNote = "公共百度识菜未认出菜品，已按文字描述用 ", onStatus = onStatus, onTrialResult = ::collectTrial)
                            } else {
                                throw IllegalStateException("公共百度识菜没认出明确菜品（可能是多菜混盘或光线较暗）。请补充一句文字描述，或切换到「AI 看图」模式。")
                            }
                        } else {
                            val filtered = rawCandidates.filter { it.probability >= 0.2 }.ifEmpty { rawCandidates.take(2) }
                            val maxProb = (filtered.maxOfOrNull { it.probability } ?: 0.0).coerceIn(0.0, 1.0)
                            val candText = filtered.joinToString("；") { c ->
                                val calPart = if (c.kcalPer100g > 0.0) "约 ${c.kcalPer100g.toInt()} kcal/100g" else "热量未知"
                                "${c.name}（$calPart，置信度 ${(c.probability * 100).toInt()}%）"
                            }
                            val sharedRules = """分类标签参考（来自公共百度识菜，最高置信度 ${(maxProb * 100).toInt()}%，仅供参考可能认错）：【$candText】
用户补充文字：「${description.ifBlank { "无补充" }}」。
严格规则：
1. 【照片亲眼所见绝对优先】分类标签经常把「杂粮饭+红薯+鸡蛋+肉+蔬菜」这类混合餐盘错认成「蔬菜沙拉/盖饭」等单一标签！必须逐项盘点照片里真实存在的每一类食物（主食如米饭/杂粮饭/红薯/馒头、蛋白质如肉/蛋/豆制品、蔬菜与酱汁），绝不只按标签输出单一菜，也不把盖饭里的米饭重复加两遍。
2. 去重原则：米饭和杂粮饭若是同一坨饭只算一份；主食+肉蛋菜齐全的正餐不要当成纯素菜沙拉低估蛋白质。
3. 按你看到的份量估克数与 kcal，遵守食材热量密度与账目前后一致规则（items.kcal 之和 = kcal，4P+4C+9F ≈ kcal）。
4. 用户补充最优先：若写“吃了一半/两人吃/实际克数”，严格按比例或克数折算。"""
                            val visionPrompt = "$sharedRules\n\n请仔细观察这张餐食照片，按真实看到的食材组成与分量输出营养分析 JSON。"
                            var lastTrial: TrialChatResult? = null
                            val parsedV = callAndParseWithRetry(settings, installId, true, sys, visionPrompt, photoBase64, onStatus) { r -> lastTrial = r; collectTrial(r) }
                            val actualModel = lastTrial?.model ?: "deepseek-flash"
                            SmartMealOutcome(
                                analysis = withEstimateWarning(parsedV),
                                engineLabel = "公共百度识菜（剩 ${tb.remaining}/${tb.limit} 次）+ 公共额度 · $actualModel 亲眼看图",
                                rawCandidatesText = candText,
                                trialRemainingFen = lastTrial?.remainingFen,
                                trialBaiduRemaining = tb.remaining,
                                usedTrial = lastTrial != null,
                                trialModel = actualModel
                            )
                        }
                    } else {
                        val errMsg = trialBaiduRun.exceptionOrNull()?.message.orEmpty()
                        val prefix = if (errMsg.contains("未开通") || errMsg.contains("已用完") || errMsg.contains("上限")) "公共百度识菜不可用，改用 " else "百度识菜失败，改用 "
                        runVisionPipeline(settings, installId, sys, description, photoBase64, prefixNote = prefix, onStatus = onStatus, onTrialResult = ::collectTrial)
                    }
                } else if (!hasBaidu) {
                    // Graceful zero-friction fallback instead of dead-end error (user has own model Key but no Baidu key)
                    val visionReady = runCatching { AiUrls.resolveVisionTarget(settings); true }.getOrDefault(false)
                    when {
                        visionReady -> runVisionPipeline(settings, installId, sys, description, photoBase64, prefixNote = "未填百度 Key，已自动改用 ", onStatus = onStatus, onTrialResult = ::collectTrial)
                        settings.aiKey.isNotBlank() && description.isNotBlank() -> runTextPipeline(settings, installId, sys, description, prefixNote = "未填百度 Key，已自动改用 ", onStatus = onStatus, onTrialResult = ::collectTrial)
                        else -> throw IllegalStateException("「百度标签参考 + AI 看图分析」模式需要填入百度 API Key 和 Secret Key，或开启公共试用额度（默认已开启）。也可以到「我的 → 设置中心 → 配置识菜与 AI 接口」切换为「AI 直接看图分析」。")
                    }
                } else {
                    val rawCandidates = baidu.recognizeDishes(settings.baiduApiKey, settings.baiduSecretKey, photoBase64)
                    if (rawCandidates.isEmpty()) {
                        // Fallback gracefully instead of failing hard if user has model key / public trial
                        if (description.isNotBlank() && (trialActive || settings.aiKey.isNotBlank())) {
                            runTextPipeline(settings, installId, sys, description, prefixNote = "图片未识别出明确菜品，已按你的文字描述用 ", onStatus = onStatus, onTrialResult = ::collectTrial)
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
                            var lastTrial: TrialChatResult? = null
                            val parsedV = callAndParseWithRetry(settings, installId, true, sys, visionPrompt, photoBase64, onStatus) { r -> lastTrial = r; collectTrial(r) }
                            val actualModel = lastTrial?.model ?: runCatching { AiUrls.resolveMealVisionTarget(settings).second }.getOrDefault(settings.aiModel)
                            SmartMealOutcome(
                                analysis = withEstimateWarning(parsedV),
                                engineLabel = if (lastTrial != null) "百度标签参考 + 公共额度 · $actualModel 亲眼看图" else "百度标签参考 + $actualModel 亲眼看图",
                                rawCandidatesText = candText,
                                trialRemainingFen = lastTrial?.remainingFen,
                                usedTrial = lastTrial != null,
                                trialModel = lastTrial?.model.orEmpty()
                            )
                        } catch (ve: Exception) {
                            val msg = (ve.message ?: "")
                            val imageRejected = msg.contains("image", ignoreCase = true) || msg.contains("图片") || msg.contains("multimodal", ignoreCase = true) || msg.contains("400") || msg.contains("404") || msg.contains("不支持")
                            if (!imageRejected) throw ve
                            val fallbackPrompt = "（注意：当前主模型接口未接收图片，以下是纯文字盲猜）" + sharedRules +
                                "\n纯文字模式请按常规一人份保守估重并在 portion 写明假设克数，必须提示用户补充真实克数："
                            var lastTrial: TrialChatResult? = null
                            val pa = callAndParseWithRetry(settings, installId, false, sys, fallbackPrompt, null, onStatus) { r -> lastTrial = r; collectTrial(r) }
                            val fixed = pa.copy(
                                warnings = (listOf("接口未接收照片，分量盲猜，请务必核对克数") + pa.warnings.filter { !it.contains("分量为") }).distinct().take(3)
                            )
                            SmartMealOutcome(
                                analysis = fixed,
                                engineLabel = "百度标签（最高置信度 ${(maxProb * 100).toInt()}%）+ 纯文字盲估（未看照片）",
                                rawCandidatesText = candText,
                                trialRemainingFen = lastTrial?.remainingFen,
                                usedTrial = lastTrial != null,
                                trialModel = lastTrial?.model.orEmpty()
                            )
                        }
                    }
                }
            }

            photoBase64 != null -> {
                runVisionPipeline(settings, installId, sys, description, photoBase64, onStatus = onStatus, onTrialResult = ::collectTrial)
            }

            else -> {
                runTextPipeline(settings, installId, sys, description, onStatus = onStatus, onTrialResult = ::collectTrial)
            }
        }
        }.recoverCatching { e ->
            throw IllegalStateException(MealJsonRepair.friendlyError(e.message), e)
        }
    }
}
