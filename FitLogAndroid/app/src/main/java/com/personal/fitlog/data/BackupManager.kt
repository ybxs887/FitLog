package com.personal.fitlog.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.personal.fitlog.BuildConfig
import com.personal.fitlog.core.LogicV2
import com.personal.fitlog.model.AppState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.*
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class UnpackedBackup(
    val json: String,
    val photos: Map<String, ByteArray>,
    val sourceName: String
)

object BackupManager {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    /** Bounded stream read to prevent OOM / zip bombs (API 26 compatible, never readBytes unbounded). */
    fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        val bos = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024).coerceAtLeast(1024))
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw IllegalArgumentException("文件或备份内容超过允许的大小限制")
            bos.write(buf, 0, n)
        }
        return bos.toByteArray()
    }

    fun readStreamBounded(input: InputStream?, maxBytes: Int = 300 * 1024 * 1024): ByteArray {
        if (input == null) throw IllegalArgumentException("无法读取所选文件")
        return input.use { readBounded(it, maxBytes) }
    }

    private fun copyBoundedToFile(input: InputStream, dest: File, maxBytes: Long) {
        input.use { inp ->
            FileOutputStream(dest).use { fos ->
                val buf = ByteArray(16384)
                var total = 0L
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) throw IllegalArgumentException("文件超过允许大小上限（${maxBytes / (1024 * 1024)}MB）")
                    fos.write(buf, 0, n)
                }
                fos.flush()
                fos.fd.sync()
            }
        }
    }

    /** Pure JVM zip writer (unit-testable). */
    @JvmOverloads
    fun writeZipToStream(out: OutputStream, jsonText: String, photos: List<Pair<String, ByteArray>>, includeKeys: Boolean = false) {
        ZipOutputStream(BufferedOutputStream(out)).use { zos ->
            zos.putNextEntry(ZipEntry("data.json"))
            zos.write(jsonText.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("manifest.txt"))
            val keyNote = if (includeKeys) "WARNING: This archive INCLUDES API keys — do not share publicly!\n" else "API keys excluded by default, but this archive still contains personal training, diet, body, health, cycle/AI data and photos — keep it private, do NOT share publicly.\n"
            zos.write("FitLog Backup v2 | photos=${photos.size}\nFormat: data.json (AppState) + photos/<filename>\n$keyNote".toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            val seen = mutableSetOf<String>()
            for ((rawName, bytes) in photos) {
                val safe = safeFileName(rawName)
                if (safe.isBlank() || safe in seen) continue
                seen.add(safe)
                zos.putNextEntry(ZipEntry("photos/$safe"))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }

    /** Streaming export directly to target OutputStream — never accumulates all photo bytes in heap memory. */
    fun writeBackupZipToStream(context: Context, state: AppState, includeKeys: Boolean, out: OutputStream) {
        val repo = FitRepositoryHolder.get(context)
        val cleanedState = com.personal.fitlog.core.coach.FitCommandBus.stripUndoForExport(state)
        val exportState = if (includeKeys) cleanedState else cleanedState.copy(
            settings = cleanedState.settings.copy(aiKey = "", aiVisionKey = "", baiduApiKey = "", baiduSecretKey = "")
        )
        val jsonText = repo.encodeStatePretty(exportState)
        val referenced = LogicV2.allReferencedPhotos(state)
        val photosDir = PhotoStorage.photosDir(context)
        ZipOutputStream(BufferedOutputStream(out)).use { zos ->
            zos.putNextEntry(ZipEntry("data.json"))
            zos.write(jsonText.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            val keyNote = if (includeKeys) "WARNING: This archive INCLUDES API keys — do not share publicly!\n" else "API keys excluded by default, but this archive still contains personal training, diet, body, health, cycle/AI data and photos — keep it private, do NOT share publicly.\n"
            zos.putNextEntry(ZipEntry("manifest.txt"))
            zos.write("FitLog Backup v2 | Format: data.json + photos/<filename>\n$keyNote".toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            val seen = mutableSetOf<String>()
            for (rawName in referenced.sorted()) {
                val safe = safeFileName(rawName)
                if (safe.isBlank() || safe in seen) continue
                val f = File(photosDir, safe)
                if (!f.exists() || f.length() !in 1..25_000_000L) continue
                seen.add(safe)
                zos.putNextEntry(ZipEntry("photos/$safe"))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
    }

    /** Pure JVM reader with streaming bounds (zip bomb protection, kept for unit tests & small byte arrays). */
    fun readFromBytes(bytes: ByteArray): UnpackedBackup {
        require(bytes.isNotEmpty()) { "备份文件为空" }
        require(bytes.size <= 400 * 1024 * 1024) { "备份文件过大（超过 400MB）" }
        val isZip = bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        if (!isZip) {
            val text = readBounded(ByteArrayInputStream(bytes), 50 * 1024 * 1024).toString(Charsets.UTF_8)
            return UnpackedBackup(text, emptyMap(), "backup.json")
        }
        var jsonText: String? = null
        val photos = mutableMapOf<String, ByteArray>()
        var totalBytes = 0L
        var count = 0
        var entryCount = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                require(entryCount <= 3500) { "备份内文件条目数量异常" }
                val name = entry.name ?: ""
                val safe = safeFileName(name)
                if (name == "data.json" || name.endsWith("/data.json")) {
                    require(jsonText == null) { "备份内存在重复的 data.json，已拒绝以保护安全" }
                    val b = readBounded(zis, 50 * 1024 * 1024)
                    totalBytes += b.size
                    require(totalBytes <= 600L * 1024 * 1024) { "备份解压后体积超过安全上限" }
                    jsonText = b.toString(Charsets.UTF_8)
                } else if (name.startsWith("photos/") && safe.isNotBlank() && !entry.isDirectory) {
                    count++
                    require(count <= 3000) { "备份内照片数量异常" }
                    val content = readBounded(zis, 25 * 1024 * 1024)
                    totalBytes += content.size
                    require(totalBytes <= 600L * 1024 * 1024) { "备份解压后体积超过安全上限" }
                    photos[safe] = content
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val j = jsonText ?: throw IllegalArgumentException("ZIP 备份包内缺少 data.json 文件")
        return UnpackedBackup(j, photos, "backup.zip")
    }

    /** Max 40 chars -> at most 120 UTF-8 bytes (Chinese), safely below Linux NAME_MAX=255. */
    fun safeFileName(name: String): String {
        val base = File(name.replace('\\', '/')).name
        val clean = base.filter { it.isLetterOrDigit() || it in listOf('.', '_', '-') }.trimStart('.', ' ')
        return clean.take(40).trimEnd('.')
    }

    fun backupFilePrefix(): String = if (BuildConfig.APP_EDITION == "friend") "FitLog-friend-" else "FitLog-owner-"

    private fun keepLocalNonBlankKeys(current: AppState, incomingSettings: com.personal.fitlog.model.AppSettings): com.personal.fitlog.model.AppSettings {
        return incomingSettings.copy(
            aiKey = current.settings.aiKey.ifBlank { incomingSettings.aiKey },
            aiVisionKey = current.settings.aiVisionKey.ifBlank { incomingSettings.aiVisionKey },
            baiduApiKey = current.settings.baiduApiKey.ifBlank { incomingSettings.baiduApiKey },
            baiduSecretKey = current.settings.baiduSecretKey.ifBlank { incomingSettings.baiduSecretKey }
        )
    }

    fun buildZipBytes(context: Context, state: AppState, includeKeys: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        writeBackupZipToStream(context, state, includeKeys, out)
        return out.toByteArray()
    }

    /** Streams backup straight to a cached temp file (bounded). */
    fun buildZipToTempFile(context: Context, state: AppState, includeKeys: Boolean): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { runCatching { it.delete() } }
        val tmp = File(dir, "export_${System.currentTimeMillis()}.zip.tmp")
        val fin = File(dir, "export_${System.currentTimeMillis()}.zip")
        try {
            FileOutputStream(tmp).use { fos ->
                writeBackupZipToStream(context, state, includeKeys, fos)
                fos.fd.sync()
            }
            if (!tmp.renameTo(fin)) {
                tmp.copyTo(fin, overwrite = true)
                tmp.delete()
            }
            return fin
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            throw t
        }
    }

    fun saveZipFileToPublicDownloads(context: Context, zipFile: File, fileName: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/FitLog")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("无法在系统下载目录创建备份文件")
            try {
                val out = resolver.openOutputStream(uri) ?: throw IOException("无法打开备份输出流")
                out.use { o ->
                    zipFile.inputStream().use { it.copyTo(o) }
                    o.flush()
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return "下载/FitLog/$fileName"
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
        } else {
            throw IllegalStateException("当前 Android 版本请使用「选位置存 ZIP」按钮导出（由系统文件管理器直接保存，无需存储权限）")
        }
    }

    fun exportZipToUri(context: Context, uri: Uri, state: AppState, includeKeys: Boolean) {
        val out = context.contentResolver.openOutputStream(uri, "w") ?: throw IOException("无法写入所选保存位置")
        out.use { writeBackupZipToStream(context, state, includeKeys, it) }
    }

    fun saveZipToPublicDownloads(context: Context, zipBytes: ByteArray, fileName: String): String {
        val tmp = File(context.cacheDir, "dl_export_${System.currentTimeMillis()}.zip")
        try {
            tmp.writeBytes(zipBytes)
            return saveZipFileToPublicDownloads(context, tmp, fileName)
        } finally {
            runCatching { tmp.delete() }
        }
    }

    /** Copies a user-picked SAF Uri into a bounded cache file on IO thread so UI never holds a 300MB ByteArray in state. */
    fun cacheUriToFile(context: Context, uri: Uri, maxBytes: Long = 300L * 1024 * 1024): File {
        val afd = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r") }.getOrNull()
        val declaredLen = afd?.length ?: -1L
        afd?.close()
        if (declaredLen > maxBytes) throw IllegalArgumentException("所选文件超过 ${maxBytes / (1024 * 1024)}MB 大小上限")
        val dir = File(context.cacheDir, "restore_incoming").apply { mkdirs() }
        dir.listFiles()?.forEach { runCatching { it.delete() } }
        val dest = File(dir, "incoming_${System.currentTimeMillis()}.zip")
        try {
            val inp = context.contentResolver.openInputStream(uri) ?: throw IOException("无法读取所选文件")
            copyBoundedToFile(inp, dest, maxBytes)
            return dest
        } catch (t: Throwable) {
            runCatching { dest.delete() }
            throw t
        }
    }

    fun restoreFromBytes(context: Context, bytes: ByteArray, repo: FitRepository, merge: Boolean): Result<String> = runCatching {
        require(bytes.isNotEmpty() && bytes.size <= 400 * 1024 * 1024) { "备份文件为空或过大" }
        val tmpDir = File(context.cacheDir, "restore_incoming").apply { mkdirs() }
        val f = File(tmpDir, "bytes_restore_${System.currentTimeMillis()}.zip")
        try {
            f.writeBytes(bytes)
            restoreFromFile(context, f, repo, merge).getOrThrow()
        } finally {
            runCatching { f.delete() }
        }
    }

    /**
     * Streaming restore from a local file using ZipFile + staging directory (never holds whole ZIP or photos map in RAM).
     * Order: stream & validate data.json -> stage photos on disk -> write ATOMIC safety snapshot (abort if fails) -> copy photos -> persist state.
     */
    fun restoreFromFile(context: Context, file: File, repo: FitRepository, merge: Boolean): Result<String> = runCatching {
        require(file.exists() && file.length() > 0L) { "备份文件不存在或为空" }
        val head = ByteArray(4)
        val readN = file.inputStream().use { it.read(head) }
        val isZip = readN == 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()

        val unpackedJsonText: String
        val stagingDir = File(context.filesDir, "photos_incoming_tmp_${System.currentTimeMillis()}")
        var stagedCount = 0

        try {
            if (!isZip) {
                unpackedJsonText = readStreamBounded(file.inputStream(), 50 * 1024 * 1024).toString(Charsets.UTF_8)
            } else {
                var jsonCollected: String? = null
                var jsonCount = 0
                var totalBytes = 0L
                var photoCount = 0
                var entryCount = 0
                ZipFile(file).use { zf ->
                    val entries = zf.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        entryCount++
                        require(entryCount <= 3500) { "备份内文件条目数量异常" }
                        val name = entry.name ?: ""
                        val safe = safeFileName(name)
                        if (name == "data.json" || name.endsWith("/data.json")) {
                            jsonCount++
                            require(jsonCount == 1) { "备份内存在重复的 data.json，已拒绝以保护安全" }
                            val b = zf.getInputStream(entry).use { readBounded(it, 50 * 1024 * 1024) }
                            totalBytes += b.size
                            require(totalBytes <= 600L * 1024 * 1024) { "备份解压后体积超过安全上限" }
                            jsonCollected = b.toString(Charsets.UTF_8)
                        } else if (name.startsWith("photos/") && safe.isNotBlank() && !entry.isDirectory) {
                            photoCount++
                            require(photoCount <= 3000) { "备份内照片数量异常" }
                            stagingDir.mkdirs()
                            val tmpPhoto = File(stagingDir, "$safe.part")
                            val finalPhoto = File(stagingDir, safe)
                            zf.getInputStream(entry).use { inp ->
                                FileOutputStream(tmpPhoto).use { fos ->
                                    val buf = ByteArray(16384)
                                    var pBytes = 0L
                                    while (true) {
                                        val n = inp.read(buf)
                                        if (n < 0) break
                                        pBytes += n
                                        require(pBytes <= 25L * 1024 * 1024) { "单张照片解压体积超过 25MB 上限" }
                                        totalBytes += n
                                        require(totalBytes <= 600L * 1024 * 1024) { "备份解压后总体积超过 600MB 安全上限" }
                                        fos.write(buf, 0, n)
                                    }
                                    fos.flush()
                                }
                            }
                            tmpPhoto.renameTo(finalPhoto)
                            stagedCount++
                        }
                    }
                }
                unpackedJsonText = jsonCollected ?: throw IllegalArgumentException("ZIP 备份包内缺少 data.json 文件")
            }

            // 1) Validate JSON in memory BEFORE touching user photos or state
            val rootEl = json.parseToJsonElement(unpackedJsonText.trim().removePrefix("\uFEFF"))
            require(rootEl is JsonObject) { "备份 data.json 不是有效的 JSON 对象" }
            require(rootEl.containsKey("schemaVersion") || rootEl.containsKey("plans")) {
                "这不是有效的 FitLog 备份文件（缺少 schemaVersion/plans 核心字段），已取消操作以保护当前数据"
            }
            val incomingRaw = repo.decodeStateJson(unpackedJsonText)
            val hasProfileInJson = rootEl.containsKey("userProfile")
            val currentSnap = repo.state.value

            // 2) Write safety snapshot ATOMICALLY to .tmp then rename; ABORT restore if snapshot fails!
            runCatching {
                val safetyDir = File(context.filesDir, "backups").apply { mkdirs() }
                val ts = System.currentTimeMillis()
                val tmpSnap = File(safetyDir, "before_restore_$ts.zip.tmp")
                val snapFile = File(safetyDir, "before_restore_$ts.zip")
                FileOutputStream(tmpSnap).use { fos ->
                    writeBackupZipToStream(context, currentSnap, includeKeys = false, out = fos)
                    fos.flush()
                    runCatching { fos.fd.sync() } // Some filesystems/ROMs throw SyncFailedException on fsync; write() already surfaced ENOSPC
                }
                require(tmpSnap.length() > 0L) { "安全快照为空" }
                if (!tmpSnap.renameTo(snapFile)) {
                    tmpSnap.copyTo(snapFile, overwrite = true)
                    tmpSnap.delete()
                }
                require(snapFile.exists() && snapFile.length() > 0L) { "安全快照落盘失败" }
                // Prune old snapshots only AFTER new snapshot succeeded (keep 6 so upgrade snapshot isn't crowded out easily)
                safetyDir.listFiles()?.filter { it.isFile && it.name.startsWith("before_restore_") && it.extension == "zip" }
                    ?.sortedByDescending { it.lastModified() }?.drop(6)?.forEach { it.delete() }
            }.getOrElse { err ->
                throw IllegalStateException("创建恢复前安全快照失败（可能是存储空间不足），已中止恢复以保护当前数据：${err.message}", err)
            }

            // 3) Copy validated staged photos into real photosDir (streaming file-to-file, bounded)
            val photosDir = PhotoStorage.photosDir(context)
            var failedPhotos = 0
            if (stagingDir.exists()) {
                for (pf in stagingDir.listFiles() ?: emptyArray()) {
                    if (!pf.isFile || pf.name.endsWith(".part")) continue
                    runCatching {
                        pf.inputStream().use { inp ->
                            FileOutputStream(File(photosDir, pf.name)).use { out -> inp.copyTo(out); out.flush() }
                        }
                    }.onFailure { failedPhotos++ }
                }
            }

            // 4) Build target state (local non-blank keys preserved; cross-day stale draft on overwrite reset cleanly)
            val target = if (merge) {
                val merged = LogicV2.mergeStates(currentSnap, incomingRaw)
                merged.copy(settings = keepLocalNonBlankKeys(currentSnap, currentSnap.settings), onboardingDone = true)
            } else {
                val rawNormalized = if (!hasProfileInJson) incomingRaw.copy(userProfile = currentSnap.userProfile.copy()) else incomingRaw
                val cleanDraft = rawNormalized.draft?.let { d ->
                    if (d.date < java.time.LocalDate.now().toString()) {
                        rawNormalized.plans.firstOrNull { it.id == d.planId }?.let { repo.draftForPlan(it) } ?: d
                    } else d
                }
                rawNormalized.copy(
                    draft = cleanDraft,
                    settings = keepLocalNonBlankKeys(currentSnap, rawNormalized.settings),
                    onboardingDone = true
                )
            }

            repo.applyRestoredStateSync(target)

            val s = repo.state.value
            val extra = if (failedPhotos > 0) "（提示：$failedPhotos 张照片写入失败）" else ""
            val pluginsNote = if (merge) {
                val beforeIds = currentSnap.installedPlugins.map { it.id }.toSet()
                val addedPlugins = s.installedPlugins.filter { it.id !in beforeIds }
                if (addedPlugins.isNotEmpty()) " 合并同时带入了对方 ${addedPlugins.size} 个插件（可在「插件市场 → 已安装」检查启停）。" else ""
            } else ""
            if (merge) {
                "智能合并完成！当前共 ${s.history.size} 次训练、${s.bodyScans.size} 条体测、${s.checkIns.size} 条打卡。恢复前旧数据已存为安全快照。$extra$pluginsNote"
            } else {
                "覆盖恢复成功！已载入 ${s.history.size} 次训练、${s.bodyScans.size} 条体测、${s.checkIns.size} 条打卡及照片（本机 API Key 已保留）。$extra"
            }
        } finally {
            // Clean staging temp files
            runCatching { stagingDir.listFiles()?.forEach { it.delete() }; stagingDir.delete() }
        }
    }

    fun listPublicBackups(context: Context): List<Pair<String, Uri>> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        val out = mutableListOf<Triple<String, Uri, Long>>()
        val projection = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.DATE_ADDED)
        val relPath = Environment.DIRECTORY_DOWNLOADS + "/FitLog/"
        val selection = "${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.IS_PENDING} = 0 AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
        val args = arrayOf(relPath, "FitLog%.zip")
        runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection, args,
                "${MediaStore.Downloads.DATE_ADDED} DESC, ${MediaStore.Downloads._ID} DESC"
            )?.use { c ->
                while (c.moveToNext() && out.size < 30) {
                    val id = c.getLong(0)
                    val name = c.getString(1) ?: continue
                    val added = c.getLong(2)
                    val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                    out.add(Triple(name, uri, added))
                }
            }
        }
        // Prefer current flavor's own backups on top (never auto-mix but user can still see & pick)
        val myPrefix = backupFilePrefix()
        val sorted = out.sortedWith(compareByDescending<Triple<String, Uri, Long>> { it.first.startsWith(myPrefix) }.thenByDescending { it.third })
        return sorted.take(20).map { Pair(it.first, it.second) }
    }

    fun readBytesFromUri(context: Context, uri: Uri, maxBytes: Int = 300 * 1024 * 1024): ByteArray {
        val afd = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r") }.getOrNull()
        val declaredLen = afd?.length ?: -1L
        afd?.close()
        if (declaredLen > maxBytes.toLong()) {
            throw IllegalArgumentException("所选文件超过允许大小上限（${maxBytes / (1024 * 1024)}MB）")
        }
        return readStreamBounded(context.contentResolver.openInputStream(uri), maxBytes)
    }

    fun listSafetyBackups(context: Context): List<File> {
        val dir = File(context.filesDir, "backups")
        if (!dir.exists()) return emptyList()
        return (dir.listFiles()?.filter { it.isFile && it.extension == "zip" && it.name.startsWith("before_restore_") }?.sortedByDescending { it.lastModified() } ?: emptyList()).take(6)
    }
}

internal object FitRepositoryHolder {
    fun get(context: Context): FitRepository {
        return (context.applicationContext as com.personal.fitlog.FitApplication).repo
    }
}

/** Pure CSV export helper for spreadsheet export of workouts and body scans. */
fun exportWorkoutsAndScansCsv(state: AppState): String {
    val sb = StringBuilder()
    sb.appendLine("【训练记录明细】")
    sb.appendLine("日期,课表名称,时长(分钟),总容量(kg),正式组数,动作明细")
    fun csvEsc(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
    for (h in state.history.sortedBy { it.date }) {
        val detail = h.records.joinToString(" | ") { r ->
            val sets = r.sets.joinToString("/") { st -> if (r.isDuration) "${st.reps}s" else "${if (st.kg > 0) st.kg.toString() + "kg×" else ""}${st.reps}" }
            "${r.name}: $sets"
        }
        sb.appendLine(listOf(h.date, csvEsc(h.planName), (h.durationSec / 60).toString(), h.volumeKg.toInt().toString(), h.totalSets.toString(), csvEsc(detail)).joinToString(","))
    }
    sb.appendLine()
    sb.appendLine("【体测记录明细】")
    val header = listOf("日期", "来源") + com.personal.fitlog.core.Engine.METRICS.map { it.label + "(" + it.unit + ")" } + listOf("备注")
    sb.appendLine(header.joinToString(",") { csvEsc(it) })
    for (s in state.bodyScans.sortedBy { it.date }) {
        val vals = com.personal.fitlog.core.Engine.METRICS.map { m ->
            val v = com.personal.fitlog.core.Engine.scanValue(s, m.key)
            v?.toString() ?: ""
        }
        sb.appendLine((listOf(s.date, s.source) + vals + listOf(s.notes)).joinToString(",") { csvEsc(it) })
    }
    return sb.toString()
}
