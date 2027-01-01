package com.personal.fitlog.core.coach

import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.DayNutrition
import com.personal.fitlog.model.HealthDailyCache
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class HealthContextTest {
    @Test fun contextSummary_includesTodayWatchMetricsForAiAnalysis() {
        val today = LocalDate.now().toString()
        val hc = HealthDailyCache(
            date = today, activeKcal = 420.0, steps = 8500, sleepHours = 7.5, weightKg = 70.0,
            totalKcal = 2100.0, distanceKm = 6.4, exerciseMin = 45,
            heartRateAvg = 72, heartRateMin = 52, heartRateMax = 135, restingHeartRate = 58,
            hrvRmssd = 48.5, spo2Avg = 97.2, bodyFatPct = 18.0
        )
        val st = AppState(healthDaily = mapOf(today to hc), nutritionDays = mapOf(today to DayNutrition(date = today)))
        val ctx = JSONObject(AiCoachEngine.buildContextSummary(st, null))
        assertTrue(ctx.has("todayHealthWatch"))
        val h = ctx.getJSONObject("todayHealthWatch")
        assertEquals(8500, h.getInt("steps"))
        assertEquals(420, h.getInt("activeKcal"))
        assertEquals(7.5, h.getDouble("sleepHours"), 0.001)
        assertEquals(72, h.getInt("heartRateAvg"))
        assertEquals(52, h.getInt("heartRateMin"))
        assertEquals(135, h.getInt("heartRateMax"))
        assertEquals(58, h.getInt("restingHeartRate"))
        assertEquals(48.5, h.getDouble("hrvRmssdMs"), 0.001)
        assertEquals(97.2, h.getDouble("spo2Avg"), 0.001)
        assertEquals(45, h.getInt("exerciseMin"))
        assertEquals(6.4, h.getDouble("distanceKm"), 0.001)
        assertEquals("health_connect", h.getString("source"))
    }

    @Test fun contextSummary_manualOverridesTakePrecedence_andEmptyHealthIsOmitted() {
        val today = LocalDate.now().toString()
        val hc = HealthDailyCache(date = today, steps = 3000, activeKcal = 100.0, sleepHours = 6.0)
        val dn = DayNutrition(date = today, manualSteps = 9000, manualActiveKcal = 500.0, manualSleepHours = 8.0)
        val st = AppState(healthDaily = mapOf(today to hc), nutritionDays = mapOf(today to dn))
        val h = JSONObject(AiCoachEngine.buildContextSummary(st, null)).getJSONObject("todayHealthWatch")
        assertEquals(9000, h.getInt("steps"))
        assertEquals(500, h.getInt("activeKcal"))
        assertEquals(8.0, h.getDouble("sleepHours"), 0.001)

        val empty = JSONObject(AiCoachEngine.buildContextSummary(AppState(), null))
        assertFalse(empty.has("todayHealthWatch"))
    }
}
