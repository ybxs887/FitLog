package com.personal.fitlog.core.update

import kotlinx.serialization.Serializable

/**
 * 服务器静态更新清单（与 server/update.json 的 `fitlog.update/v1` 对应）。
 * 设计为平台无关的纯数据，未来 iOS / KMP 也可复用解析与版本比较逻辑。
 */
@Serializable
data class UpdateManifest(
    val schema: String = "",
    val channel: String = "stable",
    val updatedAt: String = "",
    val latest: LatestRelease? = null
)

@Serializable
data class LatestRelease(
    val versionCode: Int = 0,
    val versionName: String = "",
    val minSupportVersionCode: Int = 0,
    val force: Boolean = false,
    val releaseNotes: List<String> = emptyList(),
    /** key = 版本渠道（owner / friend），value = 该渠道安装包信息 */
    val editions: Map<String, EditionInfo> = emptyMap()
)

@Serializable
data class EditionInfo(
    val fileName: String = "",
    /** 相对 update.json 所在目录的路径，如 apk/FitLog-v2.3.4-owner.apk */
    val apkPath: String = "",
    val sha256: String = "",
    val sizeBytes: Long = 0L
)
