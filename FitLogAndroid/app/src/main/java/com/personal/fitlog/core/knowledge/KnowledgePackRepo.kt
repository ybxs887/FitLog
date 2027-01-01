package com.personal.fitlog.core.knowledge

import android.content.Context
import kotlinx.serialization.json.Json

/**
 * Android 侧随包知识包加载器：读取 assets/knowledge_pack.json，并用 assets/knowledge_pack.sha256 做 SHA-256 完整性校验。
 * 校验失败时不加载内容（status 暴露错误信息），不崩溃、不影响其它功能。
 */
object KnowledgePackRepo {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Volatile var pack: KnowledgePack? = null
        private set

    @Volatile var status: String = ""
        private set

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (pack != null) return
        try {
            val bytes = context.assets.open("knowledge_pack.json").use { it.readBytes() }
            val expected = context.assets.open("knowledge_pack.sha256").bufferedReader(Charsets.UTF_8).use { it.readText() }.trim().lowercase()
            val actual = KnowledgeSearch.sha256Hex(bytes)
            if (expected.isNotEmpty() && expected != actual) {
                status = "知识包完整性校验失败（已拒绝加载）"
                return
            }
            val decoded = json.decodeFromString(KnowledgePack.serializer(), bytes.toString(Charsets.UTF_8))
            pack = decoded
            status = "已校验 · v${decoded.version} · ${decoded.entries.size} 条"
        } catch (e: Exception) {
            status = "知识包加载失败：${e.message ?: "未知错误"}"
        }
    }
}
