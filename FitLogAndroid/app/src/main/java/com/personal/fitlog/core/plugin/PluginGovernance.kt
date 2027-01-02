package com.personal.fitlog.core.plugin

import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.PluginPackage
import com.personal.fitlog.model.PluginReportEntry
import com.personal.fitlog.model.PluginRevocationEntry
import com.personal.fitlog.model.PluginRevocationList
import com.personal.fitlog.model.PluginSubmission
import kotlinx.serialization.json.Json

/**
 * V2.16.0 (G4.3): plugin governance — market-pushed revocation & rollback + developer submission bundle.
 * - Revocations are advisory data pushed by the official market JSON (`market/revocations.json`).
 *   `block` entries disable and prevent (re)install of matching plugin versions; `warn` entries only surface a warning.
 *   Entries match by pluginId + exact version list (empty versions = all versions). First `block` wins over `warn`.
 * - Rollback keeps one previous package snapshot per plugin (AppState.pluginRollbacks), so a bad update can be undone
 *   locally even if the previous version is no longer in the market catalog.
 * - Submissions are canonical plugin JSON + package SHA-256 + review checks/warnings for manual review or repo publishing.
 */
object PluginRevocationPolicy {
    const val SCHEMA = "fitlog.plugin.revocations/v1"
    val SEVERITIES = setOf("block", "warn")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun parse(text: String): PluginRevocationList = json.decodeFromString(PluginRevocationList.serializer(), text)

    fun validateEntries(entries: List<PluginRevocationEntry>): List<String> {
        val errors = ArrayList<String>()
        if (entries.size > 500) errors += "吊销条目不能超过 500 条"
        for (e in entries) {
            if (!Regex("^[a-z0-9_]{2,40}$").matches(e.pluginId)) errors += "吊销条目插件 ID 不合法：${e.pluginId}"
            if (e.severity !in SEVERITIES) errors += "吊销条目严重级别不合法：${e.pluginId} -> ${e.severity}"
            if (e.reason.isBlank() || e.reason.length > 120) errors += "吊销原因须为 1~120 字：${e.pluginId}"
            if (e.message.length > 240) errors += "吊销说明不能超过 240 字：${e.pluginId}"
            if (e.versions.size > 50 || e.versions.any { it.isBlank() || it.length > 16 }) errors += "吊销版本列表不合法：${e.pluginId}"
            if (e.rollbackToVersion.length > 16) errors += "建议回滚版本过长：${e.pluginId}"
        }
        return errors
    }

    fun sanitizeEntries(entries: List<PluginRevocationEntry>): List<PluginRevocationEntry> =
        entries.map { e ->
            e.copy(
                pluginId = e.pluginId.trim().take(40),
                versions = e.versions.map { it.trim().take(16) }.filter { it.isNotEmpty() }.distinct().take(50),
                severity = e.severity.trim().lowercase().take(10).let { if (it == "warn") "warn" else "block" },
                reason = e.reason.trim().take(120),
                message = e.message.trim().take(240),
                revokedAt = e.revokedAt.trim().take(32),
                rollbackToVersion = e.rollbackToVersion.trim().take(16)
            )
        }.filter { it.pluginId.isNotEmpty() && Regex("^[a-z0-9_]{2,40}$").matches(it.pluginId) && it.reason.isNotEmpty() }.take(500)

    /** Matching revocation for a plugin/version; `block` takes priority over `warn` (both keep input order). */
    fun matchingEntry(pluginId: String, version: String, entries: List<PluginRevocationEntry>): PluginRevocationEntry? {
        val hits = entries.filter { it.pluginId == pluginId && (it.versions.isEmpty() || version in it.versions) }
        return hits.firstOrNull { it.severity == "block" } ?: hits.firstOrNull()
    }

    fun isBlocked(pkg: PluginPackage, entries: List<PluginRevocationEntry>): Boolean =
        matchingEntry(pkg.id, pkg.version, entries)?.severity == "block"

    /**
     * Applies market revocations to state: persists the sanitized list, disables installed `block` packages
     * (resets active plugin theme skin if it was disabled) while keeping their user data intact for rollback/export.
     */
    fun enforceRevocations(state: AppState, entries: List<PluginRevocationEntry> = state.pluginRevocations): AppState {
        val clean = sanitizeEntries(entries)
        var themeReset = false
        val mapped = state.installedPlugins.map { p ->
            val e = matchingEntry(p.id, p.version, clean)
            if (e?.severity == "block" && p.enabled) {
                if (p.kind == "theme_pack" && state.settings.themeSkin == "plugin:${p.id}") themeReset = true
                p.copy(enabled = false)
            } else p
        }
        val settings = if (themeReset) state.settings.copy(themeSkin = "cream") else state.settings
        return state.copy(pluginRevocations = clean, installedPlugins = mapped, settings = settings)
    }

    /** Keeps only valid rollback snapshots for currently installed plugins (one per plugin, capped at 30). */
    fun sanitizeRollbacks(snapshots: Map<String, PluginPackage>, installed: List<PluginPackage>): Map<String, PluginPackage> {
        val installedIds = installed.map { it.id }.toSet()
        val out = LinkedHashMap<String, PluginPackage>()
        for ((key, pkg) in snapshots) {
            if (key !in installedIds || pkg.id != key) continue
            val clean = runCatching {
                val n = PluginValidator.normalizeForKind(pkg)
                PluginValidator.validate(n)
                n
            }.getOrNull() ?: continue
            out[key] = clean
            if (out.size >= 30) break
        }
        return out
    }
}

object PluginSubmissionPolicy {
    const val SCHEMA = "fitlog.plugin.submission/v1"
    val PLATFORMS = setOf("android", "ios")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    /**
     * Builds a publishable submission bundle from a raw plugin package: normalizes, runs official validator + trust policy,
     * computes canonical package SHA-256 and summarizes review checks/warnings. Throws IllegalArgumentException on invalid/blocked packages.
     */
    fun build(pkg: PluginPackage, appVersionCode: Int = Int.MAX_VALUE, nowMs: Long = System.currentTimeMillis()): PluginSubmission {
        val clean = PluginValidator.normalizeForKind(pkg)
        PluginValidator.validate(clean, appVersionCode)
        val review = PluginReviewPolicy.assess(clean, appVersionCode)
        require(review.level != "blocked") { "审核未通过：${review.headline}${review.warnings.firstOrNull()?.let { "（$it）" } ?: ""}" }
        val sha = PluginEnvelopeValidator.packageSha256(clean)
        val checks = (listOf(
            when (review.level) {
                "verified" -> "官方/可信来源：可直接进入市场审核"
                else -> "第三方/未签名：需要人工审核来源与内容"
            },
            "包 SHA-256 已计算，投稿后内容改动会导致哈希不匹配"
        ) + review.checks).distinct().take(12)
        return PluginSubmission(
            schema = SCHEMA,
            submissionId = "sub_${sha.take(16)}",
            pluginId = clean.id,
            name = clean.name,
            version = clean.version,
            kind = clean.kind,
            author = clean.author,
            packageSha256 = sha,
            platforms = listOf("android"),
            reviewLevel = review.level,
            reviewHeadline = review.headline,
            checks = checks,
            warnings = review.warnings.take(8),
            submittedAtMs = nowMs,
            packageJson = PluginEnvelopeValidator.canonicalPackageJson(clean)
        )
    }

    fun toPrettyJson(s: PluginSubmission): String = json.encodeToString(PluginSubmission.serializer(), s)

    fun parse(jsonText: String): PluginSubmission = json.decodeFromString(PluginSubmission.serializer(), jsonText)
}

/**
 * V2.16.0 (G4.3): local plugin complaint/report policy (no account, no automatic upload).
 * Reports are stored only on-device in AppState.pluginReports (bounded), and can be copied as text for manual
 * submission to the maintainer / complaint channel. Revocation/takedown remains authoritative on the market side.
 */
object PluginReportPolicy {
    const val MAX_REPORTS = 50
    val REASONS = listOf("恶意/越权", "侵权/抄袭", "虚假宣传", "功能异常", "内容不适", "其他")
    private val ID_RE = Regex("^[a-z0-9_]{2,40}$")

    fun buildReport(
        pkg: PluginPackage,
        version: String = pkg.version,
        reason: String,
        detail: String,
        nowMs: Long = System.currentTimeMillis()
    ): PluginReportEntry {
        require(reason in REASONS) { "举报原因不在可选范围内" }
        val cleanDetail = detail.trim().replace(Regex("\\s+"), " ").take(200)
        val sha = runCatching {
            PluginEnvelopeValidator.packageSha256(PluginValidator.normalizeForKind(pkg))
        }.getOrDefault("")
        return PluginReportEntry(
            id = "rep_${nowMs}_${sha.take(6).ifBlank { "nohash" }}",
            pluginId = pkg.id.trim().take(40),
            pluginName = pkg.name.trim().take(40),
            version = version.trim().take(16),
            kind = pkg.kind.trim().take(32),
            packageSha256 = sha,
            reason = reason,
            detail = cleanDetail,
            createdAtMs = nowMs,
            source = "local"
        )
    }

    fun validateReport(e: PluginReportEntry): List<String> {
        val errors = ArrayList<String>()
        if (e.id.isBlank() || e.id.length > 80) errors += "举报记录 ID 不合法"
        if (!ID_RE.matches(e.pluginId)) errors += "举报插件 ID 不合法：${e.pluginId}"
        if (e.pluginName.isBlank() || e.pluginName.length > 40) errors += "举报插件名称不合法"
        if (e.version.isBlank() || e.version.length > 16) errors += "举报版本不合法"
        if (e.reason !in REASONS) errors += "举报原因不在可选范围内：${e.reason}"
        if (e.detail.length > 200) errors += "举报补充说明不能超过 200 字"
        if (e.packageSha256.isNotEmpty() && !Regex("^[0-9a-f]{64}$").matches(e.packageSha256)) errors += "举报包哈希格式不合法"
        if (e.createdAtMs < 0L) errors += "举报时间不合法"
        return errors
    }

    fun sanitizeReports(reports: List<PluginReportEntry>): List<PluginReportEntry> =
        reports.map { e ->
            e.copy(
                id = e.id.trim().take(80),
                pluginId = e.pluginId.trim().take(40),
                pluginName = e.pluginName.trim().take(40),
                version = e.version.trim().take(16),
                kind = e.kind.trim().take(32),
                packageSha256 = e.packageSha256.trim().lowercase().take(64),
                reason = e.reason.trim().take(20),
                detail = e.detail.trim().replace(Regex("\\s+"), " ").take(200),
                source = "local"
            )
        }.filter { validateReport(it).isEmpty() }.distinctBy { it.id }.take(MAX_REPORTS)

    /** Human-readable copyable report text (for manual submission to maintainer / repo issue / complaint channel). */
    fun reportToText(e: PluginReportEntry): String = buildString {
        appendLine("FitLog 插件举报记录（本机生成，未自动上传）")
        appendLine("记录 ID：${e.id}")
        appendLine("插件：${e.pluginName}（${e.pluginId}） v${e.version} · 类型 ${e.kind}")
        if (e.packageSha256.isNotBlank()) appendLine("包 SHA-256：${e.packageSha256}")
        appendLine("举报原因：${e.reason}")
        if (e.detail.isNotBlank()) appendLine("补充说明：${e.detail}")
        appendLine("记录时间(ms)：${e.createdAtMs}")
    }.trim()

    fun reportsToText(reports: List<PluginReportEntry>): String =
        reports.joinToString("\n\n---\n\n") { reportToText(it) }
}
