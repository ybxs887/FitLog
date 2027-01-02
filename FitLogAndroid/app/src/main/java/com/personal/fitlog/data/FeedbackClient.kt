package com.personal.fitlog.data

import android.os.Build
import com.personal.fitlog.model.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * V2.19.0: problem/feature feedback submission to FitLog gateway (/v1/feedback).
 * Only category + user-written content + optional contact + app version/device/page are sent;
 * no API Key, no training/diet/health history is attached. Server stores install hash + message.
 */
object FeedbackClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun submit(
        settings: AppSettings,
        installId: String,
        category: String,
        content: String,
        contact: String = "",
        appVersion: String = "",
        page: String = "app"
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val base = settings.aiTrialUrl.trim().trimEnd('/').ifBlank { "https://ybxs887.cn/ai-gateway" }
        val payload = JSONObject()
            .put("install_id", installId)
            .put("category", category)
            .put("content", content.trim())
            .put("contact", contact.trim())
            .put("app_version", appVersion)
            .put("page", page)
            .put("device", (Build.MANUFACTURER + " " + Build.MODEL).take(60))
            .toString()
        val req = Request.Builder()
            .url("$base/v1/feedback")
            .header("User-Agent", "FitLog-Android")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                val txt = resp.body?.string().orEmpty()
                val jo = runCatching { JSONObject(txt) }.getOrNull()
                if (resp.isSuccessful && jo?.optBoolean("ok") == true) {
                    true to (jo.optString("message").ifBlank { "已收到你的反馈，谢谢！" })
                } else {
                    val msg = jo?.optJSONObject("error")?.optString("message").orEmpty()
                    false to msg.ifBlank { "提交失败（HTTP ${resp.code}），请稍后再试" }
                }
            }
        } catch (e: Exception) {
            false to "网络异常，请检查网络后重试（${e.message.orEmpty().take(48)}）"
        }
    }
}
