package com.personal.fitlog.core

import com.personal.fitlog.core.coach.FitCommandBus
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.model.PlanExercise
import com.personal.fitlog.model.WorkoutPlan
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class CardioMetricCatalogTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun probe(treadmillName: String = "跑步机爬坡快走") =
        LibraryExercise(id = "3666", name = treadmillName, equipment = "跑步机", category = "有氧燃脂", pattern = "cardio", trainingType = "cardio")

    @Test
    fun profiles_followExerciseAndEquipmentSemantics() {
        val treadmill = CardioMetricCatalog.profileFor("跑步机爬坡快走", "跑步机", "cardio")!!
        assertEquals(CardioModality.TREADMILL, treadmill.modality)
        assertTrue(treadmill.usesSpeed && treadmill.usesIncline && treadmill.distanceDerivedFromSpeed)
        assertFalse(treadmill.usesResistance || treadmill.usesCadence)
        assertEquals(5.5, treadmill.defaultSpeedKmh, 0.001)
        assertEquals(8.0, treadmill.defaultInclinePct, 0.001)

        val slowTreadmill = CardioMetricCatalog.profileFor("跑步机慢走（热身）", "跑步机", "cardio")!!
        assertEquals(4.5, slowTreadmill.defaultSpeedKmh, 0.001)
        assertEquals(0.0, slowTreadmill.defaultInclinePct, 0.001)

        val outdoor = CardioMetricCatalog.profileFor("户外慢跑", "徒手", "cardio")!!
        assertEquals(CardioModality.OUTDOOR_WALK_RUN, outdoor.modality)
        assertTrue(outdoor.usesDistance && !outdoor.usesSpeed && !outdoor.usesIncline && !outdoor.usesResistance)

        val elliptical = CardioMetricCatalog.profileFor("椭圆机", "椭圆机", "cardio")!!
        assertEquals(CardioModality.ELLIPTICAL, elliptical.modality)
        assertTrue(elliptical.usesResistance && elliptical.usesCadence && !elliptical.usesDistance && !elliptical.usesSpeed)

        val bike = CardioMetricCatalog.profileFor("动感单车", "动感单车", "cardio")!!
        assertEquals(CardioModality.BIKE, bike.modality)
        assertTrue(bike.usesResistance && bike.usesCadence && !bike.usesDistance)
        assertEquals("踏频 rpm", bike.cadenceLabel)

        val rower = CardioMetricCatalog.profileFor("划船机", "划船机", "cardio")!!
        assertEquals(CardioModality.ROWER, rower.modality)
        assertTrue(rower.usesDistance && rower.usesResistance && rower.usesCadence)
        assertEquals("桨频 spm", rower.cadenceLabel)

        val stair = CardioMetricCatalog.profileFor("爬楼机（楼梯机）", "爬楼机", "cardio")!!
        assertEquals(CardioModality.STAIR, stair.modality)
        assertTrue(stair.usesResistance && stair.usesCadence && !stair.usesDistance)

        val rope = CardioMetricCatalog.profileFor("跳绳", "跳绳", "cardio")!!
        assertEquals(CardioModality.JUMP_ROPE, rope.modality)
        assertTrue(rope.usesCadence && !rope.usesDistance && !rope.usesResistance)

        // Strength / non-cardio must stay on the weight×reps UI
        assertNull(CardioMetricCatalog.profileFor("仰卧空中单车", "徒手", "core"))
        assertNull(CardioMetricCatalog.profileFor("坐姿器械推胸", "固定器械", "push"))
        assertNull(CardioMetricCatalog.profileFor("平板支撑", "徒手", "core"))
        assertNull(CardioMetricCatalog.profileFor("大腿前侧拉伸", "徒手", "mobility"))
    }

    @Test
    fun treadmill_legacyRow_normalizesToSpeedInclineDuration_andDerivesDistance() {
        val legacy = PlanExercise(
            id = "e1", name = "跑步机爬坡快走", libId = "3666", pattern = "cardio",
            metricType = "cardio_dist_time", sets = 1, minReps = 10, maxReps = 10,
            targetMinutes = 10, targetDistanceKm = 0.0, stepKg = 2.5
        )
        val lib = probe()
        val profile = CardioMetricCatalog.profileFor(legacy, lib)!!
        val n = CardioMetricCatalog.normalizePlanExercise(legacy, lib)
        assertEquals(5.5, n.targetSpeedKmh, 0.001)
        assertEquals(8.0, n.targetInclinePct, 0.001)
        assertEquals(10, n.targetMinutes)
        assertEquals(0.92, n.targetDistanceKm, 0.01) // 5.5 km/h × 10 min = 0.9166 km
        assertEquals(0.0, n.stepKg, 0.001) // stepKg is not used for cardio
        val line = CardioMetricCatalog.summaryLine(n, profile)
        assertTrue(line, line.contains("10 分钟") && line.contains("5.5 km/h") && line.contains("坡度 8%") && line.contains("0.92km"))
        // no strength-style "组" or "休" in cardio summary
        assertFalse(line.contains("组") || line.contains("休"))
        // explicit 0% incline after setting speed must be preserved (user may choose flat)
        val flat = n.copy(targetInclinePct = 0.0)
        assertEquals(0.0, CardioMetricCatalog.effectiveIncline(flat, profile), 0.001)
    }

    @Test
    fun paceAndSpeedDerivations_areDeterministic() {
        assertEquals("6'00\"", CardioMetricCatalog.pacePerKm(30, 5.0))
        assertEquals("5'00\"", CardioMetricCatalog.pacePerKm(25, 5.0))
        assertEquals("2'30\"/500m", CardioMetricCatalog.pacePer500m(10, 2.0))
        assertEquals(10.0, CardioMetricCatalog.speedKmh(30, 5.0), 0.001)
        assertEquals(3.0, CardioMetricCatalog.deriveKm(30, 6.0), 0.001)
        assertNull(CardioMetricCatalog.pacePerKm(30, 0.0))
    }

    @Test
    fun machineRows_keepResistanceAndCadence_noFakeDistance() {
        val elliptical = CardioMetricCatalog.normalizePlanExercise(
            PlanExercise(id = "e2", name = "椭圆机", libId = "2141", pattern = "cardio", metricType = "cardio_dist_time", targetMinutes = 20),
            LibraryExercise(id = "2141", name = "椭圆机", equipment = "椭圆机", pattern = "cardio", trainingType = "cardio")
        )
        assertEquals(5, elliptical.targetResistanceLevel)
        assertEquals(60, elliptical.targetCadence)
        assertEquals(0.0, elliptical.targetDistanceKm, 0.001)
        assertEquals(0, elliptical.targetSpeedKmh.toInt())
        val p = CardioMetricCatalog.profileFor(elliptical)!!
        val line = CardioMetricCatalog.summaryLine(elliptical, p)
        assertTrue(line, line.contains("阻力档位 5") && line.contains("踏频 rpm 60") && !line.contains("km"))

        val rower = CardioMetricCatalog.normalizePlanExercise(
            PlanExercise(id = "e3", name = "划船机", libId = "1161", pattern = "cardio", metricType = "cardio_dist_time", targetMinutes = 15),
            LibraryExercise(id = "1161", name = "划船机", equipment = "划船机", pattern = "cardio", trainingType = "cardio")
        )
        val rp = CardioMetricCatalog.profileFor(rower)!!
        assertEquals(2.0, rower.targetDistanceKm, 0.001)
        assertEquals(5, rower.targetResistanceLevel)
        assertEquals(24, rower.targetCadence)
        assertTrue(CardioMetricCatalog.summaryLine(rower, rp).contains("2 km") && CardioMetricCatalog.summaryLine(rower, rp).contains("/500m"))
    }

    @Test
    fun serialization_backwardCompatible_andDraftCarriesModalityTargets() {
        // old JSON (V2.13) lacking new cardio fields still decodes with defaults
        val oldJson = """{"id":"e_old","name":"跑步机爬坡快走","libId":"3666","sets":1,"minReps":10,"maxReps":10,"weightKg":0.0,"stepKg":2.5,"restSec":90,"isDuration":false,"isBodyweight":true,"pattern":"cardio","notes":"","optional":false,"perSide":false,"metricType":"cardio_dist_time","targetMinutes":10,"targetDistanceKm":0.0}"""
        val decoded = json.decodeFromString(PlanExercise.serializer(), oldJson)
        assertEquals(0.0, decoded.targetSpeedKmh, 0.001)
        assertEquals(0, decoded.targetResistanceLevel)
        val normalized = CardioMetricCatalog.normalizePlanExercise(decoded, probe())
        val roundtrip = json.decodeFromString(PlanExercise.serializer(), json.encodeToString(PlanExercise.serializer(), normalized))
        assertEquals(5.5, roundtrip.targetSpeedKmh, 0.001)
        assertEquals(8.0, roundtrip.targetInclinePct, 0.001)
        assertEquals(0.92, roundtrip.targetDistanceKm, 0.01)

        val plan = WorkoutPlan(id = "p_cardio", name = "有氧日", exercises = listOf(normalized))
        val draft = FitCommandBus.draftForPlan(plan)
        val de = draft.exercises.first()
        assertEquals(5.5, de.targetSpeedKmh, 0.001)
        assertEquals(8.0, de.targetInclinePct, 0.001)
        assertEquals(10, de.targetMinutes)
        assertEquals(0.92, de.sets.first().distanceKm, 0.01)
        assertEquals(10.0, de.sets.first().minutes, 0.001)
    }
}
