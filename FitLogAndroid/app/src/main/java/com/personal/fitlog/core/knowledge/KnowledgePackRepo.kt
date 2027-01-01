package com.personal.fitlog.core.knowledge

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Android 侧知识包管理器（V2.4.2）：
 * 1) 内置 assets/knowledge_pack.json + knowledge_pack.sha256 完整性校验；
 * 2) 优先使用已下载到 filesDir 的服务器版本（需通过 ECDSA P-256 签名 + SHA-256 + 大小校验）；
 * 3) checkForUpdate() 拉取 https://ybxs887.cn/fitlog/knowledge/manifest.json 做版本化更新，离线回退内置包。
 * 不联网读取用户私有数据；更新失败不影响内置知识包使用。
 */
object KnowledgePackRepo {
    const val MANIFEST_URL = "https://ybxs887.cn/fitlog/knowledge/manifest.json"
    private const val REMOTE_PACK = "knowledge_pack_remote.json"
    private const val REMOTE_MANIFEST = "knowledge_manifest_remote.json"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    @Volatile var pack: KnowledgePack? = null
        private set

    @Volatile var status: String = ""
        private set

    @Volatile var source: String = "" // bundled | remote | ""
        private set

    data class UpdateResult(val ok: Boolean, val updated: Boolean, val message: String, val version: Int = 0)

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (pack != null) return
        loadLocked(context)
    }

    @Synchronized
    fun reload(context: Context) {
        pack = null
        source = ""
        status = ""
        loadLocked(context)
    }

    private fun loadLocked(context: Context) {
        var bundled: KnowledgePack? = null
        var bundledErr: String? = null
        try {
            val bytes = context.assets.open("knowledge_pack.json").use { it.readBytes() }
            val expected = context.assets.open("knowledge_pack.sha256").bufferedReader(Charsets.UTF_8).use { it.readText() }.trim().lowercase()
            val actual = KnowledgeSearch.sha256Hex(bytes)
            if (expected.isNotEmpty() && expected != actual) {
                bundledErr = "内置知识包完整性校验失败"
            } else {
                bundled = json.decodeFromString(KnowledgePack.serializer(), bytes.toString(Charsets.UTF_8))
            }
        } catch (e: Exception) {
            bundledErr = "内置知识包加载失败：${e.message ?: "未知错误"}"
        }

        val remote = runCatching { loadVerifiedRemote(context) }.getOrNull()
        if (remote != null && (bundled == null || remote.version >= bundled.version)) {
            pack = remote
            source = "remote"
            status = "已更新 · v${remote.version} · ${remote.entries.size} 条 · 服务器签名校验通过"
            return
        }
        if (bundled != null) {
            pack = bundled
            source = "bundled"
            status = "已校验 · v${bundled.version} · ${bundled.entries.size} 条"
            return
        }
        status = bundledErr ?: "知识包加载失败"
    }

    private fun loadVerifiedRemote(context: Context): KnowledgePack? {
        val mf = File(context.filesDir, REMOTE_MANIFEST)
        val pf = File(context.filesDir, REMOTE_PACK)
        if (!mf.exists() || !pf.exists()) return null
        val manifest = json.decodeFromString(KnowledgeManifest.serializer(), mf.readText(Charsets.UTF_8))
        if (!KnowledgeTrust.verifyManifest(manifest)) return null
        val bytes = pf.readBytes()
        if (bytes.size.toLong() != manifest.sizeBytes) return null
        if (KnowledgeSearch.sha256Hex(bytes) != manifest.sha256.trim().lowercase()) return null
        val decoded = json.decodeFromString(KnowledgePack.serializer(), bytes.toString(Charsets.UTF_8))
        if (decoded.version != manifest.version || decoded.entries.isEmpty()) return null
        return decoded
    }

    suspend fun checkForUpdate(context: Context, manifestUrl: String = MANIFEST_URL): UpdateResult = withContext(Dispatchers.IO) {
        try {
            val manifestBytes = httpGet(manifestUrl)
            val manifest = json.decodeFromString(KnowledgeManifest.serializer(), manifestBytes.toString(Charsets.UTF_8))
            if (!KnowledgeTrust.verifyManifest(manifest)) {
                return@withContext UpdateResult(false, false, "知识包签名校验失败，已拒绝更新")
            }
            val cur = pack ?: run { ensureLoaded(context); pack } ?: return@withContext UpdateResult(false, false, "知识包未加载")
            if (manifest.version <= cur.version) {
                return@withContext UpdateResult(true, false, "当前已是最新知识包 v${cur.version}（${cur.entries.size} 条）", cur.version)
            }
            val packUrl = java.net.URI(manifestUrl).resolve(manifest.url).toString()
            val bytes = httpGet(packUrl)
            if (bytes.size.toLong() != manifest.sizeBytes) return@withContext UpdateResult(false, false, "更新包大小校验失败，已拒绝更新")
            if (KnowledgeSearch.sha256Hex(bytes) != manifest.sha256.trim().lowercase()) return@withContext UpdateResult(false, false, "更新包 SHA-256 校验失败，已拒绝更新")
            val decoded = json.decodeFromString(KnowledgePack.serializer(), bytes.toString(Charsets.UTF_8))
            if (decoded.version != manifest.version || decoded.entries.isEmpty()) return@withContext UpdateResult(false, false, "更新包版本不一致，已拒绝更新")
            // Atomic-ish write: tmp -> rename
            val tmpPack = File(context.filesDir, "$REMOTE_PACK.tmp")
            val tmpManifest = File(context.filesDir, "$REMOTE_MANIFEST.tmp")
            tmpPack.writeBytes(bytes)
            tmpManifest.writeText(manifestBytes.toString(Charsets.UTF_8), Charsets.UTF_8)
            val dstPack = File(context.filesDir, REMOTE_PACK)
            val dstManifest = File(context.filesDir, REMOTE_MANIFEST)
            if (!tmpPack.renameTo(dstPack)) { tmpPack.copyTo(dstPack, overwrite = true); tmpPack.delete() }
            if (!tmpManifest.renameTo(dstManifest)) { tmpManifest.copyTo(dstManifest, overwrite = true); tmpManifest.delete() }
            reload(context)
            UpdateResult(true, true, "知识包已更新到 v${manifest.version}（${decoded.entries.size} 条，签名校验通过）", manifest.version)
        } catch (e: Exception) {
            UpdateResult(false, false, "知识包检查失败：${e.message ?: "网络异常，可继续使用离线内置包"}")
        }
    }

    private fun httpGet(url: String): ByteArray {
        val req = Request.Builder().url(url).header("User-Agent", "FitLog-Android").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            return resp.body?.bytes() ?: throw IllegalStateException("空响应")
        }
    }
}
