package com.personal.fitlog.core

import com.personal.fitlog.core.plugin.BuiltinMarket
import com.personal.fitlog.core.plugin.PluginEnvelopeValidator
import com.personal.fitlog.core.plugin.PluginValidator
import com.personal.fitlog.core.plugin.SduiCatalog
import com.personal.fitlog.core.plugin.SduiComponent
import com.personal.fitlog.core.plugin.SduiScreen
import com.personal.fitlog.model.PluginEnvelope
import com.personal.fitlog.model.PluginPackage
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class G4PluginFoundationTest {
    private fun keyPair(): Pair<java.security.KeyPair, String> {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)
        return kp to pubB64
    }

    private fun sign(payload: String, kp: java.security.KeyPair): String {
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(kp.private)
        sig.update(payload.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(sig.sign())
    }

    private fun promptPack(id: String = "my_prompt_pack") = PluginPackage(
        id = id, name = "我的提示词包", version = "1.2.0", author = "tester", kind = "ai_prompt_pack",
        promptAddition = "回答时先给一个可执行的小步骤。"
    )

    private fun signedPack(
        base: PluginPackage = promptPack(),
        kp: java.security.KeyPair,
        pubB64: String,
        source: String = "official",
        minApp: Int = 20,
        perms: List<String> = listOf("prompt.append")
    ): PluginPackage {
        val sha = PluginEnvelopeValidator.packageSha256(base)
        val payload = PluginEnvelopeValidator.signingPayload(base.id, base.version, base.kind, sha, minApp, perms)
        val env = PluginEnvelope(
            pluginId = base.id, version = base.version, kind = base.kind,
            packageSha256 = sha, signature = if (source == "official") sign(payload, kp) else "selfsig",
            source = source, minAppVersionCode = minApp, permissions = perms, signedAtMs = 1000L
        )
        return base.copy(envelope = env)
    }

    @Test
    fun legacyCommunityPluginWithoutEnvelope_allowedWithWarning() {
        val p = promptPack("community_prompt_1")
        val res = PluginEnvelopeValidator.evaluate(p, appVersionCode = 31)
        assertFalse(res.verified)
        assertEquals(PluginEnvelopeValidator.TrustLevel.COMMUNITY_UNSIGNED, res.level)
        assertTrue(res.warnings.any { it.contains("未签名") })
        PluginValidator.validate(p, appVersionCode = 31)
    }

    @Test
    fun officialId_spoofRejected_butExactBuiltinOfficialAllowed() {
        val builtin = BuiltinMarket.all.first()
        val ok = PluginEnvelopeValidator.evaluate(builtin, appVersionCode = 31)
        assertEquals(PluginEnvelopeValidator.TrustLevel.OFFICIAL_BUILTIN, ok.level)
        PluginValidator.validate(builtin, 31)

        val spoofUnsigned = builtin.copy(name = "被篡改的官方插件", summary = "spoof")
        assertThrows(IllegalArgumentException::class.java) { PluginEnvelopeValidator.evaluate(spoofUnsigned, 31) }

        val spoofCommunity = builtin.copy(name = "spoof", envelope = PluginEnvelope(pluginId = builtin.id, version = builtin.version, kind = builtin.kind, source = "community", permissions = emptyList()))
        assertThrows(IllegalArgumentException::class.java) { PluginEnvelopeValidator.evaluate(spoofCommunity, 31) }
    }

    @Test
    fun officialSignedEnvelope_validAccepted_tamperWrongVersionBadPermissionRejected() {
        val (kp, pub) = keyPair()
        val signed = signedPack(kp = kp, pubB64 = pub)
        val res = PluginEnvelopeValidator.evaluate(signed, appVersionCode = 31, officialPublicKeySpkiB64 = pub)
        assertTrue(res.verified)
        assertEquals(PluginEnvelopeValidator.TrustLevel.OFFICIAL_SIGNED, res.level)
        // tampered content -> hash mismatch
        val tampered = signed.copy(summary = "tampered after signing")
        assertThrows(IllegalArgumentException::class.java) { PluginEnvelopeValidator.evaluate(tampered, 31, pub) }
        // host too old -> minAppVersionCode rejection
        assertThrows(IllegalArgumentException::class.java) { PluginEnvelopeValidator.evaluate(signed, appVersionCode = 19, officialPublicKeySpkiB64 = pub) }
        // invalid signature
        val badSig = signed.copy(envelope = signed.envelope!!.copy(signature = Base64.getEncoder().encodeToString("bad".toByteArray())))
        assertThrows(IllegalArgumentException::class.java) { PluginEnvelopeValidator.evaluate(badSig, 31, pub) }
        // forbidden permission (network/key not allowed)
        val (kp2, pub2) = keyPair()
        val badPerm = signedPack(kp = kp2, pubB64 = pub2, perms = listOf("prompt.append", "network.read"))
        assertThrows(IllegalArgumentException::class.java) { PluginEnvelopeValidator.evaluate(badPerm, 31, pub2) }
        // kind/permission mismatch
        val badKindPerm = signedPack(kp = kp2, pubB64 = pub2, perms = listOf("plans.write"))
        assertThrows(IllegalArgumentException::class.java) { PluginEnvelopeValidator.evaluate(badKindPerm, 31, pub2) }
        // envelope id/kind mismatch
        val mismatch = signed.copy(envelope = signed.envelope!!.copy(pluginId = "other_id"))
        assertThrows(IllegalArgumentException::class.java) { PluginEnvelopeValidator.evaluate(mismatch, 31, pub) }
        // official source signed with a key different from trust anchor -> rejected
        assertThrows(IllegalArgumentException::class.java) { PluginEnvelopeValidator.evaluate(signed, 31, officialPublicKeySpkiB64 = com.personal.fitlog.core.knowledge.KnowledgeTrust.PUBLIC_KEY_SPKI_B64) }
    }

    @Test
    fun sduiCatalog_onlyWhitelistedComponentsAndActions_noDirectWritesOrScripts() {
        assertTrue(SduiCatalog.actionAllowed("open_train"))
        assertTrue(SduiCatalog.actionAllowed("preview_add_plans"))
        assertFalse(SduiCatalog.actionAllowed("write_plans"))
        assertFalse(SduiCatalog.actionAllowed("delete_history"))
        assertFalse(SduiCatalog.actionAllowed("http_get"))
        assertTrue(SduiCatalog.isPreviewWriteAction("preview_log_meal"))
        assertFalse(SduiCatalog.isPreviewWriteAction("open_train"))

        val good = SduiScreen(id = "cycle_home", title = "周期记录卡片", components = listOf(
            SduiComponent(type = "section", id = "s1", text = "今日状态"),
            SduiComponent(type = "metric", id = "m1", label = "周期第几天", value = "12", unit = "天"),
            SduiComponent(type = "button", id = "b1", actionType = "open_train", actionLabel = "去训练", actionTarget = "train"),
            SduiComponent(type = "button", id = "b2", actionType = "preview_log_meal", actionLabel = "预览记餐", actionTarget = "lunch:light")
        ))
        assertTrue(SduiCatalog.validateScreen(good).isEmpty())

        val bad = good.copy(components = good.components + listOf(
            SduiComponent(type = "webview", id = "x1"),
            SduiComponent(type = "button", id = "x2", actionType = "write_plans", actionLabel = "直接写入", actionTarget = "p1"),
            SduiComponent(type = "button", id = "x3", actionType = "preview_add_plans", actionLabel = "缺目标"),
            SduiComponent(type = "button", id = "x4", actionType = "open_train", actionLabel = "脚本", actionTarget = "javascript:alert(1)"),
            SduiComponent(type = "button", id = "x5", actionLabel = "无动作")
        ))
        val errs = SduiCatalog.validateScreen(bad)
        assertTrue(errs.toString(), errs.any { it.contains("类型不在白名单") })
        assertTrue(errs.toString(), errs.any { it.contains("动作不在白名单") })
        assertTrue(errs.toString(), errs.any { it.contains("必须提供目标") })
        assertTrue(errs.toString(), errs.any { it.contains("脚本或外部 URL") })
        assertTrue(errs.toString(), errs.any { it.contains("必须声明白名单动作") })
        // duplicate ids + too many components + blank title
        val dup = SduiScreen(id = "p", title = "", components = List(45) { SduiComponent(type = "text", id = "same") })
        val derr = SduiCatalog.validateScreen(dup)
        assertTrue(derr.any { it.contains("id 重复") })
        assertTrue(derr.any { it.contains("上限") })
        assertTrue(derr.any { it.contains("标题") })
    }
}
