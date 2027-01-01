package com.personal.fitlog

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.personal.fitlog.data.BackupManager
import com.personal.fitlog.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ReducerBackupInstrumentedTest {

    @Test
    fun mealLogging_neverTruncatesPresets_andDeletingLastPlanKeepsCheckedDraft() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val app = ctx.applicationContext as FitApplication
        val repo = app.repo
        val original = repo.state.value
        val backupsDir = File(ctx.filesDir, "backups")
        val preSnapshots = backupsDir.listFiles()?.map { it.name }?.toSet() ?: emptySet()

        try {
            // Seed 50 presets (more than old buggy 40 cap) and verify logging a meal never drops them
            val manyPresets = (1..50).map { MealPreset("p$it", "lunch", "预设$it", 300.0, 20.0, 30.0, 8.0) }
            repo.applyRestoredStateSync(original.copy(mealPresets = manyPresets))
            repo.addMeal(LocalDate.now().toString(), "lunch", "测试米饭鸡腿", 650.0, 45.0, savePreset = false)
            val afterLog = repo.state.value
            assertTrue("Meal logging must NOT truncate mealPresets (had ${afterLog.mealPresets.size})", afterLog.mealPresets.size >= 50)
            assertTrue(afterLog.mealPresets.any { it.name == "预设50" })

            // Build a single plan with checked sets, then delete it: checked draft must survive
            val plan = WorkoutPlan(id = "keep_draft_test", name = "单课表测试", phase = "CUSTOM", code = "自",
                exercises = listOf(PlanExercise(id = "e1", name = "深蹲", sets = 3, minReps = 12, maxReps = 12)), isCustom = true)
            repo.applyRestoredStateSync(original.copy(plans = listOf(plan), selectedPlanId = plan.id, draft = repo.draftForPlan(plan), history = original.history))
            repo.toggleSet(0, 0) // mark 1 set done
            assertTrue(repo.state.value.draft!!.exercises[0].sets[0].done)

            repo.deletePlan(plan.id) // delete LAST plan template
            val afterDel = repo.state.value
            assertTrue("Checked in-progress sets preserved even after deleting last template", afterDel.draft?.exercises?.getOrNull(0)?.sets?.getOrNull(0)?.done == true)
            assertTrue(afterDel.plans.isEmpty())

            // Save original again and restart-load (normalize) must NOT resurrect deleted plans
            repo.applyRestoredStateSync(afterDel, forceOnboardingDone = true)
            assertTrue(repo.state.value.plans.isEmpty())

            // Self-produced backup with empty plans & non-empty diet must be restorable (no false "empty backup" rejection)
            val pureDiet = original.copy(
                plans = emptyList(), draft = null, selectedPlanId = "",
                history = emptyList(), bodyScans = emptyList(), checkIns = emptyList(),
                nutritionDays = mapOf("2026-12-30" to DayNutrition("2026-12-30", meals = listOf(MealItem("mx", "lunch", "纯饮食备份餐", 580.0, 36.0))))
            )
            val zip = BackupManager.buildZipBytes(ctx, pureDiet)
            repo.applyRestoredStateSync(original)
            val res = BackupManager.restoreFromBytes(ctx, zip, repo, merge = false)
            assertTrue("Pure diet backup with empty plans must restore successfully: ${res.exceptionOrNull()?.message}", res.isSuccess)
            assertEquals(1, repo.state.value.nutritionDays["2026-12-30"]?.meals?.size)
            assertTrue(repo.state.value.plans.isEmpty())
        } finally {
            // Restore user's original state and remove snapshots created by this test
            repo.applyRestoredStateSync(original)
            backupsDir.listFiles()?.forEach { f ->
                if (f.name !in preSnapshots && f.name.startsWith("before_restore_")) f.delete()
            }
        }
    }

    @Test
    fun mealUpdateBreakfast_andWarmupStretchExcludedFromTonnage() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val app = ctx.applicationContext as FitApplication
        val repo = app.repo
        val original = repo.state.value
        try {
            repo.applyRestoredStateSync(original)
            assertTrue("Breakfast slot must exist after normalize", repo.state.value.settings.mealSlots.any { it.id == "breakfast" })
            val today = LocalDate.now().toString()
            val m = repo.addMeal(today, "breakfast", "测试早餐牛奶燕麦", 400.0, 22.0, 50.0, 9.0, savePreset = false, note = "原备注")
            assertTrue(repo.state.value.nutritionDays[today]!!.meals.any { it.id == m.id && it.note == "原备注" })
            val okUpd = repo.updateMeal(today, m.copy(kcal = 460.0, proteinG = 26.0, note = "改后加了一勺蛋白"))
            assertTrue("updateMeal should succeed for existing meal", okUpd)
            val updated = repo.state.value.nutritionDays[today]!!.meals.first { it.id == m.id }
            assertEquals(460.0, updated.kcal, 0.01)
            assertEquals("改后加了一勺蛋白", updated.note)
            // Delete with logical flag preserves photos until cleanup
            repo.deleteMeal(today, m.id, deletePhotosNow = false)
            assertFalse(repo.state.value.nutritionDays[today]!!.meals.any { it.id == m.id })

            // Warmup prepends W-marked dynamic items, stretch appends static duration items, finishWorkout volume excludes them
            val basePlan = WorkoutPlan(id = "wu_cool_plan", name = "拉伸计量测试", phase = "CUSTOM", code = "测",
                exercises = listOf(PlanExercise(id = "e_main", name = "坐姿器械推胸", libId = "0577", sets = 2, minReps = 10, maxReps = 12, weightKg = 20.0, pattern = "push")), isCustom = true)
            repo.applyRestoredStateSync(original.copy(plans = listOf(basePlan), selectedPlanId = basePlan.id, draft = repo.draftForPlan(basePlan), history = emptyList()))
            val wn = repo.addWarmupDynamicToDraft()
            assertTrue("Expected warmup items added, got $wn", wn >= 1)
            val sn = repo.addStretchCooldownToDraft()
            assertTrue("Expected stretch items added, got $sn", sn >= 1)
            val d = repo.state.value.draft!!
            assertEquals("动态热身 should be at front of draft", "mobility", d.exercises.first().pattern)
            assertTrue("Warmup sets marked warmup=true", d.exercises.first().sets.all { it.warmup })
            // Toggle ONLY main strength set 0 done -> check tonnage counts only that 20kg×10=200kg, warmup/stretch excluded
            val mainIdx = d.exercises.indexOfFirst { it.name == "坐姿器械推胸" }
            repo.toggleSet(mainIdx, 0)
            val sess = repo.finishWorkout("有氧备注", "测试")!!
            assertEquals("Tonnage must be exactly 20kg*10=200kg (no stretch/warmup pollution)", 200.0, sess.volumeKg, 0.5)
        } finally {
            repo.applyRestoredStateSync(original)
        }
    }

    @Test
    fun warmupOnly_neverStartsFormalTimerNorArchives_andApplyLastKeepsCheckedSets() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val app = ctx.applicationContext as FitApplication
        val repo = app.repo
        val original = repo.state.value
        try {
            val today = LocalDate.now().toString()
            val yest = LocalDate.now().minusDays(3).toString()
            val basePlan = WorkoutPlan(
                id = "warm_guard_plan", name = "热身守卫测试", phase = "CUSTOM", code = "守",
                exercises = listOf(PlanExercise(id = "e_main", name = "坐姿器械推胸", libId = "0577", sets = 3, minReps = 10, maxReps = 12, weightKg = 20.0, pattern = "push")),
                isCustom = true
            )
            val lastSession = WorkoutSession(
                id = "hist_warm_guard", date = yest, startEpochMs = 1000L, endEpochMs = 2000L, durationSec = 1800,
                planId = basePlan.id, planName = basePlan.name, phase = "CUSTOM", totalSets = 3, volumeKg = 660.0,
                records = listOf(ExerciseRecord(name = "坐姿器械推胸", libId = "0577", pattern = "push", metricType = "strength",
                    sets = listOf(SetRecord(kg = 22.5, reps = 10), SetRecord(kg = 22.5, reps = 9), SetRecord(kg = 22.5, reps = 8))))
            )
            val draft0 = repo.draftForPlan(basePlan).copy(startedAtMs = null, date = today)
            repo.applyRestoredStateSync(original.copy(plans = listOf(basePlan), selectedPlanId = basePlan.id, draft = draft0, history = listOf(lastSession)))

            val wn = repo.addWarmupDynamicToDraft()
            assertTrue(wn >= 1)
            val d1 = repo.state.value.draft!!
            val wIdx = d1.exercises.indexOfFirst { ex -> ex.sets.any { it.warmup } }
            assertTrue(wIdx >= 0)
            assertNull("Fresh draft formal timer must not be running", d1.startedAtMs)

            // 1) Checking a W warmup set must NOT start formal timer
            repo.toggleSet(wIdx, 0)
            val d2 = repo.state.value.draft!!
            assertTrue(d2.exercises[wIdx].sets[0].done)
            assertNull("Checking warmup set must NOT start formal timer (startedAtMs)", d2.startedAtMs)

            // 2) finishWorkout with ONLY warmup checked must return null, keep draft & history intact
            val resOnlyW = repo.finishWorkout("", "")
            assertNull("finishWorkout must refuse to archive warmup-only session", resOnlyW)
            assertEquals(1, repo.state.value.history.size)
            assertTrue(repo.state.value.draft!!.exercises[wIdx].sets[0].done)

            // 3) Set custom kg on main set 0 and check it -> formal timer starts
            val mainIdx = repo.state.value.draft!!.exercises.indexOfFirst { it.name == "坐姿器械推胸" }
            assertTrue(mainIdx >= 0)
            repo.updateSet(mainIdx, 0, kg = 18.0, reps = 12)
            repo.toggleSet(mainIdx, 0)
            assertNotNull("Checking a working set starts formal timer", repo.state.value.draft!!.startedAtMs)

            // 4) 套上次 must NOT overwrite the already-checked set 0, but SHOULD fill unchecked set 1 from last session (22.5kg)
            repo.applyLastSessionToDraftExercise(mainIdx)
            val setsNow = repo.state.value.draft!!.exercises[mainIdx].sets
            assertTrue(setsNow[0].done)
            assertEquals("Checked set kg must NOT be overwritten by applyLast", 18.0, setsNow[0].kg, 0.01)
            assertEquals(12, setsNow[0].reps)
            assertFalse(setsNow[1].done)
            assertEquals("Unchecked set should take last session kg", 22.5, setsNow[1].kg, 0.01)

            // 5) Archive now: only 1 working set counted, warmup excluded from tonnage & sets
            val sess = repo.finishWorkout("", "守卫测试")
            assertNotNull(sess)
            assertEquals(1, sess!!.totalSets)
            assertEquals(18.0 * 12, sess.volumeKg, 0.5)
        } finally {
            repo.applyRestoredStateSync(original)
        }
    }
}
