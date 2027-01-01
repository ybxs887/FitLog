package com.personal.fitlog.core

import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.BodyScan
import com.personal.fitlog.model.UserProfile
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class V2100FeatureTest {
    private fun fullProfile() = UserProfile(
        nickname = "秘密昵称",
        gender = "male", heightCm = 175.0, age = 26,
        bioGoal = "增肌塑形",
        wakeTime = "11:00", workoutTime = "17:30", bedTime = "02:00",
        mealCount = 2, mealRhythmNote = "12:00 午餐、19:30 晚餐、22:30 水果或少量零食",
        eveningSnack = "水果+零食",
        goalType = "增肌", trainingLevel = "新手", weeklyDays = 3, trainingPlace = "居家哑铃",
        injuryNote = "右膝深蹲不适", dietPreference = "乳糖不耐",
        assessmentDone = true, assessmentUpdatedAtMs = 123L
    )

    @Test
    fun contextSummary_includesRhythmSelfAssessmentAndFullBodyScan_withoutNicknameOrKeys() {
        val state = AppState(
            userProfile = fullProfile(),
            bodyScans = listOf(
                BodyScan(
                    id = "s1", date = "2026-12-31", weightKg = 70.0, bmi = 22.9, bodyFatPct = 18.0,
                    bodyFatKg = 12.6, skeletalMuscleKg = 31.0, muscleMassKg = 33.0, fatFreeMassKg = 57.4,
                    visceralFat = 5.0, bodyWaterKg = 40.2, inorganicSaltKg = 3.1, proteinKg = 12.0,
                    bmrKcal = 1650.0, whr = 0.86, healthScore = 82, physicalAge = 24, source = "T6100"
                )
            )
        )
        val root = JSONObject(AiCoachEngine.buildContextSummary(state, null, 1000L))
        val p = root.getJSONObject("profile")
        assertEquals("02:00", p.getString("bedTime"))
        assertEquals("11:00", p.getString("wakeTime"))
        assertEquals("17:30", p.getString("workoutTime"))
        assertEquals(2, p.getInt("mealCount"))
        assertEquals("水果+零食", p.getString("eveningSnack"))
        assertEquals("增肌", p.getString("goalType"))
        assertEquals("新手", p.getString("trainingLevel"))
        assertEquals(3, p.getInt("weeklyDays"))
        assertEquals("居家哑铃", p.getString("trainingPlace"))
        assertEquals("右膝深蹲不适", p.getString("injuryNote"))
        assertEquals("乳糖不耐", p.getString("dietPreference"))
        assertTrue(p.getBoolean("assessmentDone"))
        assertTrue(p.getString("mealRhythmNote").contains("水果"))
        val scan = root.getJSONArray("recentBodyScans").getJSONObject(0)
        assertEquals("T6100", scan.getString("source"))
        assertEquals(12.6, scan.getDouble("bodyFatKg"), 0.001)
        assertEquals(5.0, scan.getDouble("visceralFat"), 0.001)
        assertEquals(1650.0, scan.getDouble("bmrKcal"), 0.001)
        assertEquals(82, scan.getInt("healthScore"))
        val raw = root.toString()
        assertFalse("nickname must never leak into AI context", raw.contains("秘密昵称"))
    }

    @Test
    fun systemPrompt_andOfflineProposal_explicitlyCitePersonalRhythmAndProfile() {
        val state = AppState(userProfile = fullProfile())
        val sys = AiCoachEngine.buildSystemPrompt("SKILL")
        assertTrue(sys.contains("个人节律使用规则"))
        assertTrue(sys.contains("参考了你的节律"))
        assertTrue(sys.contains("个人画像使用规则"))
        assertTrue(sys.contains("参考了你的画像"))
        val proposal = AiCoachEngine.offlineProposal(state, emptyList(), "今天练什么", 1000L)
        assertTrue(proposal.summary.contains("参考了你的节律"))
        assertTrue(proposal.analysis.contains("02:00 入睡"))
        assertTrue(proposal.analysis.contains("2 顿正餐") || proposal.analysis.contains("2 餐"))
        assertTrue(proposal.nutritionTips.any { it.contains("2 餐") })
    }

    @Test
    fun oldProfileJsonWithoutAssessmentFields_decodesWithSafeDefaults() {
        val p = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }
            .decodeFromString(UserProfile.serializer(), """{"nickname":"老用户","wakeTime":"08:00"}""")
        assertEquals("02:00", p.bedTime)
        assertEquals(3, p.mealCount)
        assertEquals("健身房", p.trainingPlace)
        assertFalse(p.assessmentDone)
    }
}
