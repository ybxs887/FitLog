package com.personal.fitlog.data

import android.os.Build
import com.personal.fitlog.model.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * V2.19.x: problem/feature feedback submission to FitLog gateway (/v1/feedback).
 * Sends only category + user-written content + optional contact + up to 3 user-attached screenshots (JPEG data URLs,
 * already compressed client-side) + app version/device/page. No API Key, no training/diet/health history is attached.
 * Server stores install hash + message + optional images under /opt/fitlog-gateway/data/feedback_images/.
 */
object FeedbackClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(40, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun buildPayload(
        installId: String, category: String, content: String, contact: String,
        appVersion: String, page: String, device: String, images: List<String>
    ): String {
        val arr = JSONArray()
        images.take(3).forEach { arr.put(it) }
        return JSONObject()
            .put("install_id", installId)
            .put("category", category)
            .put("content", content.trim())
            .put("contact", contact.trim())
            .put("app_version", appVersion)
            .put("page", page)
            .put("device", device)
            .put("images", arr)
            .toString()
    }

    suspend fun submit(
        settings: AppSettings,
        installId: String,
        category: String,
        content: String,
        contact: String = "",
        appVersion: String = "",
        page: String = "app",
        images: List<String> = emptyList()
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val base = settings.aiTrialUrl.trim().trimEnd('/').ifBlank { "https://ybxs887.cn/ai-gateway" }
        val payload = buildPayload(
            installId = installId, category = category, content = content, contact = contact,
            appVersion = appVersion, page = page,
            device = (Build.MANUFACTURER + " " + Build.MODEL).take(60),
            images = images
        )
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
            // V2.21.x: no raw English exception text in the user-facing message (content + screenshots stay in the form).
            false to "当前无网络或连接超时，反馈内容与截图已保留，请联网后重试"
        }
    }
}
