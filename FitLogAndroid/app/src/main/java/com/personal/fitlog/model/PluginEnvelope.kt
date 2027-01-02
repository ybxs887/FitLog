package com.personal.fitlog.model

import kotlinx.serialization.Serializable

/**
 * V2.15.0 (G4.1): optional plugin trust envelope.
 * - source: official (must carry valid official ECDSA P-256 signature) | community | local
 * - packageSha256: SHA-256 of canonical PluginPackage JSON with envelope stripped (tamper detection)
 * - permissions: closed allowlist tokens (see PluginEnvelopeValidator.ALLOWED_PERMISSIONS); no network/key/history access
 * - minAppVersionCode: minimum host versionCode required to install
 * Backward compatible: legacy plugins without envelope decode with null and are treated as unsigned community/local.
 */
@Serializable
data class PluginEnvelope(
    val schema: String = "fitlog.plugin/v2",
    val pluginId: String = "",
    val version: String = "",
    val kind: String = "",
    val packageSha256: String = "",
    val signature: String = "",
    val source: String = "community", // official | community | local
    val minAppVersionCode: Int = 0,
    val permissions: List<String> = emptyList(),
    val signedAtMs: Long = 0L
)
