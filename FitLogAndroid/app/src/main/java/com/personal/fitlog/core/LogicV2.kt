package com.personal.fitlog.core

import com.personal.fitlog.model.*
import java.time.LocalDate
import kotlin.math.round

data class WeeklySummary(
    val weekStart: String,
    val weekEnd: String,
    val workoutCount: Int,
    val totalVolumeKg: Int,
    val workoutNames: List<String>,
    val avgKcal: Int,
    val avgProtein: Int,
    val trackedMealDays: Int,
    val waterHitDays: Int,
    val creatineDays: Int,
    val weightStart: Double?,
    val weightEnd: Double?,
    val waistEnd: Double?,
    val samplePhotoNames: List<String>,
    val completedCheckIns: Int,
    val unresolvedCoachNotes: Int
)

object LogicV2 {

    /** Mifflin-St Jeor BMR estimate fallback when user has no body scan BMR (useful when shared to friends). */
    fun estimateBmr(profile: UserProfile, weightKg: Double?): Double {
        val w = weightKg ?: 65.0
        val h = profile.heightCm.takeIf { it > 100 } ?: 170.0
        val age = profile.age.coerceIn(10, 100)
        val base = 10 * w + 6.25 * h - 5 * age
        val v = if (profile.gender == "female") base - 161 else base + 5
        return v.coerceIn(900.0, 4000.0)
    }

    fun effectiveBmr(scans: List<BodyScan>, profile: UserProfile): Double {
        val realBmr = scans.filter { it.bmrKcal != null && it.bmrKcal > 800.0 }
            .maxWithOrNull(compareBy({ it.date }, { it.updatedAt }))?.bmrKcal
        if (realBmr != null) return realBmr
        val latestWeight = scans.filter { it.weightKg != null && it.weightKg > 0 }
            .maxWithOrNull(compareBy({ it.date }, { it.updatedAt }))?.weightKg
        return estimateBmr(profile, latestWeight)
    }

    data class RotationAdvice(
        val plan: WorkoutPlan?,
        val warning: String? = null,
        val nextSuggestedLabel: String = ""
    )

    /** C<->D 48h guard: if last session was heavy push/chest and <48h ago, never blindly recommend D-HIIT or heavy chest back-to-back. */
    fun safeRotationAdvice(state: AppState, nowMs: Long = System.currentTimeMillis()): RotationAdvice {
        val ring = Engine.nextRotationPlan(state)
        if (ring == null) return RotationAdvice(null)
        val last = state.history.filter { it.totalSets > 0 }.maxByOrNull { it.endEpochMs } ?: return RotationAdvice(ring, nextSuggestedLabel = "建议按 A→B→C→D 轮换")
        val hours = (nowMs - last.endEpochMs).coerceAtLeast(0L) / 3600_000L

        fun isHeavyPush(s: WorkoutSession): Boolean {
            if (s.code == "C") return true
            val pushSets = s.records.filter { it.pattern == "push" }.sumOf { r -> r.sets.count { !it.warmup } }
            return pushSets >= 8
        }
        fun isHiitSessionPlan(p: WorkoutPlan): Boolean =
            p.code == "D" || p.name.contains("HIIT", ignoreCase = true)

        // Guard 1: Chest/push -> HIIT within 48h
        if (isHiitSessionPlan(ring) && isHeavyPush(last) && hours < 48L) {
            val phasePlans = state.plans.filter { it.phase == state.activePhase && !isHiitSessionPlan(it) }.sortedBy { it.code }
            val alt = phasePlans.firstOrNull { it.code == "B" && it.id != last.planId && it.code != last.code }
                ?: phasePlans.firstOrNull { it.code != last.code }
            return RotationAdvice(
                plan = alt ?: ring,
                warning = "胸与 HIIT 建议隔 48h，已优先推荐「${(alt ?: ring).name}」",
                nextSuggestedLabel = "防伤优先推荐"
            )
        }
        // Guard 2: Same-day already trained -> gentle recovery reminder
        if (hours < 12L) {
            return RotationAdvice(
                plan = ring,
                warning = "今天已经练过啦，肌肉是在休息时长大的，建议今天以恢复为主",
                nextSuggestedLabel = "今天建议休息恢复"
            )
        }
        return RotationAdvice(ring, nextSuggestedLabel = "建议轮换下一课")
    }

    /** All photo files referenced by state (used for safe deletion & selective backup packing). */
    fun allReferencedPhotos(s: AppState): Set<String> = buildSet {
        s.checkIns.forEach { addAll(it.photoNames) }
        s.nutritionDays.values.forEach { d -> d.meals.forEach { addAll(it.photoNames) } }
        s.bodyPhotoRecords.forEach { if (it.photoName.isNotBlank()) add(it.photoName) }
        if (s.userProfile.avatarPhotoName.isNotBlank()) add(s.userProfile.avatarPhotoName)
    }

    /** Active days = days with check-ins OR archived workout sessions OR logged meals. */
    fun activeDates(state: AppState): Set<String> {
        val set = mutableSetOf<String>()
        state.history.filter { it.totalSets > 0 }.forEach { set.add(it.date) }
        state.checkIns.forEach { set.add(it.date) }
        state.nutritionDays.values.filter { it.meals.isNotEmpty() }.forEach { set.add(it.date) }
        return set
    }

    /** Streak rule: today not logged yet keeps yesterday's streak alive until midnight. */
    fun computeStreak(state: AppState, today: LocalDate): Int {
        val days = activeDates(state)
        if (days.isEmpty()) return 0
        var cursor = today
        var streak = 0
        if (today.toString() !in days) {
            cursor = today.minusDays(1)
            if (cursor.toString() !in days) return 0
        }
        while (cursor.toString() in days) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    fun weeklySummary(state: AppState, weekStart: LocalDate): WeeklySummary {
        val weekEnd = weekStart.plusDays(6)
        val ws = weekStart.toString()
        val we = weekEnd.toString()

        val workouts = state.history.filter { it.date in ws..we && it.totalSets > 0 }.sortedBy { it.startEpochMs }
        val totalVol = workouts.sumOf { it.volumeKg }.toInt()

        val daysInRange = (0L..6L).map { weekStart.plusDays(it).toString() }
        val nutritionDays = daysInRange.mapNotNull { state.nutritionDays[it] }
        val mealDays = nutritionDays.filter { it.meals.isNotEmpty() }
        val avgKcal = if (mealDays.isNotEmpty()) mealDays.map { d -> d.meals.sumOf { m -> m.kcal } }.average().toInt() else 0
        val avgPro = if (mealDays.isNotEmpty()) mealDays.map { d -> d.meals.sumOf { m -> m.proteinG } }.average().toInt() else 0
        val waterHit = nutritionDays.count { d ->
            val target = if (state.settings.moduleSupplements && d.creatine) state.settings.waterCreatineTargetMl else state.settings.waterTargetMl
            d.waterMl >= target * 0.9
        }
        val creaDays = nutritionDays.count { it.creatine }

        val scansInWeek = state.bodyScans.filter { it.date in ws..we }.sortedBy { it.date }
        val prevScan = state.bodyScans.filter { it.date < ws && it.weightKg != null }.maxByOrNull { it.date }
        val weightDates = scansInWeek.filter { it.weightKg != null }.map { it.date }.distinct()
        val firstWeight = prevScan?.weightKg ?: if (weightDates.size >= 2) scansInWeek.firstOrNull { it.weightKg != null }?.weightKg else null
        val lastWeight = scansInWeek.lastOrNull { it.weightKg != null }?.weightKg
        val lastWaist = scansInWeek.lastOrNull { it.waistCm != null }?.waistCm

        val weekCheckIns = state.checkIns.filter { it.date in ws..we }
        val photos = mutableListOf<String>()
        weekCheckIns.forEach { c -> photos.addAll(c.photoNames) }
        if (photos.isEmpty()) nutritionDays.forEach { d -> d.meals.forEach { m -> photos.addAll(m.photoNames) } }

        val unresolved = weekCheckIns.sumOf { c -> c.coachFeedback.count { !it.resolved } }

        return WeeklySummary(
            weekStart = ws, weekEnd = we,
            workoutCount = workouts.size,
            totalVolumeKg = totalVol,
            workoutNames = (if (workouts.size > 10) workouts.take(9).map { "${it.date.takeLast(5)} ${it.planName}" } + listOf("等共 ${workouts.size} 次训练") else workouts.map { "${it.date.takeLast(5)} ${it.planName}" }),
            avgKcal = avgKcal, avgProtein = avgPro,
            trackedMealDays = mealDays.size,
            waterHitDays = waterHit, creatineDays = creaDays,
            weightStart = firstWeight, weightEnd = lastWeight, waistEnd = lastWaist,
            samplePhotoNames = photos.distinct().take(4),
            completedCheckIns = weekCheckIns.size,
            unresolvedCoachNotes = unresolved
        )
    }

    /** Aggregate coach feedback keywords so repeated coach tips never get buried in WeChat chat history. */
    fun coachKeywordInsights(checkIns: List<CheckInItem>): List<Pair<String, Int>> {
        val vocab = linkedMapOf(
            "去皮/去肥油" to listOf("去皮", "鸡腿皮", "鸡皮", "鸭皮", "肉皮", "肥油", "肥肉", "皮别吃"),
            "多吃蔬菜" to listOf("蔬菜", "青菜", "菜不够", "菜太少", "膳食纤维"),
            "少油控油" to listOf("太油", "油大", "少油", "过一下水", "涮水", "油太多", "少拌酱"),
            "主食碳水" to listOf("碳水", "米饭", "主食"),
            "蛋白质加分" to listOf("蛋白质", "蛋白够", "瘦肉", "鸡胸", "鸡蛋"),
            "控盐少咸" to listOf("太咸", "少盐", "控盐", "盐分", "麻酱"),
            "多喝水" to listOf("多喝水", "喝水", "补水", "缺水"),
            "睡眠作息" to listOf("熬夜", "早点睡", "睡眠不够", "睡太少"),
            "力量加重" to listOf("可以加重", "加重量", "加点重量", "加片")
        )
        val negations = listOf("不用", "不必", "无需", "先别", "可以吃", "别去", "没太", "够了")
        val counts = mutableMapOf<String, Int>()
        for (c in checkIns) {
            for (f in c.coachFeedback) {
                val clauses = f.text.split(Regex("[，。,.!！?？\n]"))
                val hitLabels = mutableSetOf<String>()
                for (cl in clauses) {
                    if (cl.isBlank()) continue
                    val isNegated = negations.any { n -> cl.contains(n) }
                    for ((label, words) in vocab) {
                        if (label in hitLabels) continue
                        if (words.any { w -> cl.contains(w) } && !(isNegated && label != "蛋白质加分")) {
                            hitLabels.add(label)
                        }
                    }
                }
                for (lbl in hitLabels) counts[lbl] = (counts[lbl] ?: 0) + 1
            }
        }
        return counts.entries.sortedByDescending { it.value }.map { Pair(it.key, it.value) }.take(4)
    }

    fun coachTipForLabel(label: String): String = when (label) {
        "去皮/去肥油" -> "吃鸡腿/禽肉记得先撕掉皮再吃"
        "多吃蔬菜" -> "这两餐把蔬菜加到占盘子 3 成以上"
        "少油控油" -> "外卖太油过一下水，少拌汤汁和重酱"
        "主食碳水" -> "主食按一拳到一拳半吃够，别极端断碳"
        "蛋白质加分" -> "继续保持每餐手掌大瘦肉/鱼虾/蛋"
        "控盐少咸" -> "清淡为主，重盐第二天容易脸肿"
        "多喝水" -> "随身水杯安排上，全天凑够 2.5L+"
        "睡眠作息" -> "尽量固定入睡时间，睡够 7~8 小时"
        "力量加重" -> "动作稳定达标后稳步加重，别冒进"
        else -> "记得结合上次教练反馈调整"
    }

    /** Shared train-day resolution matching Engine.computeNutrition (auto -> hasWorkoutToday). */
    fun effectiveTrainDay(state: AppState, date: String): Boolean {
        val dayMode = state.nutritionDays[date]?.mode ?: "auto"
        val hasWorkout = state.history.any { it.date == date }
        val effMode = if (dayMode == "auto") (if (hasWorkout) "train" else "rest") else dayMode
        return effMode == "train"
    }

    private fun normalizeDateStr(d: String): String {
        return runCatching { LocalDate.parse(d.trim()).toString() }.getOrDefault(d.trim())
    }

    fun normalize(s: AppState, currentVersionCode: Int): AppState {
        val sFinite = sanitizeFinite(s)
        val isUpgrading = sFinite.lastAppVersionCode < currentVersionCode
        val legacyAuthor = isUpgrading && (
            sFinite.seededBaseline ||
            sFinite.history.any { it.fromSeed } ||
            sFinite.bodyScans.any { it.id == "scan_2026_12_21" && it.source == "T6100" }
        )
        val seeded = sFinite.seededBaseline || legacyAuthor
        val settings = sFinite.settings.let { st ->
            val rawSlots = if (st.mealSlots.isEmpty()) SeedData.defaultMealSlots() else st.mealSlots
            // V2.20.x: meal-slot labels are plain names ("早餐"/"午餐"…) — strip legacy hardcoded clock prefixes like "08:00 ".
            val timePrefix = Regex("^\\d{1,2}:\\d{2}\\s*")
            fun plainSlotLabel(slot: com.personal.fitlog.model.MealSlot): com.personal.fitlog.model.MealSlot {
                val clean = slot.label.replace(timePrefix, "").trim()
                return if (clean.isNotBlank() && clean != slot.label) slot.copy(label = clean) else slot
            }
            val rawSlotsPlain = rawSlots.map { plainSlotLabel(it) }
            val slots = if (rawSlotsPlain.any { it.id == "breakfast" }) rawSlotsPlain
                else listOf(plainSlotLabel(SeedData.defaultMealSlots().first { it.id == "breakfast" })) + rawSlotsPlain
            val rawSkin = if (st.themeSkin == "cream" && st.darkTheme == "dark") "dark" else st.themeSkin
            val skin = if (rawSkin.startsWith("plugin:")) "cream" else rawSkin // validated against enabled plugins below
            val trialMigrated = if (!st.aiTrialMode && !st.aiTrialExplicitOff && st.aiKey.isBlank() && sFinite.lastAppVersionCode < 20) {
                st.copy(
                    aiTrialMode = true,
                    aiTrialRemainingFen = if (st.aiTrialRemainingFen < 0.0) 0.5 else st.aiTrialRemainingFen,
                    aiTrialBaiduLimit = st.aiTrialBaiduLimit.coerceAtLeast(1)
                )
            } else st.copy(aiTrialBaiduLimit = st.aiTrialBaiduLimit.coerceAtLeast(1))
            trialMigrated.copy(
                breakfastPresetsSeeded = st.breakfastPresetsSeeded || sFinite.mealPresets.any { it.slotId == "breakfast" },
                mealSlots = slots,
                themeSkin = skin,
                trainDayTargetKcal = st.trainDayTargetKcal.coerceIn(1200, 3500),
                restDayTargetKcal = st.restDayTargetKcal.coerceIn(1200, 3500),
                dailyDeficitKcal = st.dailyDeficitKcal.coerceIn(0, 500),
                trainDayProteinG = st.trainDayProteinG.coerceIn(40, 300),
                restDayProteinG = st.restDayProteinG.coerceIn(40, 300)
            )
        }
        // Respect intentional user deletion of templates: do NOT silently resurrect plans when plans is empty.
        // Fresh installs and clean resets always provide starter plans in createFreshState / completeOnboarding.
        val basePlans = sFinite.plans.distinctBy { it.id }
        var presetsClean = sFinite.mealPresets.distinctBy { it.id }
        if (!settings.breakfastPresetsSeeded) {
            val existingIds = presetsClean.map { it.id }.toMutableSet()
            val bPresets = SeedData.defaultMealPresets().filter { it.slotId == "breakfast" && !presetsClean.any { pr -> pr.slotId == "breakfast" } }
            presetsClean = presetsClean + bPresets.filter { existingIds.add(it.id) }
        }
        val defaultPlan = basePlans.firstOrNull { it.id == "p1a" } ?: basePlans.firstOrNull { it.id == "gen_push" } ?: basePlans.firstOrNull()
        val d = sFinite.draft?.takeIf { it.exercises.isNotEmpty() }
        // Invariant: whenever draft exists, selectedPlanId tracks draft.planId (never points at an unrelated template)
        val selId = when {
            d != null -> d.planId
            basePlans.any { it.id == sFinite.selectedPlanId } -> sFinite.selectedPlanId
            else -> defaultPlan?.id ?: ""
        }
        val selPlan = basePlans.firstOrNull { it.id == selId }
        val phase = when {
            d != null -> d.phase
            sFinite.activePhase in basePlans.map { it.phase }.toSet() -> sFinite.activePhase
            else -> selPlan?.phase ?: sFinite.activePhase
        }
        val hmRegex = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
        fun hmOr(raw: String, fb: String): String { val v = raw.trim(); return if (hmRegex.matches(v)) v else fb }
        val rawGoals = (if (sFinite.userProfile.goalTypes.isNotEmpty()) sFinite.userProfile.goalTypes
            else sFinite.userProfile.goalType.split("、", "+", ",", "，").map { it.trim() })
            .map { it.trim() }.filter { it.isNotBlank() }.distinct().take(4)
        val profile = sFinite.userProfile.copy(
            nickname = sFinite.userProfile.nickname.trim().ifBlank { if (seeded) "迷亭" else "朋友" },
            wakeTime = hmOr(sFinite.userProfile.wakeTime, "11:00"),
            workoutTime = hmOr(sFinite.userProfile.workoutTime, "17:30"),
            bedTime = hmOr(sFinite.userProfile.bedTime, "02:00"),
            mealCount = sFinite.userProfile.mealCount.coerceIn(1, 6),
            mealRhythmNote = sFinite.userProfile.mealRhythmNote.trim().take(160),
            eveningSnack = sFinite.userProfile.eveningSnack.trim().take(30),
            goalType = rawGoals.joinToString("、").take(40),
            goalTypes = rawGoals,
            trainingLevel = sFinite.userProfile.trainingLevel.trim().take(20),
            weeklyDays = sFinite.userProfile.weeklyDays.coerceIn(1, 7),
            trainingPlace = sFinite.userProfile.trainingPlace.trim().ifBlank { "健身房" }.take(20),
            injuryNote = sFinite.userProfile.injuryNote.trim().take(120),
            dietPreference = sFinite.userProfile.dietPreference.trim().take(120),
            dailyActivity = sFinite.userProfile.dailyActivity.trim().take(20),
            sleepQuality = sFinite.userProfile.sleepQuality.trim().take(20),
            dietContext = sFinite.userProfile.dietContext.trim().take(20),
            targetWeightKg = sFinite.userProfile.targetWeightKg?.takeIf { it.isFinite() && it in 30.0..300.0 },
            trainingNote = sFinite.userProfile.trainingNote.trim().take(160)
        )
        val baseNorm = sFinite.copy(
            schemaVersion = 2,
            seededBaseline = seeded,
            plans = basePlans,
            mealPresets = presetsClean,
            customExercises = sFinite.customExercises.distinctBy { it.id },
            draft = d,
            selectedPlanId = selId,
            activePhase = phase,
            bodyScans = sFinite.bodyScans.map { it.copy(date = normalizeDateStr(it.date)) }.distinctBy { it.id }.sortedByDescending { it.date },
            history = sFinite.history.map { it.copy(date = normalizeDateStr(it.date)) }.distinctBy { it.id }.sortedByDescending { it.endEpochMs },
            checkIns = sFinite.checkIns.map { it.copy(date = normalizeDateStr(it.date)) }.distinctBy { it.id }
                .sortedWith(compareByDescending<com.personal.fitlog.model.CheckInItem> { it.date }.thenByDescending { it.timeMs }),
            settings = settings,
            userProfile = profile,
            lastAppVersionCode = if (sFinite.lastAppVersionCode <= currentVersionCode) currentVersionCode else sFinite.lastAppVersionCode
        )
        val seededNorm = com.personal.fitlog.core.plugin.PluginLifecycle.ensureDefaultPluginsSeeded(baseNorm)
        val cleanPlugins = com.personal.fitlog.core.plugin.PluginLifecycle.sanitizeInstalledForState(seededNorm.installedPlugins, basePlans, presetsClean)
        val activeThemeId = if (settings.themeSkin.startsWith("plugin:")) settings.themeSkin.removePrefix("plugin:") else ""
        val finalSettings = settings.copy(
            breakfastPresetsSeeded = settings.breakfastPresetsSeeded || presetsClean.any { it.slotId == "breakfast" },
            themeSkin = if (activeThemeId.isNotEmpty() && cleanPlugins.any { it.id == activeThemeId && it.kind == "theme_pack" && it.enabled && seededNorm.settings.enabledPlugins[it.id] != false }) settings.themeSkin else if (activeThemeId.isNotEmpty()) "cream" else settings.themeSkin
        )
        val cleanRevocations = com.personal.fitlog.core.plugin.PluginRevocationPolicy.sanitizeEntries(sFinite.pluginRevocations)
        val cleanRollbacks = com.personal.fitlog.core.plugin.PluginRevocationPolicy.sanitizeRollbacks(sFinite.pluginRollbacks, cleanPlugins)
        val merged = seededNorm.copy(
            installedPlugins = cleanPlugins, settings = finalSettings, mealPresets = presetsClean,
            pluginRevocations = cleanRevocations, pluginRollbacks = cleanRollbacks,
            pluginReports = com.personal.fitlog.core.plugin.PluginReportPolicy.sanitizeReports(sFinite.pluginReports)
        )
        return com.personal.fitlog.core.plugin.PluginRevocationPolicy.enforceRevocations(merged, cleanRevocations)
    }

    /** Pure finite-number sanitizer: guarantees no NaN/Infinity can ever enter AppState and break JSON serialization. */
    fun sanitizeFinite(s: AppState): AppState {
        fun d0(v: Double): Double = if (v.isFinite()) v else 0.0
        fun dn(v: Double?): Double? = if (v == null || v.isFinite()) v else null
        val plans = s.plans.map { p ->
            p.copy(exercises = p.exercises.map { e ->
                e.copy(
                    weightKg = d0(e.weightKg).coerceIn(0.0, 1000.0), stepKg = d0(e.stepKg).coerceIn(0.0, 100.0),
                    metricType = if (e.metricType in Engine.METRIC_TYPES) e.metricType else "",
                    targetMinutes = e.targetMinutes.coerceIn(0, 600),
                    targetDistanceKm = d0(e.targetDistanceKm).coerceIn(0.0, 200.0)
                )
            })
        }
        val draft = s.draft?.copy(
            exercises = s.draft.exercises.map { e ->
                e.copy(
                    stepKg = d0(e.stepKg).coerceIn(0.0, 100.0),
                    metricType = if (e.metricType in Engine.METRIC_TYPES) e.metricType else "",
                    targetMinutes = e.targetMinutes.coerceIn(0, 600),
                    targetDistanceKm = d0(e.targetDistanceKm).coerceIn(0.0, 200.0),
                    sets = e.sets.map { st -> st.copy(kg = d0(st.kg).coerceIn(0.0, 1000.0), distanceKm = d0(st.distanceKm).coerceIn(0.0, 300.0), minutes = d0(st.minutes).coerceIn(0.0, 600.0)) }
                )
            }
        )
        val history = s.history.map { sess ->
            sess.copy(
                volumeKg = d0(sess.volumeKg).coerceAtLeast(0.0),
                avgHeartRate = sess.avgHeartRate?.coerceIn(30, 240),
                records = sess.records.map { r -> r.copy(metricType = if (r.metricType in Engine.METRIC_TYPES) r.metricType else "", sets = r.sets.map { st -> st.copy(kg = d0(st.kg).coerceIn(0.0, 1000.0), distanceKm = d0(st.distanceKm).coerceIn(0.0, 300.0), minutes = d0(st.minutes).coerceIn(0.0, 600.0)) }) }
            )
        }
        val nut = s.nutritionDays.mapValues { (_, day) ->
            day.copy(
                manualActiveKcal = dn(day.manualActiveKcal),
                manualSleepHours = dn(day.manualSleepHours),
                meals = day.meals.map { m -> m.copy(kcal = d0(m.kcal), proteinG = d0(m.proteinG), carbG = d0(m.carbG), fatG = d0(m.fatG), note = m.note.take(200)) },
                sensorSteps = day.sensorSteps?.coerceIn(0, 200_000)
            )
        }
        val scans = s.bodyScans.map { b ->
            b.copy(
                weightKg = dn(b.weightKg), waistCm = dn(b.waistCm), bmi = dn(b.bmi), bodyFatPct = dn(b.bodyFatPct),
                bodyFatKg = dn(b.bodyFatKg), skeletalMuscleKg = dn(b.skeletalMuscleKg), muscleMassKg = dn(b.muscleMassKg),
                fatFreeMassKg = dn(b.fatFreeMassKg), visceralFat = dn(b.visceralFat), bodyWaterKg = dn(b.bodyWaterKg),
                inorganicSaltKg = dn(b.inorganicSaltKg), proteinKg = dn(b.proteinKg), bmrKcal = dn(b.bmrKcal), whr = dn(b.whr),
                chestCm = dn(b.chestCm), armCm = dn(b.armCm), hipCm = dn(b.hipCm)
            )
        }
        val health = s.healthDaily.mapValues { (_, h) -> h.copy(activeKcal = dn(h.activeKcal), sleepHours = dn(h.sleepHours), weightKg = dn(h.weightKg)) }
        val checks = s.checkIns.map { c -> c.copy(weightKg = dn(c.weightKg), waistCm = dn(c.waistCm)) }
        val presets = s.mealPresets.map { p -> p.copy(kcal = d0(p.kcal), proteinG = d0(p.proteinG), carbG = d0(p.carbG), fatG = d0(p.fatG)) }
        val profile = s.userProfile.copy(heightCm = d0(s.userProfile.heightCm).coerceIn(100.0, 240.0))
        val settings = s.settings.copy(sleepTargetH = d0(s.settings.sleepTargetH).coerceIn(3.0, 14.0))
        val memories = s.aiMemories
            .map { it.copy(text = it.text.trim().take(100), tag = it.tag.trim().take(16)) }
            .filter { it.text.isNotBlank() && it.id.isNotBlank() }
            .distinctBy { it.id }
            .take(30)
        return s.copy(plans = plans, draft = draft, history = history, nutritionDays = nut, bodyScans = scans, healthDaily = health, checkIns = checks, mealPresets = presets, userProfile = profile, settings = settings, aiMemories = memories, cycleTracker = CycleTrackerEngine.sanitize(s.cycleTracker), habitTracker = HabitTrackerEngine.sanitize(s.habitTracker))
    }

    /** Detect new estimated-1RM personal records broken in the current draft compared to past history. */
    fun findPRsInDraft(previousHistory: List<WorkoutSession>, draft: WorkoutDraft): List<String> {
        val out = mutableListOf<String>()
        val sortedPast = previousHistory.sortedByDescending { it.endEpochMs }
        for (ex in draft.exercises) {
            if (ex.isDuration) continue
            val working = ex.sets.filter { it.done && !it.warmup && it.kg > 0 && it.reps > 0 }
            if (working.isEmpty()) continue
            val bestNow = working.map { it to Engine.estimate1RM(it.kg, it.reps) }.maxByOrNull { it.second } ?: continue
            // Historical best 1RM for same exercise (excluding today's seed? Include all history for true PR!)
            var histBest1RM = 0.0
            var histText = ""
            for (h in sortedPast) {
                val rec = h.records.firstOrNull { r -> (ex.libId.isNotBlank() && r.libId == ex.libId) || r.name == ex.name } ?: continue
                for (s in rec.sets.filter { !it.warmup && it.kg > 0 && it.reps > 0 }) {
                    val rm = Engine.estimate1RM(s.kg, s.reps)
                    if (rm > histBest1RM) {
                        histBest1RM = rm
                        histText = "${Engine.formatKg(s.kg)}kg×${s.reps}"
                    }
                }
                break
            }
            // Only declare PR if there was prior history to beat and we beat it by a meaningful margin (>0.5kg 1RM)
            if (histBest1RM > 0 && bestNow.second > histBest1RM + 0.5) {
                val pr = bestNow.first
                out.add("${ex.name}：${histText} → 估算 1RM ${Engine.formatNum(bestNow.second, 1)}kg（本次 ${Engine.formatKg(pr.kg)}kg×${pr.reps}）")
            }
        }
        return out
    }

    /** Non-destructive merge by ID/date so importing a friend's plan or another device's backup never wipes local records. */
    fun mergeStates(current: AppState, incoming: AppState): AppState {
        val historyMerged = (current.history + incoming.history).groupBy { it.id }.map { (_, g) -> g.maxByOrNull { it.endEpochMs }!! }.sortedByDescending { it.endEpochMs }

        // Scans: same id -> newer updatedAt wins (and tie-break more non-null fields)
        val scansMerged = (current.bodyScans + incoming.bodyScans).groupBy { it.id }.map { (_, g) ->
            g.maxWithOrNull(compareBy({ it.updatedAt }, { it.chestCm != null }, { it.bodyFatPct != null }, { it.waistCm != null }))!!
        }.sortedByDescending { it.date }

        // Plans: never silently drop incoming modified plans; track used IDs dynamically to guarantee global uniqueness
        val usedIds = current.plans.map { it.id }.toMutableSet()
        val mergedPlans = current.plans.distinctBy { it.id }.toMutableList()
        val seenIncomingIds = mutableSetOf<String>()
        for (p in incoming.plans) {
            if (!seenIncomingIds.add(p.id)) continue
            if (p.id !in usedIds) {
                usedIds.add(p.id)
                mergedPlans.add(p)
            } else {
                val local = current.plans.first { it.id == p.id }
                if (local != p) {
                    // Skip if identical content copy already imported previously
                    val alreadyCopied = mergedPlans.any { m -> m.id != p.id && m.name == "${p.name}（导入）" && m.exercises == p.exercises }
                    if (!alreadyCopied) {
                        var newId = "${p.id}_imp_${(10000..99999).random()}"
                        while (newId in usedIds) newId = "${p.id}_imp_${(10000..99999).random()}"
                        usedIds.add(newId)
                        mergedPlans.add(p.copy(id = newId, name = "${p.name}（导入）", isCustom = true, phase = if (p.phase == "P1" || p.phase == "P2") "CUSTOM" else p.phase, originPluginId = ""))
                    }
                }
            }
        }

        val mergedNutrition = current.nutritionDays.toMutableMap()
        for ((date, inDay) in incoming.nutritionDays) {
            val curDay = mergedNutrition[date]
            if (curDay == null) {
                mergedNutrition[date] = inDay
            } else {
                val mealIds = curDay.meals.map { it.id }.toSet()
                val extraMeals = inDay.meals.filter { it.id !in mealIds }
                mergedNutrition[date] = curDay.copy(
                    waterMl = maxOf(curDay.waterMl, inDay.waterMl),
                    creatine = curDay.creatine || inDay.creatine,
                    manualActiveKcal = curDay.manualActiveKcal ?: inDay.manualActiveKcal,
                    manualSteps = curDay.manualSteps ?: inDay.manualSteps,
                    manualSleepHours = curDay.manualSleepHours ?: inDay.manualSleepHours,
                    sensorSteps = curDay.sensorSteps ?: inDay.sensorSteps,
                    meals = curDay.meals + extraMeals
                )
            }
        }

        // CheckIns: merge coachFeedback sublists & photos by id, never drop incoming coach notes
        val checkInsMerged = (current.checkIns + incoming.checkIns).groupBy { it.id }.map { (_, g) ->
            g.reduce { a, b ->
                val fbs = (a.coachFeedback + b.coachFeedback).groupBy { it.id }.map { (_, fg) -> fg.maxByOrNull { it.timeMs }!! }
                a.copy(
                    coachFeedback = fbs,
                    starred = a.starred || b.starred,
                    note = if (a.note.length >= b.note.length) a.note else b.note,
                    photoNames = (a.photoNames + b.photoNames).distinct(),
                    tags = (a.tags + b.tags).distinct(),
                    kcal = a.kcal ?: b.kcal, proteinG = a.proteinG ?: b.proteinG
                )
            }
        }.sortedByDescending { it.timeMs }

        val bpMerged = (current.bodyPhotoRecords + incoming.bodyPhotoRecords).distinctBy { it.id }.take(120)
        val tutorialsMerged = (current.customTutorials.keys + incoming.customTutorials.keys).associateWith { k ->
            ((current.customTutorials[k] ?: emptyList()) + (incoming.customTutorials[k] ?: emptyList())).distinctBy { it.url }
        }
        val lessonsMerged = (current.learnedLessons + incoming.learnedLessons).distinct()
        val healthMerged = (current.healthDaily.keys + incoming.healthDaily.keys).associateWith { d ->
            val a = current.healthDaily[d]; val b = incoming.healthDaily[d]
            when {
                a == null -> b
                b == null -> a
                else -> if (a.syncedAtMs >= b.syncedAtMs) a else b
            }!!
        }

        return current.copy(
            plans = mergedPlans,
            history = historyMerged,
            bodyScans = scansMerged,
            nutritionDays = mergedNutrition,
            checkIns = checkInsMerged,
            mealPresets = (current.mealPresets + incoming.mealPresets).distinctBy { it.id }.take(150),
            customExercises = (current.customExercises + incoming.customExercises).distinctBy { it.id },
            customMedia = incoming.customMedia + current.customMedia,
            fixesDone = (current.fixesDone + incoming.fixesDone).distinct(),
            bodyPhotoRecords = bpMerged,
            installedPlugins = com.personal.fitlog.core.plugin.PluginLifecycle.mergeInstalled(current.installedPlugins, incoming.installedPlugins),
            defaultPluginsSeeded = current.defaultPluginsSeeded || incoming.defaultPluginsSeeded,
            customTutorials = tutorialsMerged,
            learnedLessons = lessonsMerged,
            healthDaily = healthMerged,
            settings = current.settings, // local device preferences & local keys always win on merge
            userProfile = current.userProfile,
            onboardingDone = true
        )
    }
}
