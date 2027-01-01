package com.personal.fitlog.data.update

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.personal.fitlog.BuildConfig
import com.personal.fitlog.core.update.EditionInfo
import com.personal.fitlog.core.update.LatestRelease
import com.personal.fitlog.core.update.UpdateChecker
import com.personal.fitlog.core.update.UpdateManifest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** 更新弹窗/流程的 UI 状态。 */
sealed interface UpdateState {
    data object Hidden : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentName: String) : UpdateState
    data class Available(val release: LatestRelease, val edition: EditionInfo, val editionKey: String) : UpdateState
    data class Downloading(val release: LatestRelease, val edition: EditionInfo, val percent: Int) : UpdateState
    data class Ready(val release: LatestRelease, val edition: EditionInfo, val file: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

/**
 * 应用内更新器（v2.3.4+）：
 * 拉取服务器静态 update.json → 比较 versionCode → 下载 APK 到应用私有目录 →
 * SHA-256 + 发布证书指纹双校验 → 通过 FileProvider 调起系统安装器（同签名覆盖，数据保留）。
 *
 * 设计为应用级单例（FitApplication 持有），用独立 Scope，旋转/切页面不中断下载。
 * 不做静默安装：Android 非系统应用必须由用户在系统安装器确认。
 */
class UpdateManager(private val app: Application) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Hidden)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var lastAvailable: UpdateState.Available? = null

    fun dismiss() {
        // 下载中不允许误关；其它状态关闭弹窗。
        if (_state.value !is UpdateState.Downloading) _state.value = UpdateState.Hidden
    }

    /** manual=true 时展示检查中/已是最新/错误；自动静默检查只在有新版时弹窗。 */
    fun checkForUpdate(manual: Boolean) {
        if (_state.value is UpdateState.Downloading || _state.value is UpdateState.Checking) return
        scope.launch {
            if (manual) _state.value = UpdateState.Checking
            try {
                val manifest = withContext(Dispatchers.IO) { fetchManifest() }
                val picked = UpdateChecker.selectUpdate(manifest, BuildConfig.APP_EDITION, BuildConfig.VERSION_CODE)
                if (picked == null) {
                    if (manual) _state.value = UpdateState.UpToDate(BuildConfig.VERSION_NAME)
                    else _state.value = UpdateState.Hidden
                } else {
                    val (release, edition) = picked
                    val available = UpdateState.Available(release, edition, BuildConfig.APP_EDITION)
                    lastAvailable = available
                    _state.value = available
                }
            } catch (t: Throwable) {
                if (manual) _state.value = UpdateState.Error(friendlyMessage(t))
                else _state.value = UpdateState.Hidden
            }
        }
    }

    /** 错误弹窗的「重试」：下载阶段失败则续下载，检查阶段失败则重新检查。 */
    fun retry() {
        val av = lastAvailable
        if (av != null) startDownload() else checkForUpdate(manual = true)
    }

    fun startDownload() {
        val available = lastAvailable ?: (_state.value as? UpdateState.Available)
        if (available == null) {
            _state.value = UpdateState.Error("更新信息已失效，请重新检查更新。")
            return
        }
        val (release, edition) = available
        _state.value = UpdateState.Downloading(release, edition, 0)
        scope.launch {
            var tmpFile: File? = null
            try {
                val dir = File(app.filesDir, DIR).apply { mkdirs() }
                val safeName = edition.fileName.ifBlank { "FitLog-update.apk" }
                val target = File(dir, safeName)
                val tmp = File(dir, "$safeName.tmp")
                tmpFile = tmp
                if (tmp.exists()) tmp.delete()

                val url = resolveUrl(MANIFEST_URL, edition.apkPath)
                withContext(Dispatchers.IO) {
                    downloadToFile(url, tmp, edition.sizeBytes) { percent ->
                        _state.value = UpdateState.Downloading(release, edition, percent)
                    }
                }

                val actualHash = withContext(Dispatchers.IO) { UpdateChecker.sha256(tmp) }
                if (!UpdateChecker.hashEquals(edition.sha256, actualHash)) {
                    tmp.delete()
                    throw IOException("安装包校验失败（SHA-256 不一致），为安全起见已阻止安装，请重试。")
                }
                if (!verifySignerCertificate(tmp)) {
                    tmp.delete()
                    throw IOException("安装包签名与官方发布证书不一致，已阻止安装。")
                }

                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                _state.value = UpdateState.Ready(release, edition, target)
            } catch (t: Throwable) {
                tmpFile?.let { runCatching { if (it.exists()) it.delete() } }
                _state.value = UpdateState.Error(friendlyMessage(t))
            }
        }
    }

    /** 调起系统安装器；若未授予「安装未知应用」权限，先跳到授权页，授权后再次点击安装即可。 */
    fun install(apk: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !app.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${app.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { app.startActivity(settingsIntent) }
            return
        }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { app.startActivity(intent) }
    }

    // ---------------- internals ----------------

    private fun fetchManifest(): UpdateManifest {
        val request = Request.Builder()
            .url(MANIFEST_URL)
            .header("Cache-Control", "no-cache")
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("更新服务器返回 ${resp.code}")
            val text = resp.body?.string().orEmpty()
            return UpdateChecker.parse(text)
        }
    }

    private fun downloadToFile(url: String, tmp: File, expectedSize: Long, onPercent: (Int) -> Unit) {
        val request = Request.Builder().url(url).build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("下载失败（HTTP ${resp.code}）")
            val body = resp.body ?: throw IOException("下载响应为空")
            val total = body.contentLength().takeIf { it > 0 } ?: expectedSize
            var lastPercent = -1
            body.byteStream().use { input ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var readTotal = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n <= 0) break
                        output.write(buffer, 0, n)
                        readTotal += n
                        if (total > 0) {
                            val p = ((readTotal * 100) / total).toInt().coerceIn(0, 99)
                            if (p != lastPercent) {
                                lastPercent = p
                                onPercent(p)
                            }
                        }
                    }
                    output.flush()
                }
            }
        }
        onPercent(100)
    }

    private fun resolveUrl(base: String, relativeOrAbsolute: String): String =
        runCatching { java.net.URI(base).resolve(relativeOrAbsolute).toString() }
            .getOrDefault(relativeOrAbsolute)

    /** 校验下载 APK 的签名证书 SHA-256 是否等于官方发布证书指纹（与 package_release.py 同一把 key）。 */
    private fun verifySignerCertificate(apk: File): Boolean {
        return try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                PackageManager.GET_SIGNING_CERTIFICATES
            else
                @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
            @Suppress("DEPRECATION")
            val info = app.packageManager.getPackageArchiveInfo(apk.absolutePath, flags) ?: return false
            val signatureBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = info.signingInfo ?: return false
                val signatures = when {
                    signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners
                    else -> signingInfo.signingCertificateHistory
                }
                signatures?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
            val bytes = signatureBytes ?: return false
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val hex = digest.joinToString("") { "%02x".format(it) }
            hex.equals(EXPECTED_CERT_SHA256, ignoreCase = true)
        } catch (_: Throwable) {
            false
        }
    }

    private fun friendlyMessage(t: Throwable): String =
        t.message?.takeIf { it.isNotBlank() } ?: "网络或存储异常，请稍后重试。"

    companion object {
        const val DIR = "update"
        const val MANIFEST_URL = "https://ybxs887.cn/fitlog/update.json"
        const val EXPECTED_CERT_SHA256 = "bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41"
    }
}
