package com.personal.fitlog.core

import com.personal.fitlog.ai.AiClient
import com.personal.fitlog.model.AppSettings
import com.personal.fitlog.model.AppState
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class V270FeatureTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun publicTrial_isEnabledByDefault_withDeepseekFlashAndHalfYuanBudget() {
        val s = AppSettings()
        assertTrue("public trial must be ON by default for new installs", s.aiTrialMode)
        assertEquals("deepseek-flash", s.aiModel)
        assertEquals(0.5, s.aiTrialRemainingFen, 0.0001)
        assertEquals("https://ybxs887.cn/ai-gateway", s.aiTrialUrl)
        assertTrue(s.aiTrialBaiduLimit >= 30)
        assertTrue(AiClient().trialReady(s))
    }

    @Test
    fun oldSettingsJsonWithoutTrialFields_decodesToTrialOn() {
        val s = json.decodeFromString(AppSettings.serializer(), """{"aiUrl":"https://api.deepseek.com/v1/chat/completions"}""")
        assertTrue(s.aiTrialMode)
        assertEquals(0.5, s.aiTrialRemainingFen, 0.0001)
    }

    @Test
    fun upgradeFromV26_withoutOwnKey_autoEnablesTrialOnce() {
        val old = AppState(
            lastAppVersionCode = 19,
            settings = AppSettings(aiTrialMode = false, aiTrialExplicitOff = false, aiTrialInstallId = "", aiTrialRemainingFen = -1.0, aiKey = "")
        )
        val n = LogicV2.normalize(old, 20)
        assertTrue(n.settings.aiTrialMode)
        assertEquals(0.5, n.settings.aiTrialRemainingFen, 0.0001)

        // Once the user explicitly turns it off, later loads/normalizations must respect that choice.
        val turnedOff = n.copy(lastAppVersionCode = 20, settings = n.settings.copy(aiTrialMode = false, aiTrialExplicitOff = true))
        assertFalse(LogicV2.normalize(turnedOff, 20).settings.aiTrialMode)
    }

    @Test
    fun upgradeFromV26_withOwnKey_keepsOwnKeyMode_andExplicitOffIsRespected() {
        val withKey = AppState(
            lastAppVersionCode = 19,
            settings = AppSettings(aiTrialMode = false, aiTrialExplicitOff = false, aiKey = "sk-existing-key")
        )
        assertFalse(LogicV2.normalize(withKey, 20).settings.aiTrialMode)

        val explicitOff = AppState(
            lastAppVersionCode = 19,
            settings = AppSettings(aiTrialMode = false, aiTrialExplicitOff = true, aiKey = "")
        )
        assertFalse(LogicV2.normalize(explicitOff, 20).settings.aiTrialMode)
    }

    @Test
    fun posterThemeSelection_roundTripsAndOldJsonDefaultsEmpty() {
        val s = json.decodeFromString(AppSettings.serializer(), """{"aiUrl":"https://api.deepseek.com/v1/chat/completions"}""")
        assertEquals("", s.posterThemeId)
        val saved = s.copy(posterThemeId = "pub_poster_mint")
        val raw = json.encodeToString(AppSettings.serializer(), saved)
        val restored = json.decodeFromString(AppSettings.serializer(), raw)
        assertEquals("pub_poster_mint", restored.posterThemeId)
        assertEquals("deepseek-flash", restored.aiModel)
    }

    @Test
    fun currentVersionUserTurningTrialOff_isNotAutoReenabled() {
        val current = AppState(
            lastAppVersionCode = 20,
            settings = AppSettings(aiTrialMode = false, aiTrialExplicitOff = false, aiKey = "")
        )
        assertFalse(LogicV2.normalize(current, 20).settings.aiTrialMode)
    }
}
