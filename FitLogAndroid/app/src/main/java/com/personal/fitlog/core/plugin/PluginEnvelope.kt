package com.personal.fitlog.core.plugin

import com.personal.fitlog.core.knowledge.KnowledgeTrust
import com.personal.fitlog.model.PluginEnvelope
import com.personal.fitlog.model.PluginPackage
import kotlinx.serialization.json.Json
import java.security.MessageDigest

/**
 * V2.15.0 (G4.1): plugin trust envelope foundation.
 * - Envelope is optional for backward-compatible community/local packages, but official plugin IDs are protected:
 *   a package claiming an official ID must either be the exact built-in official package or carry a valid official
 *   ECDSA P-256 signature (same trust chain as knowledge packs/updater).
 * - Package hash covers canonical PluginPackage JSON with envelope stripped, so tampering after signing is rejected.
 * - minAppVersionCode prevents installing packages built for a newer host; permissions are allowlisted per plugin kind.
 */
object PluginEnvelopeValidator {
    const val SCHEMA = "fitlog.plugin/v2"

    enum class TrustLevel { OFFICIAL_SIGNED, OFFICIAL_BUILTIN, COMMUNITY_SIGNED_UNVERIFIED, COMMUNITY_UNSIGNED, LOCAL_UNSIGNED }

    data class TrustResult(
        val level: TrustLevel,
        val verified: Boolean,
        val warnings: List<String>,
        val signingPayload: String = ""
    )

    /** Permission tokens a plugin may declare. Dangerous/network/key/data tokens are never allowed. */
    val ALLOWED_PERMISSIONS = setOf(
        "plans.write", "presets.write", "poster.read", "theme.read", "prompt.append",
        "tools.calc", "sdui.render", "sdui.action.preview", "sdui.action.navigate"
    )
    val FORBIDDEN_PERMISSION_HINTS = listOf("network", "internet", "http", "key", "secret", "history.write", "body.read", "all_data", "admin", "exec", "shell")

    fun kindAllowedPermissions(kind: String): Set<String> = when (kind) {
        "calculator" -> setOf("tools.calc")
        "plan_pack" -> setOf("plans.write", "sdui.action.preview")
        "meal_preset_pack" -> setOf("presets.write", "sdui.action.preview")
        "poster_theme" -> setOf("poster.read", "sdui.render")
        "theme_pack" -> setOf("theme.read", "sdui.render")
        "ai_prompt_pack" -> setOf("prompt.append")
        "cycle_tracker" -> setOf("sdui.render")
        "habit_tracker" -> setOf("sdui.render")
        "interval_timer" -> setOf("tools.calc")
        "recipe_pack" -> setOf("presets.write")
        "recovery_pack" -> emptySet()
        "home_card" -> emptySet()
        "report_block" -> emptySet()
        "sdui_screen" -> setOf("sdui.render", "sdui.action.preview", "sdui.action.navigate", "tools.calc")
        else -> emptySet()
    }

    fun canonicalPackageJson(pkg: PluginPackage): String {
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        return json.encodeToString(PluginPackage.serializer(), pkg.copy(envelope = null))
    }

    fun sha256Hex(text: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun packageSha256(pkg: PluginPackage): String = sha256Hex(canonicalPackageJson(pkg))

    fun signingPayload(pluginId: String, version: String, kind: String, packageSha256: String, minAppVersionCode: Int, permissions: List<String>): String =
        "$SCHEMA\npluginId=${pluginId.trim()}\nversion=${version.trim()}\nkind=${kind.trim()}\nsha256=${packageSha256.trim().lowercase()}\nminAppVersionCode=$minAppVersionCode\npermissions=${permissions.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")}"

    fun envelopePayload(pkg: PluginPackage): String {
        val env = pkg.envelope ?: return ""
        return signingPayload(pkg.id, pkg.version, pkg.kind, env.packageSha256, env.minAppVersionCode, env.permissions)
    }

    /**
     * Validate trust level. Throws IllegalArgumentException with a user-readable reason when the package must be rejected.
     * @param officialPublicKeySpkiB64 test hook; defaults to the embedded official public key.
     */
    fun evaluate(
        pkg: PluginPackage,
        appVersionCode: Int = Int.MAX_VALUE,
        officialPublicKeySpkiB64: String = KnowledgeTrust.PUBLIC_KEY_SPKI_B64
    ): TrustResult {
        val officialId = PluginValidator.isOfficialId(pkg.id)
        val env: PluginEnvelope? = pkg.envelope
        if (env == null) {
            if (officialId) {
                val official = BuiltinMarket.all.firstOrNull { it.id == pkg.id }
                if (official != null && canonicalPackageJson(PluginValidator.normalizeForKind(official)) == canonicalPackageJson(PluginValidator.normalizeForKind(pkg))) {
                    return TrustResult(TrustLevel.OFFICIAL_BUILTIN, verified = true, warnings = emptyList())
                }
                throw IllegalArgumentException("官方插件 ID「${pkg.id}」受保护：仅允许内置官方包或带有效官方签名的包安装/覆盖")
            }
            return TrustResult(TrustLevel.COMMUNITY_UNSIGNED, verified = false, warnings = listOf("未签名社区插件：请只安装可信来源，安装前确认权限与内容"))
        }
        require(env.schema == SCHEMA) { "插件信封 schema 不受支持（需要 $SCHEMA）" }
        require(env.pluginId == pkg.id && env.version == pkg.version && env.kind == pkg.kind) { "插件信封的 id/version/kind 与插件包不一致" }
        require(env.packageSha256.length == 64 && env.packageSha256.equals(packageSha256(pkg), ignoreCase = true)) { "插件包哈希校验失败：内容与签名信封不一致（可能被篡改）" }
        require(env.minAppVersionCode <= appVersionCode) { "该插件需要更新版本的 FitLog（最低 versionCode=${env.minAppVersionCode}，当前 $appVersionCode）" }
        require(env.permissions.size <= 12) { "插件声明的权限过多" }
        val permsLower = env.permissions.map { it.trim().lowercase() }
        env.permissions.forEach { raw ->
            val low = raw.trim().lowercase()
            require(low in ALLOWED_PERMISSIONS) { "插件声明了不允许的权限：$raw（插件不能联网、读取 Key 或直接改历史）" }
            require(FORBIDDEN_PERMISSION_HINTS.none { low == it || low.startsWith(it + ".") }) { "插件声明了禁止的高危权限：$raw" }
        }
        val kindAllowed = kindAllowedPermissions(pkg.kind)
        val badKindPerm = permsLower.firstOrNull { it !in kindAllowed }
        require(badKindPerm == null) { "插件类型 ${pkg.kind} 不允许声明权限：$badKindPerm" }
        require(env.source in setOf("official", "community", "local")) { "未知插件来源：${env.source}" }

        val payload = signingPayload(pkg.id, pkg.version, pkg.kind, env.packageSha256, env.minAppVersionCode, env.permissions)
        when (env.source) {
            "official" -> {
                if (!KnowledgeTrust.verifyEcdsaSha256(payload, env.signature, officialPublicKeySpkiB64)) {
                    throw IllegalArgumentException("官方插件签名校验失败：签名无效或插件内容已被修改")
                }
                return TrustResult(TrustLevel.OFFICIAL_SIGNED, verified = true, warnings = emptyList(), signingPayload = payload)
            }
            else -> {
                if (officialId) throw IllegalArgumentException("官方插件 ID「${pkg.id}」受保护：社区/本地来源不能使用官方 ID")
                if (env.source == "local") {
                    return TrustResult(TrustLevel.LOCAL_UNSIGNED, verified = false, warnings = listOf("本地插件：未经过官方签名验证"), signingPayload = payload)
                }
                return if (env.signature.isBlank()) {
                    TrustResult(TrustLevel.COMMUNITY_UNSIGNED, verified = false, warnings = listOf("未签名社区插件：请只安装可信来源，安装前确认权限与内容"), signingPayload = payload)
                } else {
                    TrustResult(TrustLevel.COMMUNITY_SIGNED_UNVERIFIED, verified = false, warnings = listOf("社区签名无法用官方信任链验证，按未验证社区插件处理"), signingPayload = payload)
                }
            }
        }
    }

    fun validate(pkg: PluginPackage, appVersionCode: Int = Int.MAX_VALUE, officialPublicKeySpkiB64: String = KnowledgeTrust.PUBLIC_KEY_SPKI_B64): TrustResult =
        evaluate(pkg, appVersionCode, officialPublicKeySpkiB64)
}
