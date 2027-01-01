package com.personal.fitlog.core

import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.core.coach.AiTargetAdvisor
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.BodyScan
import com.personal.fitlog.model.UserProfile
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class V2120FeatureTest {
    private fun profile(goal: String = "增肌") = UserProfile(
        gender = "male", heightCm = 175.0, age = 26, goalType = goal,
        trainingLevel = "新手", weeklyDays = 3, trainingPlace = "居家哑铃",
        mealCount = 2, eveningSnack = "水果+零食", bedTime = "02:00", wakeTime = "11:00",
        dailyActivity = "久坐办公", sleepQuality = "经常熬夜", dietContext = "外卖为主",
        assessmentDone = true
    )

    @Test
    fun targetSuggestion_muscleGain_usesProfileBodyScanAndTwoMealRhythm() {
        val state = AppState(
            userProfile = profile("增肌"),
            bodyScans = listOf(BodyScan(id = "s", date = "2027-01-01", weightKg = 70.0, bmrKcal = 1650.0))
        )
        val s = AiTargetAdvisor.suggest(state)
        assertEquals(70.0, s.weightKg, 0.01)
        assertEquals(1650.0, s.bmr, 0.01)
        assertTrue(s.activityFactor in 1.25..1.35)
        assertTrue("muscle gain should be above TDEE", s.trainKcal > s.tdee)
        assertTrue(s.trainKcal > s.restKcal)
        assertEquals(126, s.trainProteinG)
        assertEquals(118, s.restProteinG)
        assertTrue(s.mealDistribution.contains("2 餐"))
        assertTrue(s.mealDistribution.contains("水果+零食"))
        assertTrue(s.basis.any { it.contains("久坐办公") })
        assertTrue(s.basis.any { it.contains("最近体测") })
        assertTrue(s.safetyNote.isNotBlank())
    }

    @Test
    fun targetSuggestion_fatLoss_neverDropsBelowBmrFloor_andFallsBackWeightWhenNoScan() {
        val p = profile("减脂").copy(dailyActivity = "久坐办公", weeklyDays = 1)
        val state = AppState(userProfile = p, bodyScans = listOf(BodyScan(id = "s", date = "2027-01-01", weightKg = 80.0, bmrKcal = 1600.0)))
        val s = AiTargetAdvisor.suggest(state)
        assertTrue("train kcal must respect BMR floor", s.trainKcal >= (1600.0 * 1.05).toInt())
        assertEquals(160, s.trainProteinG)
        assertTrue(s.safetyNote.contains("不建议低于 BMR") || s.safetyNote.contains("极端节食"))

        val noScan = AiTargetAdvisor.suggest(AppState(userProfile = profile("健康")))
        assertTrue(noScan.weightKg > 40.0)
        assertTrue(noScan.weightSource.contains("BMI 22"))
        assertTrue(noScan.basis.any { it.contains("Mifflin") })
    }

    @Test
    fun contextSummary_includesNewAssessmentFields() {
        val state = AppState(userProfile = profile("增肌").copy(targetWeightKg = 74.0, trainingNote = "不喜欢波比跳"))
        val root = JSONObject(AiCoachEngine.buildContextSummary(state, null, 1000L))
        val p = root.getJSONObject("profile")
        assertEquals("久坐办公", p.getString("dailyActivity"))
        assertEquals("经常熬夜", p.getString("sleepQuality"))
        assertEquals("外卖为主", p.getString("dietContext"))
        assertEquals(74.0, p.getDouble("targetWeightKg"), 0.01)
        assertEquals("不喜欢波比跳", p.getString("trainingNote"))
    }
}
