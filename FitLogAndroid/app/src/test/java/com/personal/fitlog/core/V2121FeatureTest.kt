package com.personal.fitlog.core

import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.core.coach.AiTargetAdvisor
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.BodyScan
import com.personal.fitlog.model.UserProfile
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class V2121FeatureTest {
    private fun recompProfile() = UserProfile(
        gender = "male", heightCm = 175.0, age = 26,
        goalType = "减脂、增肌", goalTypes = listOf("减脂", "增肌"),
        weeklyDays = 3, trainingPlace = "居家哑铃", mealCount = 2,
        eveningSnack = "水果+零食", bedTime = "02:00", wakeTime = "11:00",
        dailyActivity = "久坐办公", assessmentDone = true
    )

    @Test
    fun multiGoal_fatLossPlusMuscleGain_isTreatedAsBodyRecomposition() {
        val state = AppState(
            userProfile = recompProfile(),
            bodyScans = listOf(BodyScan(id = "s", date = "2027-01-01", weightKg = 70.0, bmrKcal = 1650.0))
        )
        val s = AiTargetAdvisor.suggest(state)
        assertTrue(s.goalLabel.contains("身体重组"))
        assertTrue(s.goalAdjustDesc.contains("95%TDEE") || s.goalAdjustDesc.contains("维持热量"))
        // 95% of TDEE, not an aggressive 18% cut or 10% surplus
        assertTrue(s.trainKcal < s.tdee)
        assertTrue(s.trainKcal > s.tdee * 0.90)
        assertEquals(140, s.trainProteinG) // 2.0 g/kg for recomposition
        assertEquals(132, s.restProteinG)
        assertTrue(s.basis.any { it.contains("多目标组合") || it.contains("身体重组") })
        assertTrue(s.safetyNote.contains("身体重组"))
        assertTrue(s.mealDistribution.contains("2 餐"))
    }

    @Test
    fun legacySingleGoal_migratesToGoalTypes_andPromptMentionsRecomposition() {
        val old = AppState(
            lastAppVersionCode = 27,
            userProfile = UserProfile(goalType = "减脂+增肌", goalTypes = emptyList())
        )
        val n = LogicV2.normalize(old, 28)
        assertEquals(listOf("减脂", "增肌"), n.userProfile.goalTypes)
        assertEquals("减脂、增肌", n.userProfile.goalType)
        val root = JSONObject(AiCoachEngine.buildContextSummary(n, null, 1000L))
        val arr = root.getJSONObject("profile").getJSONArray("goalTypes")
        assertEquals(2, arr.length())
        assertEquals("减脂", arr.getString(0))
        assertEquals("增肌", arr.getString(1))
        val sys = AiCoachEngine.buildSystemPrompt("SKILL")
        assertTrue(sys.contains("身体重组"))
        assertTrue(sys.contains("goalTypes"))
    }
}
