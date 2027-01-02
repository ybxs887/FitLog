package com.personal.fitlog.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.personal.fitlog.model.AppSettings
import com.personal.fitlog.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

data class AiMealResult(
    val name: String,
    val kcal: Double,
    val proteinG: Double,
    val carbG: Double,
    val fatG: Double
)

data class FoodItemEstimate(val food: String, val portion: String, val kcal: Int)

data class MealAnalysis(
    val name: String,
    val kcal: Double,
    val proteinG: Double,
    val carbG: Double,
    val fatG: Double,
    val score: Int,
    val items: List<FoodItemEstimate>,
    val tags: List<String>,
    val warnings: List<String>,
    val advice: String
)

data class TrialChatResult(
    val text: String,
    val remainingFen: Double,
    val model: String = "deepseek-flash",
    val budgetFen: Double = 0.5
)

data class TrialStatusResult(
    val remainingFen: Double,
    val requests: Int = 0,
    val configured: Boolean = true,
    val baiduConfigured: Boolean = false,
    val baiduRemaining: Int = -1,
    val baiduLimit: Int = 30
)

data class BaiduTrialResult(
    val candidates: List<DishCandidate>,
    val used: Int,
    val limit: Int,
    val remaining: Int
)

class TrialGatewayException(val code: String, message: String) : Exception(message)

data class VisionPreset(
    val label: String,
    val url: String,
    val model: String,
    val tip: String
)

object AiUrls {
    val VISION_PRESETS = listOf(
        VisionPreset(
            "智谱免费视觉 GLM-4V-Flash",
            "https://open.bigmodel.cn/api/paas/v4/chat/completions",
            "glm-4v-flash",
            "官方免费视觉模型！去 bigmodel.cn 注册领取 API Key 填入下方「视觉专用 Key」，拍照识菜 0 费用。"
        ),
        VisionPreset(
            "阿里百炼 Qwen-VL",
            "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
            "qwen-vl-plus",
            "阿里百炼平台（dashscope.console.aliyun.com）获取 Key，中餐识别最接地气，新用户有免费额度。"
        ),
        VisionPreset(
            "硅基流动开源 Qwen2.5-VL",
            "https://api.siliconflow.cn/v1/chat/completions",
            "Qwen/Qwen2.5-VL-7B-Instruct",
            "硅基流动（siliconflow.cn）托管的开源视觉模型，7B 小参数版免费使用。"
        ),
        VisionPreset(
            "Google Gemini 免费档",
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            "gemini-2.5-flash",
            "去 Google AI Studio (aistudio.google.com/apikey) 免费领 Key，Flash 模型有每日免费额度（需手机能连接 Google 网络）。"
        ),
        VisionPreset(
            "OpenAI gpt-4o-mini",
            "https://api.openai.com/v1/chat/completions",
            "gpt-4o-mini",
            "海外网络环境可用，视觉理解能力强（需能访问 api.openai.com）。"
        )
    )

    /** Cross-domain key-leak guard: never send main aiKey to a different host unless it is the exact same host. */
    fun resolveVisionTarget(settings: AppSettings): Triple<String, String, String> {
        val mainFull = normalizeChatUrl(settings.aiUrl)
        val rawVUrl = settings.aiVisionUrl.ifBlank { settings.aiUrl }
        val vFull = normalizeChatUrl(rawVUrl)
        val mainUri = runCatching { java.net.URI(mainFull) }.getOrNull()
        val vUri = runCatching { java.net.URI(vFull) }.getOrNull()
        val mainHost = mainUri?.host.orEmpty()
        val vHost = vUri?.host.orEmpty()
        fun effPort(u: java.net.URI?): Int {
            if (u == null) return -1
            if (u.port != -1) return u.port
            return if (u.scheme.equals("https", ignoreCase = true)) 443 else 80
        }
        val sameHost = mainHost.isNotBlank() && mainHost.equals(vHost, ignoreCase = true) &&
            mainUri?.scheme.equals(vUri?.scheme, ignoreCase = true) && effPort(mainUri) == effPort(vUri)
        val vKey = settings.aiVisionKey.ifBlank { if (sameHost) settings.aiKey else "" }
        val vModel = settings.aiVisionModel.ifBlank { if (sameHost) settings.aiModel else "glm-4v-flash" }
        if (vKey.isBlank()) {
            throw IllegalStateException("视觉接口（$vHost）与文字模型接口（$mainHost）不同域，为保护你的密钥安全，不会把文字模型 Key 发送到第三方域名。请在「我的 → 设置中心 → 配置识菜与 AI 接口」单独填入该平台 Key（例如智谱免费 glm-4v-flash 的 Key）。")
        }
        return Triple(vFull, vModel, vKey)
    }

    /** Meal-photo vision target honoring visionChannel ("main"/"auto" -> main multimodal model; "dedicated" -> dedicated vision endpoint). */
    fun resolveMealVisionTarget(settings: AppSettings): Triple<String, String, String> {
        if (settings.visionChannel != "dedicated") {
            val mFull = normalizeChatUrl(settings.aiUrl)
            if (mFull.isNotBlank() && settings.aiModel.isNotBlank() && settings.aiKey.isNotBlank()) {
                return Triple(mFull, settings.aiModel.trim(), settings.aiKey.trim())
            }
            if (settings.visionChannel == "main") {
                throw IllegalStateException("主模型看图需要在 AI 设置里填好主模型接口、模型名（如你配置的 deepseek-flash）与 API Key。")
            }
        }
        return resolveVisionTarget(settings)
    }

    /** Normalizes user-entered base URL or full URL into a valid OpenAI-compatible /chat/completions endpoint. */
    fun normalizeChatUrl(raw: String): String {
        var u = raw.trim().trimEnd('/')
        if (u.isBlank()) return u
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
        if (u.endsWith("/chat/completions")) return u
        val lower = u.lowercase()
        if (lower.contains("api.deepseek.com")) return "$u/chat/completions"
        if (lower.endsWith("/v1") || lower.endsWith("/v4") || Regex(".*(/v[0-9]+(beta)?)$").matches(lower) || lower.endsWith("/openai")) {
            return "$u/chat/completions"
        }
        return "$u/v1/chat/completions"
    }
}

class AiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    fun uriToBase64Jpeg(context: Context, uri: Uri, maxDim: Int = 1024, quality: Int = 80): String {
        val input = context.contentResolver.openInputStream(uri) ?: throw IllegalArgumentException("无法读取所选图片")
        val raw = input.use { BitmapFactory.decodeStream(it) } ?: throw IllegalArgumentException("图片解码失败")
        val scale = if (maxOf(raw.width, raw.height) > maxDim) maxDim.toFloat() / maxOf(raw.width, raw.height) else 1f
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true) else raw
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private suspend fun postChat(
        url: String, model: String, apiKey: String,
        systemPrompt: String, userPrompt: String, imageBase64: String?, maxTokens: Int = 2600
    ): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) throw IllegalStateException("请先填写 API Key（在「我的 → 设置中心 → 配置识菜与 AI 接口」中配置，Key 只保存在手机本地）")
        val fullUrl = AiUrls.normalizeChatUrl(url)
        if (fullUrl.isBlank() || model.isBlank()) throw IllegalStateException("接口地址与模型名不能为空")



        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", systemPrompt))

        if (imageBase64 != null) {
            val contentArr = JSONArray()
                .put(JSONObject().put("type", "text").put("text", userPrompt))
                .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageBase64")))
            messages.put(JSONObject().put("role", "user").put("content", contentArr))
        } else {
            messages.put(JSONObject().put("role", "user").put("content", userPrompt))
        }

        fun doRequest(tokenLimit: Int): String {
            val bodyObj = JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("temperature", 0.2)
                .put("max_tokens", tokenLimit)
            val req = Request.Builder()
                .url(fullUrl)
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Content-Type", "application/json")
                .post(bodyObj.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val low = text.lowercase()
                    // Some gateways cap max_tokens lower than our request: retry once with 3000 automatically
                    if (resp.code == 400 && tokenLimit > 3000 && (low.contains("max_tokens") || low.contains("max tokens"))) {
                        return doRequest(3000)
                    }
                    val shortWhy = when {
                        resp.code == 401 || resp.code == 403 -> "API Key 无效、过期或无权限"
                        resp.code == 402 -> "账户余额不足"
                        resp.code == 429 -> "触发限流，请稍后再试"
                        resp.code == 400 && (low.contains("image") || text.contains("图片") || low.contains("multimodal")) -> "image 图片输入被该模型接口拒绝（当前模型可能不支持看图）"
                        resp.code in 500..599 -> "模型服务器繁忙或网关波动"
                        else -> if (text.length <= 80 && !text.contains("{")) text.trim() else "参数或模型配置不被接口接受"
                    }
                    throw IllegalStateException("AI 接口 HTTP ${resp.code}（$shortWhy）")
                }
                val obj = runCatching { JSONObject(text) }.getOrElse {
                    throw IllegalStateException("AI 接口返回的不是标准 JSON 响应，请检查接口地址是否为 OpenAI 兼容地址")
                }
                val choices = obj.optJSONArray("choices")
                if (choices == null || choices.length() == 0) throw IllegalStateException("AI 接口返回空 choices（模型繁忙或触发内容过滤），请重试")
                val msgObj = choices.getJSONObject(0).optJSONObject("message") ?: throw IllegalStateException("AI 接口响应缺少 message 字段")
                // V2.14.0: providers' token usage is parsed and reported locally (tokens + user-configured price estimate).
                val usageObj = obj.optJSONObject("usage")
                val promptTok = usageObj?.optLong("prompt_tokens", usageObj.optLong("input_tokens", 0L)) ?: 0L
                val completionTok = usageObj?.optLong("completion_tokens", usageObj.optLong("output_tokens", 0L)) ?: 0L
                AiUsageBus.report(AiUsageEvent(
                    model = model,
                    promptTokens = promptTok.coerceAtLeast(0L),
                    completionTokens = completionTok.coerceAtLeast(0L),
                    hasUsage = usageObj != null,
                    atMs = System.currentTimeMillis()
                ))
                val content = msgObj.optString("content", "").trim()
                if (content.isBlank()) {
                    val finish = choices.getJSONObject(0).optString("finish_reason", "")
                    val hasReasoning = msgObj.optString("reasoning_content", "").isNotBlank()
                    if (hasReasoning || finish == "length") {
                        throw IllegalStateException("模型思考过程占满了输出长度额度（max_tokens），未产出正文；建议换非深度思考模型或稍后重试")
                    }
                    throw IllegalStateException("AI 模型返回了空内容，请直接重试一次")
                }
                return content
            }
        }
        doRequest(maxTokens)
    }

    private fun extractJson(raw: String): String {
        val cleaned = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val firstObj = cleaned.indexOf('{')
        val firstArr = cleaned.indexOf('[')
        val start = when {
            firstObj < 0 -> firstArr
            firstArr < 0 -> firstObj
            else -> minOf(firstObj, firstArr)
        }
        val end = maxOf(cleaned.lastIndexOf('}'), cleaned.lastIndexOf(']'))
        if (start >= 0 && end > start) return cleaned.substring(start, end + 1)
        return cleaned
    }

    private fun trialBase(settings: AppSettings): String =
        settings.aiTrialUrl.trim().trimEnd('/').ifBlank { "https://ybxs887.cn/ai-gateway" }

    private fun parseGatewayError(raw: String, code: Int): TrialGatewayException {
        val errObj = runCatching { JSONObject(raw).optJSONObject("error") }.getOrNull()
        val errCode = errObj?.optString("code").orEmpty()
        val msg = errObj?.optString("message").orEmpty()
        val friendly = when {
            code == 402 && msg.isBlank() -> "¥0.50 公共试用额度已用完，请在「我的 → AI 接口」填写自己的 API Key 继续使用"
            msg.isNotBlank() -> msg
            else -> "公共试用接口错误（HTTP $code）"
        }
        return TrialGatewayException(errCode, friendly)
    }

    /**
     * V2.5.0/V2.7.0: public trial quota gateway call (author server forwards to DeepSeek; no provider key in APK).
     * Supports both text and meal-photo (vision) requests. Quota is shared by AI coach + meal recognition + text analysis.
     */
    suspend fun chatTrial(
        settings: AppSettings,
        installId: String,
        systemPrompt: String,
        userPrompt: String,
        imageBase64: String? = null,
        maxTokens: Int = 1600
    ): TrialChatResult = withContext(Dispatchers.IO) {
        val base = trialBase(settings)
        val endpoint = if (base.endsWith("/chat/completions")) base else "$base/v1/chat/completions"
        val sysMsg = JSONObject().put("role", "system").put("content", systemPrompt.take(12000))
        val userMsg = if (imageBase64 != null) {
            val contentArr = JSONArray()
                .put(JSONObject().put("type", "text").put("text", userPrompt.take(4000)))
                .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageBase64")))
            JSONObject().put("role", "user").put("content", contentArr)
        } else {
            JSONObject().put("role", "user").put("content", userPrompt.take(12000))
        }
        val payload = JSONObject()
            .put("install_id", installId)
            .put("max_tokens", maxTokens.coerceIn(16, 1600))
            .put("temperature", 0.4)
            .put("messages", JSONArray().put(sysMsg).put(userMsg))
            .toString()
        val req = Request.Builder()
            .url(endpoint)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("User-Agent", "FitLog-Android")
            .build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw parseGatewayError(raw, resp.code)
            val obj = JSONObject(raw)
            val text = obj.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
            if (text.isBlank()) throw IllegalStateException("公共试用接口返回空内容，请重试或填写自己的 API Key")
            val trial = obj.optJSONObject("fitlog_trial")
            val rem = trial?.optDouble("remaining_fen", settings.aiTrialRemainingFen) ?: settings.aiTrialRemainingFen
            val model = trial?.optString("model").orEmpty().ifBlank { "deepseek-flash" }
            val budget = trial?.optDouble("budget_fen", 0.5) ?: 0.5
            TrialChatResult(
                text = text,
                remainingFen = if (rem.isNaN()) settings.aiTrialRemainingFen else rem,
                model = model,
                budgetFen = if (budget.isNaN()) 0.5 else budget
            )
        }
    }

    /** Backward-compatible text-only public trial call. */
    suspend fun chatTextTrial(
        settings: AppSettings,
        installId: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 1600
    ): TrialChatResult = chatTrial(settings, installId, systemPrompt, userPrompt, imageBase64 = null, maxTokens = maxTokens)

    /** Reads remaining public trial quota + optional public Baidu recognition quota for this install id. */
    suspend fun fetchTrialStatus(settings: AppSettings, installId: String): TrialStatusResult = withContext(Dispatchers.IO) {
        val base = trialBase(settings)
        val endpoint = "$base/v1/trial/status?install_id=" + java.net.URLEncoder.encode(installId, "UTF-8")
        val req = Request.Builder().url(endpoint).get().header("User-Agent", "FitLog-Android").build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw parseGatewayError(raw, resp.code)
            val obj = JSONObject(raw)
            val trial = obj.optJSONObject("trial")
            val baidu = obj.optJSONObject("baidu")
            TrialStatusResult(
                remainingFen = trial?.optDouble("remaining_fen", settings.aiTrialRemainingFen) ?: settings.aiTrialRemainingFen,
                requests = obj.optInt("requests", 0),
                configured = obj.optBoolean("configured", true),
                baiduConfigured = baidu?.optBoolean("configured", false) ?: false,
                baiduRemaining = baidu?.optInt("remaining", -1) ?: -1,
                baiduLimit = baidu?.optInt("limit", 30) ?: 30
            )
        }
    }

    /** Optional public Baidu dish recognition (server-side shared author key, capped per device e.g. 30 calls). */
    suspend fun recognizeDishesTrial(settings: AppSettings, installId: String, imageBase64: String): BaiduTrialResult = withContext(Dispatchers.IO) {
        val base = trialBase(settings)
        val endpoint = "$base/v1/baidu/dish"
        val cleanB64 = imageBase64.substringAfter("base64,", imageBase64).trim()
        val payload = JSONObject().put("install_id", installId).put("image_base64", cleanB64).toString()
        val req = Request.Builder()
            .url(endpoint)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("User-Agent", "FitLog-Android")
            .build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val err = parseGatewayError(raw, resp.code)
                throw err
            }
            val candidates = BaiduProtocol.parseDishResponse(raw)
            val fb = JSONObject(raw).optJSONObject("fitlog_baidu")
            BaiduTrialResult(
                candidates = candidates,
                used = fb?.optInt("used", 0) ?: 0,
                limit = fb?.optInt("limit", 30) ?: 30,
                remaining = fb?.optInt("remaining", 0) ?: 0
            )
        }
    }

    /** True when public trial mode is active (gateway routes provider calls; no client-side Key needed). */
    fun trialReady(settings: AppSettings): Boolean = settings.aiTrialMode && settings.aiTrialUrl.isNotBlank()

    suspend fun chatText(settings: AppSettings, systemPrompt: String, userPrompt: String, maxTokens: Int = 3200): String {
        return postChat(settings.aiUrl, settings.aiModel, settings.aiKey, systemPrompt, userPrompt, imageBase64 = null, maxTokens = maxTokens)
    }

    /**
     * V2.14.0: optional DeepSeek official balance lookup (GET /user/balance) for user-provided DeepSeek keys.
     * Other providers do not share a standard balance API; their usage is still shown via tokens/estimated cost.
     */
    suspend fun fetchDeepSeekBalance(settings: AppSettings): Result<DeepSeekBalance> = withContext(Dispatchers.IO) {
        runCatching {
            val key = settings.aiKey.trim()
            if (key.isBlank()) throw IllegalStateException("请先填写 DeepSeek API Key")
            val host = runCatching { java.net.URI(AiUrls.normalizeChatUrl(settings.aiUrl)).host }.getOrNull().orEmpty()
            if (!host.contains("deepseek.com", ignoreCase = true)) throw IllegalStateException("仅 DeepSeek 官方接口支持余额查询；其它平台请在平台控制台查看账单，本页仍可按单价估算消耗")
            val req = Request.Builder()
                .url("https://api.deepseek.com/user/balance")
                .header("Authorization", "Bearer $key")
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("DeepSeek 余额查询失败（HTTP ${resp.code}）")
                val obj = JSONObject(text)
                val info = obj.optJSONArray("balance_infos")?.optJSONObject(0)
                DeepSeekBalance(
                    available = obj.optBoolean("is_available", true),
                    totalYuan = info?.optString("total_balance")?.toDoubleOrNull() ?: 0.0,
                    currency = info?.optString("currency").orEmpty().ifBlank { "CNY" },
                    grantedYuan = info?.optString("granted_balance")?.toDoubleOrNull() ?: 0.0,
                    toppedUpYuan = info?.optString("topped_up_balance")?.toDoubleOrNull() ?: 0.0
                )
            }
        }
    }

    /** Deep "蚂蚁阿福-style" nutrition breakdown using user's body composition & goals for personalized advice. */
    suspend fun analyzeMeal(
        settings: AppSettings, profile: UserProfile,
        latestWeightKg: Double?, latestVisceral: Double?, latestWaterKg: Double?,
        proteinTargetG: Int,
        description: String, imageBase64: String?
    ): Result<MealAnalysis> = runCatching {
        val sys = systemPromptForUser(profile, latestWeightKg, latestVisceral, latestWaterKg, proteinTargetG)
        val prompt = if (imageBase64 != null) {
            "请仔细看这张餐食照片里的所有食物和分量，按我的情况分析营养。${if (description.isNotBlank()) "补充说明：$description" else ""}"
        } else {
            "请按我的情况分析这份餐食的营养：$description"
        }

        val raw = if (imageBase64 != null) {
            val (vUrl, vModel, vKey) = AiUrls.resolveVisionTarget(settings)
            postChat(vUrl, vModel, vKey, sys, prompt, imageBase64)
        } else {
            postChat(settings.aiUrl, settings.aiModel, settings.aiKey, sys, prompt, null)
        }
        val parsed = parseMealJson(raw)
        parsed.copy(warnings = (listOf("分量为 AI 假设估算，实际误差常见 ±20%~30%") + parsed.warnings).distinct().take(3))
    }

    /** Backward-compatible simple estimate wrapper. */
    suspend fun estimateMeal(settings: AppSettings, description: String, imageBase64: String? = null): Result<AiMealResult> {
        val r = analyzeMeal(settings, UserProfile(), null, null, null, 100, description, imageBase64)
        return r.map { AiMealResult(it.name, it.kcal, it.proteinG, it.carbG, it.fatG) }
    }

    /** Public helper to run a pure-text LLM call (used by hybrid Baidu dish + DeepSeek pipeline). */
    suspend fun completeText(settings: AppSettings, systemPrompt: String, userPrompt: String): String =
        postChat(settings.aiUrl, settings.aiModel, settings.aiKey, systemPrompt, userPrompt, null, maxTokens = 4096)

    /** Public helper to run a vision LLM call using vision-specific config (or fallback to main config). */
    suspend fun completeVision(settings: AppSettings, systemPrompt: String, userPrompt: String, imageBase64: String): String {
        val (vUrl, vModel, vKey) = AiUrls.resolveMealVisionTarget(settings)
        return postChat(vUrl, vModel, vKey, systemPrompt, userPrompt, imageBase64, maxTokens = 4096)
    }

    internal fun extractJsonPublic(raw: String): String = extractJson(raw)

    internal fun parseMealJson(jsonStr: String): MealAnalysis {
        // Defensive multi-level repair (never leaks org.json Unterminated stack traces to users)
        return MealJsonRepair.parseMealTolerant(jsonStr)
    }

    fun systemPromptForUser(profile: UserProfile, latestWeightKg: Double?, latestVisceral: Double?, latestWaterKg: Double?, proteinTargetG: Int): String {
        val weightTxt = latestWeightKg?.let { "${String.format(java.util.Locale.US, "%.1f", it)}kg" } ?: "未测量"
        val genderTxt = if (profile.gender == "female") "女性" else "男性"
        val bodyNotes = mutableListOf<String>()
        if (latestVisceral != null && latestVisceral > 0) {
            bodyNotes.add("最近一次体测内脏脂肪等级 $latestVisceral（不同设备参考区间不同，请以体测报告单标注的参考区间为准）")
        }
        if (latestWaterKg != null && latestWaterKg > 0) {
            bodyNotes.add("体测身体水分 $latestWaterKg kg（绝对公斤数与骨骼肌量高度相关，不等于口渴缺水）")
        }
        val bodyExtra = if (bodyNotes.isEmpty()) "暂无体成分异常记录，按均衡膳食分析" else bodyNotes.joinToString("；")
        val goal = profile.bioGoal.ifBlank { "科学增肌 · 健康减脂" }
        val wake = if (ReminderTimeOk(profile.wakeTime)) profile.wakeTime else "11:00"
        val wo = if (ReminderTimeOk(profile.workoutTime)) profile.workoutTime else "17:30"
        val bed = if (ReminderTimeOk(profile.bedTime)) profile.bedTime else "02:00"
        val rhythmExtra = buildList {
            add("${bed} 左右入睡，${wake} 左右起床，${wo} 左右训练")
            add("每日约 ${profile.mealCount.coerceIn(1, 6)} 顿正餐")
            if (profile.mealRhythmNote.isNotBlank()) add("进餐节律：${profile.mealRhythmNote.take(100)}")
            if (profile.eveningSnack.isNotBlank()) add("晚间习惯：${profile.eveningSnack.take(20)}")
            if (profile.dietPreference.isNotBlank()) add("饮食偏好/限制：${profile.dietPreference.take(60)}")
            if (profile.injuryNote.isNotBlank()) add("伤病/身体限制：${profile.injuryNote.take(60)}")
            if (profile.dailyActivity.isNotBlank()) add("日常活动：${profile.dailyActivity.take(20)}")
            if (profile.dietContext.isNotBlank()) add("饮食场景：${profile.dietContext.take(20)}")
            if (profile.sleepQuality.isNotBlank()) add("睡眠质量：${profile.sleepQuality.take(20)}")
        }.joinToString("；")
        return """你是专业、务实的运动营养顾问，为用户提供日常饮食营养估算（你不是医生，不冒充真人私教）。
用户画像：${genderTxt}，身高 ${profile.heightCm.toInt()}cm，年龄 ${profile.age} 岁，近期体重 $weightTxt。个人目标：$goal。每日蛋白质参考目标约 ${proteinTargetG}g。用户真实节律：$rhythmExtra。
体测补充：$bodyExtra。
请只输出纯 JSON（不要 Markdown 代码块或解释），格式：
{"name":"这餐简短名称","kcal":620,"proteinG":32,"carbG":58,"fatG":21,"score":76,"items":[{"food":"米饭","portion":"约150g","kcal":175}],"tags":["含主食"],"warnings":["油脂略高"],"advice":"30~60字、1~2句最实用的建议"}
硬规则：
1. 食材热量密度锚点（估重后按密度算热量，严禁拍脑袋写大数）：
   - 纯蔬菜（生菜/黄瓜/番茄/菠菜/油麦菜等叶菜瓜茄）：15~25 kcal/100g、蛋白约1.5g/100g、碳水3~4g/100g。200g混合生菜黄瓜番茄约35~45 kcal（绝不能估成70~90 kcal）。
   - 油醋汁/清爽沙拉汁：约2.5~4.2 kcal/g（15g约40~60 kcal，脂肪4~7g）；浓稠蛋黄酱/千岛酱/芝麻酱：约4.5~6 kcal/g（15g约70~90 kcal，脂肪7~10g）。15g普通油醋汁脂肪最多7~8g，严禁给到12g纯脂肪。拌菜/沙拉热量大头往往在酱不在菜！
   - 熟米饭：约1.15 kcal/g（150g≈175 kcal、碳水39g、蛋白4g）；熟面条：1.1~1.3 kcal/g；熟去皮鸡胸肉：约125 kcal/100g（蛋白24g、脂肪2g）；鸡蛋1个(50g)：约70 kcal（蛋白6g、脂肪5g）；纯牛奶：约0.6 kcal/ml（250ml≈150 kcal、蛋白8g）。
   - 炒菜额外用油一般5~12g/份，不要默认每道素菜都浇很多油。
2. 账目一致（本地还会二次强制对账）：items 里每一项的 kcal 相加必须等于顶层 kcal；proteinG*4 + carbG*4 + fatG*9 必须约等于 kcal（误差不超过10%）。整数克数。
3. 评分与标签不许自相矛盾：score 范围 40~100（按蛋白充足度、蔬菜、油盐和能否当正餐综合打）。score<65 或存在「蛋白不足/热量不够当正餐/油脂过高」类警告时，tags 只能给 1~2 个中性事实短标签（如「含蔬菜」「热量不高」），禁止写「高纤维」「营养均衡」「蛋白充足」等夸奖标签！只有碳水≥35g或明确含燕麦/糙米/豆类时才允许写「高纤维」。
4. 作息参考不硬套：仅当这餐明确落在训练前后1~3小时窗口、或用户主动提到训练时，才提练前/练后建议；其他时间正常按当餐点评，绝不每顿饭都硬扯训练时间点（如17:30）。
5. 安全底线：严禁建议极端节食、全天摄入低于基础代谢、完全断碳水、用水果代餐或晚餐不吃主食。训练日晚餐应保留适量主食配合优质蛋白恢复。
6. 若用户补充了「吃了一半/两人分吃/某菜没吃/实际克数」，必须严格按用户说的真实分量与克数折算。
7. 【防截断输出纪律（必须完整闭合 JSON）】：
   - 严格按上面字段顺序输出，先完整写完 items 再写后面的字段；最后一个字符必须是 `}`，绝不允许漏掉收尾花括号！
   - items 最多 8 项（混合配菜合并成一项写，不要拆太碎），每项 food 不超过 12 字、portion 简短如「约150g」；
   - tags 给 1~3 个短词（每个不超过 6 字）；warnings 最多 2 条（每条不超过 14 字）；advice 严格控制在 30~60 字（1~2 句）。
   - 只输出纯 JSON 本体，不要 Markdown 代码块标记，不要在 JSON 前后写任何开场白或结束语。
8. 【个人节律优先】必须按上面「用户真实节律」理解这餐：用户可能只吃两餐、晚间吃水果/少量零食、凌晨才睡；不要默认早餐必须吃、不要因为22:30吃东西就批评“太晚/不健康”，应把它纳入全天热量与蛋白分配评估；advice 里可自然提到“按你的两餐+晚间水果节律……”。"""
    }

    private fun ReminderTimeOk(s: String): Boolean = Regex("""^([01]\d|2[0-3]):[0-5]\d$""").matches(s.trim())

    suspend fun parsePlanText(settings: AppSettings, rawPlan: String): Result<String> = runCatching {
        val sys = """你是健身计划结构化助手。把用户给出的训练计划文字转成严格 JSON（只输出 JSON，不要任何其他文字）。
输出格式：
{"plans":[{"name":"课表名(如 背+后束日)","code":"A","note":"热身和有氧备注","exercises":[{"name":"中文动作名","sets":4,"minReps":15,"maxReps":20,"weightKg":20,"stepKg":2.5,"restSec":90,"isDuration":false,"pattern":"pull"}]}]}
规则：
- pattern 只能是 push(胸/推肩/三头)、pull(背/面拉/二头/后束)、legs(腿臀)、core(核心)、cardio(有氧/HIIT)。
- 次数区间如 15-20 写 minReps=15, maxReps=20；固定次数如 15 写 minReps=15, maxReps=15。
- 平板支撑、开合跳等按秒的写 isDuration=true, minReps 和 maxReps 都填秒数。
- 徒手动作 weightKg=0。组合动作拆成单项或保留清晰名称。"""
        val raw = postChat(settings.aiUrl, settings.aiModel, settings.aiKey, sys, rawPlan, null)
        extractJson(raw)
    }

    suspend fun parseBodyScan(settings: AppSettings, text: String, imageBase64: String? = null): Result<String> = runCatching {
        val sys = """你是体测单数据录入助手。从用户提供的 T6100 / InBody 等身体成分报告文字或照片中提取指标，只返回纯 JSON（无 Markdown）。
字段（有则填数字，没有则不填该字段）：
weightKg(体重), bmi, bodyFatPct(体脂百分数), bodyFatKg(体脂肪kg), skeletalMuscleKg(骨骼肌kg), muscleMassKg(肌肉量kg), fatFreeMassKg(去脂体重kg), visceralFat(内脏脂肪数值), bodyWaterKg(身体水分kg), inorganicSaltKg(无机盐kg), proteinKg(蛋白质kg), bmrKcal(基础代谢kcal), whr(腰臀比), healthScore(健康评估分数), waistCm(腰围cm如有)。
只输出 JSON 对象。"""
        val prompt = if (imageBase64 != null) "请读取这张体测报告照片中的所有数值并输出 JSON。${if (text.isNotBlank()) text else ""}" else "请解析以下体测数据文字为 JSON：\n$text"
        val raw = if (imageBase64 != null) {
            val (vUrl, vModel, vKey) = AiUrls.resolveVisionTarget(settings)
            postChat(vUrl, vModel, vKey, sys, prompt, imageBase64)
        } else {
            postChat(settings.aiUrl, settings.aiModel, settings.aiKey, sys, prompt, null)
        }
        extractJson(raw)
    }
}
