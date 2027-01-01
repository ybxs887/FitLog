package com.personal.fitlog.core.update

import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * 更新清单解析、渠道选择、版本比较与安装包哈希。
 * 全部为纯 JVM 逻辑（仅用 java.io / java.security），可直接跑单元测试，不依赖 Android Framework。
 */
object UpdateChecker {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(manifestJson: String): UpdateManifest =
        json.decodeFromString(UpdateManifest.serializer(), manifestJson)

    /**
     * 返回需要更新的（版本信息, 当前渠道包信息）；当前版本已 >= 清单版本、或缺少包信息时返回 null。
     * 渠道优先精确匹配（owner/friend），找不到时回退 owner，再回退任意一个渠道。
     */
    fun selectUpdate(
        manifest: UpdateManifest,
        edition: String,
        currentVersionCode: Int
    ): Pair<LatestRelease, EditionInfo>? {
        val release = manifest.latest ?: return null
        if (release.versionCode <= currentVersionCode) return null
        val editionInfo = release.editions[edition]
            ?: release.editions["owner"]
            ?: release.editions.values.firstOrNull()
            ?: return null
        if (editionInfo.apkPath.isBlank() || editionInfo.sha256.isBlank()) return null
        return release to editionInfo
    }

    /** 计算文件 SHA-256（小写 hex）。 */
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buffer)
                if (n <= 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().toHex()
    }

    /** 比较两个 hex 哈希是否一致（忽略大小写与首尾空白）。 */
    fun hashEquals(expected: String, actual: String): Boolean =
        expected.trim().equals(actual.trim(), ignoreCase = true)

    private fun ByteArray.toHex(): String {
        val chars = "0123456789abcdef".toCharArray()
        val out = CharArray(size * 2)
        forEachIndexed { i, b ->
            val v = b.toInt() and 0xFF
            out[i * 2] = chars[v ushr 4]
            out[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(out)
    }
}
