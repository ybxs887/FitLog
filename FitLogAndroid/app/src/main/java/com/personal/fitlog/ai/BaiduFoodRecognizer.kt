package com.personal.fitlog.ai

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class DishCandidate(
    val name: String,
    val kcalPer100g: Double,
    val probability: Double
)

object BaiduProtocol {
    const val DISH_ENDPOINT = "https://aip.baidubce.com/rest/2.0/image-classify/v2/dish"
    const val OAUTH_ENDPOINT = "https://aip.baidubce.com/oauth/2.0/token"

    /** Pure helper: build x-www-form-urlencoded body (base64 URL-encoded without data: prefix). */
    fun buildDishFormBody(base64Image: String, topNum: Int = 5): String {
        val cleanB64 = base64Image.substringAfter("base64,", base64Image).trim()
        val encoded = URLEncoder.encode(cleanB64, "UTF-8")
        return "image=$encoded&top_num=$topNum&filter_threshold=0.05"
    }

    fun buildTokenUrl(apiKey: String, secretKey: String): String {
        val ak = URLEncoder.encode(apiKey.trim(), "UTF-8")
        val sk = URLEncoder.encode(secretKey.trim(), "UTF-8")
        return "$OAUTH_ENDPOINT?grant_type=client_credentials&client_id=$ak&client_secret=$sk"
    }

    /** Parse v2 response where calorie/probability may be strings or numbers. */
    fun parseDishResponse(rawJson: String): List<DishCandidate> {
        val obj = JSONObject(rawJson)
        if (obj.has("error_code")) {
            val code = obj.optInt("error_code")
            val msg = obj.optString("error_msg", "未知错误")
            throw IllegalStateException("百度菜品识别错误 $code：$msg（若为 token 失效请重试，或检查已开通「图像识别-菜品识别」服务）")
        }
        val arr = obj.optJSONArray("result") ?: return emptyList()
        val out = mutableListOf<DishCandidate>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name", "").trim()
            if (name.isBlank()) continue
            val cal = o.optString("calorie", "").toDoubleOrNull() ?: o.optDouble("calorie", 0.0)
            val prob = o.optString("probability", "").toDoubleOrNull() ?: o.optDouble("probability", 0.0)
            out.add(DishCandidate(name, cal, prob))
        }
        return out
    }
}

class BaiduFoodRecognizer(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private val prefs: SharedPreferences =
        context.getSharedPreferences("fitlog_baidu_oauth", Context.MODE_PRIVATE)

    private suspend fun getAccessToken(apiKey: String, secretKey: String, forceRefresh: Boolean = false): String =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank() || secretKey.isBlank()) {
                throw IllegalStateException("请在「AI 设置 → 拍照识菜」里填入百度智能云的 API Key 和 Secret Key")
            }
            val now = System.currentTimeMillis()
            if (!forceRefresh) {
                val cachedToken = prefs.getString("token", null)
                val tokenAk = prefs.getString("token_ak", null)
                val expireAt = prefs.getLong("expireAt", 0L)
                if (!cachedToken.isNullOrBlank() && tokenAk == apiKey && expireAt > now + 3600_000L) {
                    return@withContext cachedToken
                }
            }
            val req = Request.Builder().url(BaiduProtocol.buildTokenUrl(apiKey, secretKey)).get().build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val obj = JSONObject(text)
                val token = obj.optString("access_token", "")
                if (token.isBlank()) {
                    throw IllegalStateException("百度 AccessToken 获取失败：${obj.optString("error_description", text.take(150))}（请检查 API Key / Secret Key 是否填对）")
                }
                val expiresInSec = obj.optLong("expires_in", 2592000L)
                prefs.edit()
                    .putString("token", token)
                    .putString("token_ak", apiKey)
                    .putLong("expireAt", now + expiresInSec * 1000L)
                    .apply()
                token
            }
        }

    suspend fun recognizeDishes(apiKey: String, secretKey: String, imageBase64: String): List<DishCandidate> =
        withContext(Dispatchers.IO) {
            val cleanB64 = imageBase64.substringAfter("base64,", imageBase64).trim()
            var token = getAccessToken(apiKey, secretKey)
            suspend fun doRequest(t: String): String {
                val body = FormBody.Builder()
                    .add("image", cleanB64)
                    .add("top_num", "5")
                    .add("filter_threshold", "0.05")
                    .build()
                val req = Request.Builder()
                    .url("${BaiduProtocol.DISH_ENDPOINT}?access_token=$t")
                    .addHeader("Content-Type", "application/x-www-form-urlencoded")
                    .post(body)
                    .build()
                client.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException("百度接口 HTTP ${resp.code}：${text.take(150)}")
                    return text
                }
            }
            var raw = doRequest(token)
            // Retry once with fresh token if token expired (Baidu error_code 110/111)
            if (raw.contains("\"error_code\":110") || raw.contains("\"error_code\":111") || raw.contains("\"error_code\": 110") || raw.contains("\"error_code\": 111")) {
                token = getAccessToken(apiKey, secretKey, forceRefresh = true)
                raw = doRequest(token)
            }
            BaiduProtocol.parseDishResponse(raw)
        }
}
