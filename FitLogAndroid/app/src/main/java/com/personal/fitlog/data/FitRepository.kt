package com.personal.fitlog.data

import android.content.Context
import com.personal.fitlog.BuildConfig
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.HistoryDraftBuilder
import com.personal.fitlog.core.LogicV2
import com.personal.fitlog.core.PlanTemplateMerger
import com.personal.fitlog.core.SeedData
import com.personal.fitlog.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicLong

class FitRepository(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val stateLock = Any()
    private val file = File(context.filesDir, "fitlog_state.json")
    private val bakFile = File(context.filesDir, "fitlog_state.json.bak")
    private val tmpFile = File(context.filesDir, "fitlog_state.json.tmp")
    private val bakTmpFile = File(context.filesDir, "fitlog_state.json.bak.tmp")

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
        coerceInputValues = true
    }
    private val prettyJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    private val writeVersion = AtomicLong(0L)
    private val lastPersistedVersion = AtomicLong(0L)

    @Volatile
    private var writeBlocked = false

    private val _loadError = MutableStateFlow<String?>(null)
    val loadError: StateFlow<String?> = _loadError.asStateFlow()

    private val _saveError = MutableStateFlow<String?>(null)
    val saveError: StateFlow<String?> = _saveError.asStateFlow()
    val isWriteBlocked: Boolean get() = writeBlocked

    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val builtInLibrary: List<LibraryExercise> by lazy {
        runCatching {
            context.assets.open("exercises.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                .let { text -> json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(LibraryExercise.serializer()), text) }
        }.getOrDefault(emptyList())
    }

    fun allLibrary(): List<LibraryExercise> = builtInLibrary + _state.value.customExercises

    fun encodeStatePretty(s: AppState): String = prettyJson.encodeToString(AppState.serializer(), s)

    fun decodeStateJson(text: String): AppState {
        val clean = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        return json.decodeFromString(AppState.serializer(), clean)
    }

    private fun parseCandidateFile(f: File, rawTextOut: (String) -> Unit): AppState? {
        if (!f.exists() || f.length() == 0L) return null
        return try {
            val rawText = f.readText(Charsets.UTF_8)
            val loaded = decodeStateJson(rawText)
            // Reject hollow {} files masquerading as state (must have plans or history or bodyScans or user data)
            if (loaded.plans.isEmpty() && loaded.history.isEmpty() && loaded.bodyScans.isEmpty() && loaded.checkIns.isEmpty() && loaded.nutritionDays.isEmpty()) {
                // Allow genuine brand-new state only if file explicitly has schemaVersion/plans key from our serializer
                val root = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(rawText) as? kotlinx.serialization.json.JsonObject }.getOrNull()
                if (root == null || !root.containsKey("plans")) return null
            }
            rawTextOut(rawText)
            loaded
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadInitial(): AppState {
        val candidates = listOf(file, bakFile, tmpFile)
        var anyExisting = candidates.any { it.exists() }
        for (f in candidates) {
            var captured = ""
            val loaded = parseCandidateFile(f) { captured = it }
            if (loaded != null) {
                val currentVc = BuildConfig.VERSION_CODE
                if (loaded.lastAppVersionCode < currentVc) {
                    runCatching {
                        val bDir = File(context.filesDir, "backups").apply { mkdirs() }
                        val snap = File(bDir, "pre_upgrade_v${loaded.lastAppVersionCode}_json_backup.json")
                        if (!snap.exists()) snap.writeText(captured, Charsets.UTF_8)
                    }
                }
                var normalized = normalize(loaded)
                // Legacy V1 JSON did not have userProfile field; restore author's profile defaults for seeded baseline
                val hasProfileKey = runCatching { captured.contains("\"userProfile\"") }.getOrDefault(true)
                if (!hasProfileKey && normalized.seededBaseline) {
                    val wb = normalized.bodyScans.firstOrNull { it.weightKg != null && it.bmi != null && it.bmi > 10 }
                    val inferredH = wb?.let { (it.weightKg!! / it.bmi!!).let { v -> kotlin.math.sqrt(v) * 100.0 } }?.let { Math.round(it * 2.0) / 2.0 } ?: 170.0
                    normalized = normalized.copy(
                        userProfile = UserProfile(nickname = "迷亭", heightCm = inferredH, bioGoal = "减脂增肌 · 降内脏脂肪 · 挺拔体态")
                    )
                }
                // Persist normalized/migrated state immediately (atomic) so version stamp & snapshot don't repeat
                runCatching { writeAtomicLocked(json.encodeToString(AppState.serializer(), normalized)) }
                lastPersistedVersion.set(writeVersion.incrementAndGet())
                return normalized
            }
        }
        if (anyExisting) {
            // All present state files failed to decode! NEVER pretend to be a fresh install and overwrite user data.
            runCatching {
                if (file.exists()) {
                    file.copyTo(File(context.filesDir, "corrupted_state_${System.currentTimeMillis()}.json"), overwrite = false)
                }
            }
            writeBlocked = true
            _loadError.value = "本地数据文件读取异常，已自动保留损坏原件副本且暂停自动覆盖写入。请通过「我的 → 数据备份 → 导入备份恢复」载入你的备份 ZIP；恢复成功后即可继续使用。"
            return createFreshState(mode = "clean", onboardingDone = true)
        }
        // 公开发布统一为「干净状态 + 新手引导」，不再按 flavor 预置作者个人基线（体测/训练历史）。
        // 老用户同签名覆盖安装时走上面的已有状态加载，个人数据与 AI 对话原样保留；
        // 作者原始基线仅保存在私有备份与历史版本中，不进入公开源码/安装包的全新安装流程。
        return createFreshState(mode = "clean", onboardingDone = false)
    }

    private fun normalize(s: AppState): AppState {
        return LogicV2.normalize(s, BuildConfig.VERSION_CODE)
    }

    /** Must be called while holding mutex. fsync tmp -> rotate old main into .bak -> atomic rename new tmp into main. */
    private fun writeAtomicLocked(text: String, rotateBak: Boolean = true) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (rotateBak && file.exists() && file.length() > 0L) {
            runCatching {
                java.io.FileOutputStream(bakTmpFile).use { fos ->
                    file.inputStream().use { it.copyTo(fos) }
                    fos.fd.sync()
                }
                if (!bakTmpFile.renameTo(bakFile)) {
                    bakTmpFile.copyTo(bakFile, overwrite = true)
                    bakTmpFile.delete()
                }
            }
        }
        java.io.FileOutputStream(tmpFile).use { fos ->
            fos.write(bytes)
            fos.fd.sync()
        }
        if (!tmpFile.renameTo(file)) {
            tmpFile.copyTo(file, overwrite = true)
            tmpFile.delete()
        }
    }

    fun createFreshState(mode: String = "clean", onboardingDone: Boolean = true): AppState {
        val fresh = when (mode) {
            "author" -> AppState(
                schemaVersion = 2,
                activePhase = "P1",
                selectedPlanId = "p1a",
                plans = SeedData.defaultPlans(),
                draft = draftForPlan(SeedData.defaultPlans().first()),
                history = SeedData.seedHistory(),
                mealPresets = SeedData.defaultMealPresets(),
                bodyScans = listOf(SeedData.initialBodyScan()),
                settings = SeedData.defaultSettings(),
                seededBaseline = true,
                userProfile = UserProfile(nickname = "迷亭", bioGoal = "减脂增肌 · 降内脏脂肪 · 挺拔体态"),
                onboardingDone = onboardingDone,
                lastAppVersionCode = BuildConfig.VERSION_CODE
            )
            else -> AppState(
                schemaVersion = 2,
                activePhase = "P1",
                selectedPlanId = "gen_push",
                plans = SeedData.genericStarterPlans(),
                draft = draftForPlan(SeedData.genericStarterPlans().first()),
                history = emptyList(),
                mealPresets = SeedData.defaultMealPresets(),
                bodyScans = emptyList(),
                settings = SeedData.defaultSettings(),
                seededBaseline = false,
                userProfile = UserProfile(nickname = "朋友", bioGoal = "科学增肌 · 健康减脂"),
                onboardingDone = onboardingDone,
                lastAppVersionCode = BuildConfig.VERSION_CODE
            )
        }
        return com.personal.fitlog.core.plugin.PluginLifecycle.ensureDefaultPluginsSeeded(fresh)
    }

    private suspend fun applyRestoredSuspend(newState: AppState, forceOnboardingDone: Boolean?) = withContext(Dispatchers.IO) {
        mutex.withLock {
            var n = normalize(newState)
            if (forceOnboardingDone != null) n = n.copy(onboardingDone = forceOnboardingDone)
            // V2.14.0: restored/imported state must not reuse another device/snapshot's AI undo slot.
            n = com.personal.fitlog.core.coach.FitCommandBus.stripUndoForRestore(n)
            val text = json.encodeToString(AppState.serializer(), n)
            val myV: Long
            val oldState: AppState
            synchronized(stateLock) {
                oldState = _state.value
                _state.value = n
                writeBlocked = false
                _loadError.value = null
                myV = writeVersion.incrementAndGet()
            }
            try {
                writeAtomicLocked(text)
                synchronized(stateLock) {
                    lastPersistedVersion.set(maxOf(lastPersistedVersion.get(), myV))
                }
                _saveError.value = null
                runCatching { com.personal.fitlog.reminder.ReminderScheduler.schedule(context, n.settings.reminders) }
            } catch (e: Throwable) {
                synchronized(stateLock) {
                    if (writeVersion.get() == myV) _state.value = oldState
                }
                _saveError.value = "恢复写入磁盘失败：${e.message ?: "存储异常"}，原数据未丢失。"
                throw e
            }
        }
    }

    fun applyRestoredStateSync(newState: AppState, forceOnboardingDone: Boolean? = true) {
        runBlocking { applyRestoredSuspend(newState, forceOnboardingDone) }
    }

    fun applyRestoredState(newState: AppState) {
        applyRestoredStateSync(newState, forceOnboardingDone = true)
    }

    private fun persist(snapshot: AppState, version: Long) {
        scope.launch {
            mutex.withLock {
                if (writeBlocked) return@withLock
                if (version < lastPersistedVersion.get() || version < writeVersion.get()) return@withLock
                runCatching {
                    val text = json.encodeToString(AppState.serializer(), snapshot)
                    writeAtomicLocked(text)
                    lastPersistedVersion.set(version)
                }.onSuccess {
                    _saveError.value = null
                }.onFailure { err ->
                    android.util.Log.e("FitRepository", "persist failed", err)
                    _saveError.value = "本地保存失败（${err.message ?: "磁盘或数据异常"}），当前修改尚未写入磁盘。请点此重试，暂勿清理后台！"
                }
            }
        }
    }

    fun update(transform: (AppState) -> AppState): Boolean {
        var next: AppState? = null
        var v = 0L
        synchronized(stateLock) {
            if (writeBlocked) return false
            val prev = _state.value
            val rawNext = LogicV2.sanitizeFinite(transform(prev))
            // V2.14.0: any manual mutation of plans/draft after an AI apply invalidates the persistent undo snapshot.
            val n = com.personal.fitlog.core.coach.FitCommandBus.reconcileAfterUpdate(prev, rawNext)
            _state.value = n
            next = n
            v = writeVersion.incrementAndGet()
        }
        persist(next!!, v)
        return true
    }

    /** Synchronously flushes latest state to disk atomically. Safe to call from onPause. */
    fun flushNow(): Boolean {
        if (writeBlocked) return false
        var ok = true
        runBlocking {
            withTimeoutOrNull(2500L) {
                mutex.withLock {
                    if (writeBlocked) { ok = false; return@withLock }
                    runCatching {
                        val snap = _state.value
                        val v = writeVersion.get()
                        writeAtomicLocked(json.encodeToString(AppState.serializer(), snap))
                        lastPersistedVersion.set(maxOf(lastPersistedVersion.get(), v))
                    }.onSuccess {
                        _saveError.value = null
                    }.onFailure { err ->
                        ok = false
                        android.util.Log.e("FitRepository", "flushNow failed", err)
                        _saveError.value = "本地保存失败（${err.message ?: "磁盘或数据异常"}），当前修改尚未写入磁盘。请点此重试，暂勿清理后台！"
                    }
                }
            } ?: run { ok = false }
        }
        return ok
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) = update { s -> s.copy(settings = transform(s.settings)) }

    /** V2.14.0: accumulate self-provided API usage (tokens/calls/last call) locally. Cost is estimated in UI from current unit prices. */
    fun recordOwnAiUsage(ev: com.personal.fitlog.ai.AiUsageEvent) {
        update { s ->
            val st = s.settings
            s.copy(settings = st.copy(
                aiUsageCalls = st.aiUsageCalls + 1,
                aiUsagePromptTokens = (st.aiUsagePromptTokens + ev.promptTokens.coerceAtLeast(0L)).coerceAtLeast(0L),
                aiUsageCompletionTokens = (st.aiUsageCompletionTokens + ev.completionTokens.coerceAtLeast(0L)).coerceAtLeast(0L),
                aiUsageLastAtMs = ev.atMs,
                aiUsageLastModel = ev.model.ifBlank { st.aiModel },
                aiUsageLastHadUsage = ev.hasUsage
            ))
        }
    }

    fun installPluginPackage(pkg: com.personal.fitlog.model.PluginPackage, fillOnly: Boolean = false): Result<String> {
        if (writeBlocked) return Result.failure(IllegalStateException("当前处于数据保护模式（本地文件读写已暂停），请先在「我的」恢复备份后再安装插件"))
        val targetName = pkg.name
        val kind = pkg.kind
        var applyOk = false
        val res = runCatching {
            val ok = update { current -> com.personal.fitlog.core.plugin.PluginLifecycle.install(current, pkg, fillOnly = fillOnly, appVersionCode = BuildConfig.VERSION_CODE, revocations = current.pluginRevocations) }
            applyOk = ok
            if (!ok) throw IllegalStateException("当前处于数据保护模式，安装未执行")
        }
        if (res.isFailure) return Result.failure(res.exceptionOrNull() ?: IllegalStateException("安装失败"))
        val msg = when {
            fillOnly -> "已补齐「${targetName}」缺失内容（你修改过的课表与搭配保持不变）"
            kind == "calculator" -> "已安装插件「${targetName}」，已加入工具箱"
            kind == "plan_pack" -> "已安装插件「${targetName}」，课表已放入「训练 → 训练日（自定义/插件包分组）」"
            kind == "meal_preset_pack" -> "已安装插件「${targetName}」，搭配已加入「饮食 → 常吃搭配」（点右上角「全部 ›」展开）"
            kind == "poster_theme" -> "已安装海报皮肤「${targetName}」，可在「我的 → 设置中心 → 外观与主题」或「汇报 → 海报配色」选用"
            kind == "ai_prompt_pack" -> "已安装插件「${targetName}」，风格已加入 AI 识菜面板"
            kind == "cycle_tracker" || kind == "habit_tracker" || kind == "interval_timer" || kind == "recipe_pack" || kind == "recovery_pack" || kind == "sdui_screen" ->
                "已安装「${targetName}」，可在「工具与插件 → 功能插件」或「我的 → 已装功能插件」一键打开"
            kind == "theme_pack" -> "已安装界面主题「${targetName}」，可在「我的 → 设置中心 → 外观与主题」选用"
            kind == "home_card" || kind == "report_block" -> "已安装「${targetName}」，首页 / 汇报会自动显示对应卡片"
            else -> "已安装插件「${targetName}」"
        }
        return Result.success(msg)
    }

    fun setPluginPackageEnabled(pluginId: String, enabled: Boolean) = update { current ->
        com.personal.fitlog.core.plugin.PluginLifecycle.setEnabled(current, pluginId, enabled)
    }

    fun uninstallPluginPackage(pluginId: String, removeImported: Boolean = false) = update { current ->
        com.personal.fitlog.core.plugin.PluginLifecycle.uninstall(current, pluginId, removeImported)
    }

    /** G4.3: replace the market revocation list (from market/revocations.json) and disable blocked installed versions. */
    fun setPluginRevocations(entries: List<com.personal.fitlog.model.PluginRevocationEntry>): Boolean = update { current ->
        com.personal.fitlog.core.plugin.PluginRevocationPolicy.enforceRevocations(current, entries)
    }

    /** G4.3: record a local-only plugin report/complaint (never auto-uploaded; copyable as text). */
    fun reportPlugin(pkg: com.personal.fitlog.model.PluginPackage, reason: String, detail: String = ""): Result<String> {
        return runCatching {
            val entry = com.personal.fitlog.core.plugin.PluginReportPolicy.buildReport(pkg, pkg.version, reason, detail)
            val ok = update { current ->
                current.copy(pluginReports = com.personal.fitlog.core.plugin.PluginReportPolicy.sanitizeReports(listOf(entry) + current.pluginReports))
            }
            if (!ok) throw IllegalStateException("当前处于数据保护模式，举报未保存")
            "已记录举报（仅本机保存，可在「举报记录」复制举报信息发送给维护者）"
        }
    }

    fun clearPluginReports(): Boolean = update { current -> current.copy(pluginReports = emptyList()) }

    /** G4.3: restore the previous package snapshot (one-step local rollback; rejects missing/revoked targets). */
    fun rollbackPluginPackage(pluginId: String): Result<String> {
        if (writeBlocked) return Result.failure(IllegalStateException("当前处于数据保护模式（本地文件读写已暂停），请先在「我的」恢复备份后再回滚插件"))
        var msg = ""
        return runCatching {
            val ok = update { current ->
                val prev = current.pluginRollbacks[pluginId] ?: throw IllegalArgumentException("没有可回滚的历史版本")
                val next = com.personal.fitlog.core.plugin.PluginLifecycle.rollback(current, pluginId, BuildConfig.VERSION_CODE)
                msg = "已回滚「${prev.name}」到 v${prev.version}"
                next
            }
            if (!ok) throw IllegalStateException("当前处于数据保护模式，回滚未执行")
            msg
        }
    }

    fun setPluginEnabled(pluginId: String, enabled: Boolean) {
        updateSettings { st ->
            st.copy(
                enabledPlugins = st.enabledPlugins + (pluginId to enabled),
                moduleNutrition = if (pluginId == "nutrition") enabled else st.moduleNutrition,
                moduleBody = if (pluginId == "body") enabled else st.moduleBody,
                moduleSupplements = if (pluginId == "supplements") enabled else st.moduleSupplements
            )
        }
        com.personal.fitlog.core.plugin.PluginRegistry.eventBus.publish("plugin_toggled", pluginId to enabled)
    }

    fun getDay(date: String): DayNutrition = _state.value.nutritionDays[date] ?: DayNutrition(date, mode = "auto")
    private fun hasWorkoutOn(date: String): Boolean = _state.value.history.any { it.date == date }

    // ==================== Training Draft & Rotation ====================

    fun setActivePhase(phase: String, discardDraft: Boolean = false) {
        update { s ->
            val nextPlan = s.plans.filter { it.phase == phase }.sortedBy { it.code }
            val chosenId = if (nextPlan.any { it.id == s.selectedPlanId }) s.selectedPlanId else nextPlan.firstOrNull()?.id.orEmpty()
            val chosenPlan = nextPlan.firstOrNull { it.id == chosenId }
            val draftInPhase = s.draft != null && nextPlan.any { it.id == s.draft?.planId }
            val hasChecked = s.draft?.exercises?.any { ex -> ex.sets.any { it.done } } == true
            val newDraft = when {
                draftInPhase -> s.draft
                chosenPlan == null -> if (discardDraft) null else s.draft
                discardDraft || !hasChecked -> draftForPlan(chosenPlan)
                else -> s.draft
            }
            com.personal.fitlog.core.plugin.PluginLifecycle.reconcilePlanPointers(
                s.copy(draft = newDraft, selectedPlanId = newDraft?.planId ?: chosenId, activePhase = newDraft?.phase ?: phase)
            )
        }
    }

    fun draftForPlan(plan: WorkoutPlan): WorkoutDraft {
        val usedDraftExIds = mutableSetOf<String>()
        val now = System.currentTimeMillis()
        val today = LocalDate.now().toString()
        return WorkoutDraft(
            planId = plan.id, planName = plan.name, phase = plan.phase, code = plan.code,
            date = today, startEpochMs = now, startedAtMs = null,
            exercises = plan.exercises.map { rawEx ->
                val e = com.personal.fitlog.core.CardioMetricCatalog.normalizePlanExercise(rawEx)
                var exId = e.id.ifBlank { "ex_${plan.id}_u" }
                var suffix = 1
                val baseCand = exId
                while (usedDraftExIds.contains(exId)) { exId = "${baseCand}_$suffix"; suffix++ }
                usedDraftExIds.add(exId)
                DraftExercise(
                    planExId = exId, name = e.name, libId = e.libId, pattern = e.pattern,
                    targetSets = e.sets, minReps = e.minReps, maxReps = e.maxReps,
                    stepKg = e.stepKg, restSec = e.restSec, isDuration = e.isDuration, isBodyweight = e.isBodyweight,
                    notes = e.notes, perSide = e.perSide && !e.name.contains("高脚杯"),
                    metricType = Engine.metricTypeOf(e),
                    targetMinutes = e.targetMinutes,
                    targetDistanceKm = e.targetDistanceKm,
                    targetSpeedKmh = e.targetSpeedKmh,
                    targetInclinePct = e.targetInclinePct,
                    targetResistanceLevel = e.targetResistanceLevel,
                    targetCadence = e.targetCadence,
                    sets = List(e.sets) {
                        val mt = Engine.metricTypeOf(e)
                        SetEntry(
                            kg = if (e.isBodyweight) 0.0 else e.weightKg, reps = e.minReps, warmup = false, done = false,
                            minutes = if (mt == "cardio_dist_time") (if (e.targetMinutes > 0) e.targetMinutes.toDouble() else 20.0) else 0.0,
                            distanceKm = if (mt == "cardio_dist_time") e.targetDistanceKm.coerceAtLeast(0.0) else 0.0
                        )
                    }
                )
            },
            cardioNote = ""
        )
    }

    fun selectPlan(planId: String, discardDraft: Boolean = false) {
        update { s ->
            val target = s.plans.firstOrNull { it.id == planId } ?: return@update s
            val existingDraft = s.draft
            val hasChecked = existingDraft?.exercises?.any { ex -> ex.sets.any { it.done } } == true
            val newDraft = when {
                existingDraft != null && existingDraft.planId == target.id -> existingDraft
                !hasChecked -> draftForPlan(target)
                discardDraft -> draftForPlan(target)
                else -> existingDraft // UI will ask for confirmation
            }
            s.copy(
                selectedPlanId = if (newDraft?.planId == target.id) target.id else existingDraft?.planId ?: target.id,
                draft = newDraft,
                activePhase = if (target.phase in listOf("P1", "P2", "CUSTOM")) target.phase else s.activePhase
            )
        }
    }

    fun ensureDraftForSelected() {
        update { s ->
            if (s.draft != null) s
            else {
                val plan = s.plans.firstOrNull { it.id == s.selectedPlanId } ?: s.plans.firstOrNull() ?: return@update s
                s.copy(selectedPlanId = plan.id, draft = draftForPlan(plan))
            }
        }
    }

    fun discardDraft() = update { s ->
        val plan = s.plans.firstOrNull { it.id == s.selectedPlanId }
        s.copy(draft = plan?.let { draftForPlan(it) })
    }

    fun resetDraftSets() = update { s ->
        val d = s.draft ?: return@update s
        s.copy(draft = d.copy(exercises = d.exercises.map { ex -> ex.copy(sets = ex.sets.map { it.copy(done = false) }) }))
    }

    /** Restores a previously captured draft.exercises list (used for Snackbar Undo of reset/remove/complete-remaining). */
    fun restoreDraftExercises(exercises: List<DraftExercise>) = update { s ->
        s.draft?.let { s.copy(draft = it.copy(exercises = exercises)) } ?: s
    }

    fun updateDraftNotes(cardio: String, notes: String) = update { s ->
        s.draft?.let { d -> s.copy(draft = d.copy(cardioNote = cardio, notes = notes)) } ?: s
    }

    /** V2.10.1: configure rest seconds on the current draft exercise; optionally sync it into the training-day template. */
    fun updateDraftRestSec(exIdx: Int, restSec: Int, applyToTemplate: Boolean = false) {
        val sec = restSec.coerceIn(0, 600)
        update { s ->
            val d = s.draft ?: return@update s
            val ex = d.exercises.getOrNull(exIdx) ?: return@update s
            val newDraft = d.copy(exercises = d.exercises.mapIndexed { i, e -> if (i == exIdx) e.copy(restSec = sec) else e })
            val newPlans = if (applyToTemplate) {
                s.plans.map { pl ->
                    if (pl.id == d.planId) pl.copy(exercises = pl.exercises.map { pe -> if (pe.id == ex.planExId) pe.copy(restSec = sec) else pe })
                    else pl
                }
            } else s.plans
            s.copy(draft = newDraft, plans = newPlans)
        }
    }

    /** Toggles set completion; returns true if it became DONE (to trigger rest timer). */
    fun toggleSet(exIdx: Int, setIdx: Int): Pair<Boolean, Int> {
        var becameDone = false
        var restSec = 90
        update { s ->
            val d = s.draft ?: return@update s
            val ex = d.exercises.getOrNull(exIdx) ?: return@update s
            val st = ex.sets.getOrNull(setIdx) ?: return@update s
            becameDone = !st.done
            restSec = ex.restSec
            val newSets = ex.sets.mapIndexed { i, e ->
                if (i == setIdx) {
                    e.copy(done = becameDone, reps = if (st.reps <= 0) ex.minReps else st.reps)
                } else e
            }
            val newExList = d.exercises.mapIndexed { i, e -> if (i == exIdx) ex.copy(sets = newSets) else e }
            val firstStart = if (becameDone && !st.warmup && d.startedAtMs == null) System.currentTimeMillis() else d.startedAtMs
            val startDate = if (becameDone && !st.warmup && d.startedAtMs == null) LocalDate.now().toString() else d.date
            s.copy(draft = d.copy(exercises = newExList, startedAtMs = firstStart, startEpochMs = firstStart ?: d.startEpochMs, date = startDate))
        }
        return Pair(becameDone, restSec)
    }

    fun updateSet(exIdx: Int, setIdx: Int, kg: Double? = null, reps: Int? = null, warmup: Boolean? = null, applyToRest: Boolean = false, distanceKm: Double? = null, minutes: Double? = null) {
        update { s ->
            val d = s.draft ?: return@update s
            val ex = d.exercises.getOrNull(exIdx) ?: return@update s
            val newSets = ex.sets.mapIndexed { i, st ->
                if (i == setIdx || (applyToRest && i > setIdx)) {
                    st.copy(
                        kg = if (kg != null && (i == setIdx || st.kg == ex.sets[setIdx].kg)) kg else st.kg,
                        reps = if (reps != null && (i == setIdx || st.reps == ex.sets[setIdx].reps)) reps else st.reps,
                        warmup = if (i == setIdx && warmup != null) warmup else st.warmup,
                        distanceKm = if (distanceKm != null && (i == setIdx || st.distanceKm == ex.sets[setIdx].distanceKm)) distanceKm.coerceIn(0.0, 300.0) else st.distanceKm,
                        minutes = if (minutes != null && (i == setIdx || st.minutes == ex.sets[setIdx].minutes)) minutes.coerceIn(0.0, 600.0) else st.minutes
                    )
                } else st
            }
            s.copy(draft = d.copy(exercises = d.exercises.mapIndexed { i, e -> if (i == exIdx) ex.copy(sets = newSets) else e }))
        }
    }

    /** Sets per-set RIR (0..5, 5 means 5+; null clears). Per-set only, never bulk-applied. */
    fun setSetRir(exIdx: Int, setIdx: Int, rir: Int?) {
        update { s ->
            val d = s.draft ?: return@update s
            val ex = d.exercises.getOrNull(exIdx) ?: return@update s
            if (setIdx !in ex.sets.indices) return@update s
            val cleanRir = rir?.coerceIn(0, 5)
            val newSets = ex.sets.mapIndexed { i, st -> if (i == setIdx) st.copy(rir = cleanRir) else st }
            s.copy(draft = d.copy(exercises = d.exercises.mapIndexed { i, e -> if (i == exIdx) ex.copy(sets = newSets) else e }))
        }
    }

    fun setAllSetsWeight(exIdx: Int, kg: Double) {
        update { s ->
            val d = s.draft ?: return@update s
            val ex = d.exercises.getOrNull(exIdx) ?: return@update s
            val newEx = ex.copy(sets = ex.sets.map { it.copy(kg = kg.coerceAtLeast(0.0)) })
            s.copy(draft = d.copy(exercises = d.exercises.mapIndexed { i, e -> if (i == exIdx) newEx else e }))
        }
    }

    fun applyLastSessionToDraftExercise(exIdx: Int) {
        val snap = _state.value
        val d = snap.draft ?: return
        val ex = d.exercises.getOrNull(exIdx) ?: return
        val lastRec = Engine.findLastExerciseRecord(snap.history, ex.libId, ex.name) ?: return
        val lastWorking = lastRec.sets.filter { !it.warmup }.ifEmpty { lastRec.sets }
        update { s ->
            val dd = s.draft ?: return@update s
            val ee = dd.exercises.getOrNull(exIdx) ?: return@update s
            val newSets = ee.sets.mapIndexed { i, st ->
                val ref = lastWorking.getOrElse(i.coerceAtMost(lastWorking.lastIndex)) { lastWorking.last() }
                if (st.done) st else st.copy(kg = ref.kg, reps = ref.reps, distanceKm = if (ref.distanceKm > 0) ref.distanceKm else st.distanceKm, minutes = if (ref.minutes > 0) ref.minutes else st.minutes)
            }
            s.copy(draft = dd.copy(exercises = dd.exercises.mapIndexed { i, e -> if (i == exIdx) e.copy(sets = newSets) else e }))
        }
    }

    fun addSet(exIdx: Int) = update { s ->
        val d = s.draft ?: return@update s
        val ex = d.exercises.getOrNull(exIdx) ?: return@update s
        val last = ex.sets.lastOrNull() ?: SetEntry(ex.minReps.toDouble(), ex.minReps)
        s.copy(draft = d.copy(exercises = d.exercises.mapIndexed { i, e -> if (i == exIdx) e.copy(sets = e.sets + last.copy(done = false)) else e }))
    }

    fun removeLastSet(exIdx: Int) = update { s ->
        val d = s.draft ?: return@update s
        val ex = d.exercises.getOrNull(exIdx) ?: return@update s
        if (ex.sets.size <= 1) s
        else s.copy(draft = d.copy(exercises = d.exercises.mapIndexed { i, e -> if (i == exIdx) e.copy(sets = e.sets.dropLast(1)) else e }))
    }

    fun removeDraftExercise(exIdx: Int) = update { s ->
        val d = s.draft ?: return@update s
        s.copy(draft = d.copy(exercises = d.exercises.filterIndexed { i, _ -> i != exIdx }))
    }

    private fun appendPe(s: AppState, pe: PlanExercise, alsoSaveToTemplate: Boolean = false): AppState {
        val d = s.draft ?: WorkoutDraft(
            planId = "free_${System.currentTimeMillis()}",
            planName = "自由训练",
            phase = if (s.activePhase in listOf("P1", "P2", "CUSTOM")) s.activePhase else "CUSTOM",
            code = "自由",
            date = LocalDate.now().toString(),
            startEpochMs = System.currentTimeMillis(),
            startedAtMs = null,
            exercises = emptyList(),
            cardioNote = ""
        )
        val newEx = DraftExercise(
            planExId = pe.id, name = pe.name, libId = pe.libId, pattern = pe.pattern,
            targetSets = pe.sets, minReps = pe.minReps, maxReps = pe.maxReps, stepKg = pe.stepKg,
            restSec = pe.restSec, isDuration = pe.isDuration, isBodyweight = pe.isBodyweight, notes = pe.notes,
            perSide = pe.perSide,
            metricType = Engine.metricTypeOf(pe),
            targetMinutes = pe.targetMinutes,
            targetDistanceKm = pe.targetDistanceKm,
            sets = List(pe.sets) {
                val mt = Engine.metricTypeOf(pe)
                SetEntry(
                    if (pe.isBodyweight) 0.0 else pe.weightKg, pe.minReps, false, false,
                    minutes = if (mt == "cardio_dist_time") (if (pe.targetMinutes > 0) pe.targetMinutes.toDouble() else 20.0) else 0.0,
                    distanceKm = if (mt == "cardio_dist_time") (if (pe.targetDistanceKm > 0) pe.targetDistanceKm else 3.0) else 0.0
                )
            }
        )
        val newDraft = d.copy(exercises = d.exercises + newEx)
        val newPlans = if (alsoSaveToTemplate) {
            s.plans.map { p ->
                if (p.id == d.planId) {
                    p.copy(
                        exercises = PlanTemplateMerger.mergePlanExercise(p.exercises, pe),
                        userModified = true
                    )
                } else p
            }
        } else s.plans
        return s.copy(draft = newDraft, plans = newPlans)
    }

    /** Add exercise ONLY to today's active draft (does not modify saved template or navigate away). */
    /** V2.4.1: 把一次历史训练的实际完成组载入为今日草稿（不修改训练日模板；是否覆盖已勾草稿由 UI 确认）。 */
    fun loadDraftFromHistory(sessionId: String): Boolean {
        var ok = false
        update { s ->
            val sess = s.history.firstOrNull { it.id == sessionId } ?: return@update s
            val draft = HistoryDraftBuilder.build(sess, s.plans)
            if (draft.exercises.isEmpty()) return@update s
            ok = true
            s.copy(draft = draft, selectedPlanId = draft.planId.ifBlank { s.selectedPlanId })
        }
        return ok
    }

    fun addToDraftOnly(pe: PlanExercise) = update { s ->
        val peWithUniqueId = if (s.draft?.exercises?.any { it.planExId == pe.id } == true) pe.copy(id = pe.id + "_c" + System.currentTimeMillis()) else pe
        appendPe(s, peWithUniqueId, alsoSaveToTemplate = false)
    }

    /**
     * 将当前草稿里模板缺失的动作合并回对应训练日模板；已存在动作不覆盖组次。
     * 返回实际新增到模板的动作数。自由训练（无对应模板）返回 0。
     */
    fun syncDraftExercisesToPlan(planId: String? = null): Int {
        var added = 0
        update { s ->
            val draft = s.draft ?: return@update s
            val targetId = planId ?: draft.planId
            val plan = s.plans.firstOrNull { it.id == targetId } ?: return@update s
            val merged = PlanTemplateMerger.mergeDraftExercises(plan.exercises, draft.exercises)
            added = merged.size - plan.exercises.size
            if (added <= 0) return@update s
            val newPlans = s.plans.map { p ->
                if (p.id == plan.id) p.copy(exercises = merged, userModified = true) else p
            }
            s.copy(plans = newPlans)
        }
        return added
    }

    /** 计算当前草稿相对训练日模板缺失、可回写的动作数（供 UI 提前展示确认）。 */
    fun missingTemplateExerciseCount(planId: String? = null): Int {
        val s = _state.value
        val draft = s.draft ?: return 0
        val targetId = planId ?: draft.planId
        val plan = s.plans.firstOrNull { it.id == targetId } ?: return 0
        return PlanTemplateMerger.missingDraftExercises(plan.exercises, draft.exercises).size
    }

    fun addPlanExerciseToDraft(pe: PlanExercise, alsoSaveToTemplate: Boolean = false) = update { s ->
        val peWithUniqueId = if (s.draft?.exercises?.any { it.planExId == pe.id } == true) pe.copy(id = pe.id + "_c" + System.currentTimeMillis()) else pe
        appendPe(s, peWithUniqueId, alsoSaveToTemplate = alsoSaveToTemplate)
    }

    fun addCustomExerciseToPlan(name: String, sets: Int, minReps: Int, maxReps: Int, kg: Double, step: Double, rest: Int, isDuration: Boolean, alsoSaveToTemplate: Boolean = false) {
        val pe = PlanExercise(
            id = "pe_" + System.currentTimeMillis(),
            name = name, libId = "", sets = sets.coerceAtLeast(1), minReps = minReps.coerceAtLeast(1),
            maxReps = maxOf(minReps, maxReps).coerceAtLeast(1), weightKg = kg.coerceAtLeast(0.0),
            stepKg = step.coerceAtLeast(0.0), restSec = rest.coerceAtLeast(0), isDuration = isDuration,
            isBodyweight = kg == 0.0, pattern = Engine.guessPattern(name)
        )
        update { s -> appendPe(s, pe, alsoSaveToTemplate = alsoSaveToTemplate) }
    }

    fun addCustomExerciseToTemplate(name: String, sets: Int, minReps: Int, maxReps: Int, kg: Double, step: Double, rest: Int, isDuration: Boolean) {
        val pe = PlanExercise(
            id = "pe_" + System.currentTimeMillis(),
            name = name, libId = "", sets = sets.coerceAtLeast(1), minReps = minReps.coerceAtLeast(1),
            maxReps = maxOf(minReps, maxReps).coerceAtLeast(1), weightKg = kg.coerceAtLeast(0.0),
            stepKg = step.coerceAtLeast(0.0), restSec = rest.coerceAtLeast(0), isDuration = isDuration,
            isBodyweight = kg == 0.0, pattern = Engine.guessPattern(name)
        )
        update { s -> appendPe(s, pe, alsoSaveToTemplate = true) }
    }

    /** Archives all checked sets into history, updates template last weights, and advances rotation pointer. */
    fun finishWorkout(cardioNote: String, notes: String): WorkoutSession? {
        val now = System.currentTimeMillis()
        var result: WorkoutSession? = null
        update { s ->
            val d = s.draft ?: return@update s
            val recs = mutableListOf<ExerciseRecord>()
            for (ex in d.exercises) {
                if (ex.sets.none { it.done && !it.warmup }) continue // never archive pure warmup-only into a "0 working set" session
                val mt = Engine.metricTypeOf(ex)
                val doneSets = ex.sets.filter { it.done }.map { SetRecord(kg = it.kg, reps = it.reps, warmup = it.warmup, distanceKm = it.distanceKm, minutes = it.minutes, rir = if (it.warmup) null else it.rir?.coerceIn(0, 5)) }
                if (doneSets.isNotEmpty()) {
                    recs.add(ExerciseRecord(name = ex.name, libId = ex.libId, pattern = ex.pattern, isDuration = ex.isDuration || mt == "cardio_dist_time", sets = doneSets, metricType = mt))
                }
            }
            if (recs.isEmpty()) return@update s
            val vol = recs.sumOf { r ->
                val mt = Engine.metricTypeOf(r)
                if (r.isDuration || mt == "cardio_dist_time" || mt == "assist_reps" || Engine.isStretchExercise(r.name, r.pattern)) 0.0
                else r.sets.filter { !it.warmup }.sumOf { s -> s.kg * s.reps }
            }
            val totalWorking = recs.sumOf { r -> r.sets.count { !it.warmup } }
            val realStart = d.startedAtMs ?: (now - 45 * 60_000L)
            val durationSec = (((now - realStart) / 1000L)).coerceIn(60L, 3 * 3600L).toInt()
            val sessionDate = LocalDate.now().toString().let { todayStr -> if (d.startedAtMs != null && d.date <= todayStr) d.date else todayStr }
            val session = WorkoutSession(
                id = "ws_$now",
                date = sessionDate,
                startEpochMs = realStart,
                endEpochMs = now,
                durationSec = durationSec,
                planId = d.planId,
                planName = d.planName,
                phase = d.phase,
                code = d.code,
                volumeKg = vol,
                totalSets = totalWorking,
                records = recs,
                cardioNote = cardioNote,
                notes = notes
            )
            result = session

            // Update template weights to last working weight used so next session remembers
            val updatedPlans = s.plans.map { p ->
                if (p.id != d.planId) p else p.copy(
                    exercises = p.exercises.map { pe ->
                        val draftEx = d.exercises.firstOrNull { it.planExId == pe.id }
                        val workingKgs = draftEx?.sets?.filter { it.done && !it.warmup }?.map { it.kg }?.filter { it > 0 }
                            ?: emptyList()
                        val lastW = workingKgs.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                        val draftMt = draftEx?.let { Engine.metricTypeOf(it) } ?: Engine.metricTypeOf(pe)
                        if (lastW != null && !pe.isBodyweight && draftMt == "weight_reps") pe.copy(weightKg = lastW) else pe
                    }
                )
            }

            // Advance rotation within current phase ONLY when finishing an existing template plan by ID.
            val phasePlans = updatedPlans.filter { it.phase == d.phase }.sortedBy { it.code }
            val curIdx = phasePlans.indexOfFirst { it.id == d.planId }
            val nextPlan = if (curIdx >= 0 && phasePlans.isNotEmpty()) phasePlans[(curIdx + 1) % phasePlans.size] else null

            val todayNut = s.nutritionDays[sessionDate]
            val newNutMap = if (todayNut == null) s.nutritionDays + (sessionDate to DayNutrition(sessionDate, mode = "auto"))
                else if (todayNut.mode == "rest") s.nutritionDays + (sessionDate to todayNut.copy(mode = "auto")) else s.nutritionDays
            val nextDraft = nextPlan?.let { draftForPlan(it) }
            com.personal.fitlog.core.plugin.PluginLifecycle.reconcilePlanPointers(
                s.copy(
                    plans = updatedPlans,
                    history = listOf(session) + s.history,
                    nutritionDays = newNutMap,
                    draft = nextDraft,
                    selectedPlanId = nextPlan?.id ?: if (nextDraft == null) (phasePlans.firstOrNull { it.id == s.selectedPlanId }?.id ?: phasePlans.firstOrNull()?.id ?: updatedPlans.firstOrNull()?.id.orEmpty()) else s.selectedPlanId,
                    activePhase = nextPlan?.phase ?: s.activePhase
                )
            )
        }
        result?.let { rs -> attachHeartRateAsync(rs.id, rs.startEpochMs, rs.endEpochMs) }
        if (result != null) {
            runCatching { com.personal.fitlog.timer.RestTimerService.skip(context) }
        }
        return result
    }

    fun markHcSynced(sessionId: String, hcRecordId: String) = update { s ->
        s.copy(history = s.history.map { if (it.id == sessionId) it.copy(hcRecordId = hcRecordId.ifBlank { "synced" }) else it })
    }

    fun deleteHistory(id: String) = update { s -> s.copy(history = s.history.filterNot { it.id == id }) }

    fun toggleFix(id: String) = update { s ->
        s.copy(fixesDone = if (id in s.fixesDone) s.fixesDone - id else s.fixesDone + id)
    }

    /** V2.4: records a missing exercise search term locally (deduped, capped at 100). Returns true when newly stored. */
    fun reportMissingExerciseSearch(query: String): Boolean {
        val clean = query.trim().replace(Regex("\\s+"), " ").take(40)
        if (clean.isBlank()) return false
        var added = false
        update { s ->
            val key = clean.lowercase()
            if (s.exerciseSearchFeedback.size >= 100 || s.exerciseSearchFeedback.any { it.lowercase() == key }) s
            else {
                added = true
                s.copy(exerciseSearchFeedback = s.exerciseSearchFeedback + clean)
            }
        }
        return added
    }

    // ==================== Nutrition ====================

    private fun ensureDay(s: AppState, date: String): Pair<AppState, DayNutrition> {
        val existing = s.nutritionDays[date]
        val day = existing ?: DayNutrition(date = date, mode = "auto")
        return Pair(s.copy(nutritionDays = s.nutritionDays + (date to day)), day)
    }

    private fun putDay(s: AppState, day: DayNutrition) = s.copy(nutritionDays = s.nutritionDays + (day.date to day))

    fun setDayMode(date: String, mode: String) = update { s ->
        val (s1, d) = ensureDay(s, date); putDay(s1, d.copy(mode = mode))
    }

    fun addWater(date: String, deltaMl: Int) = update { s ->
        val (s1, d) = ensureDay(s, date); putDay(s1, d.copy(waterMl = (d.waterMl + deltaMl).coerceAtLeast(0)))
    }

    fun toggleCreatine(date: String) = update { s ->
        val (s1, d) = ensureDay(s, date); putDay(s1, d.copy(creatine = !d.creatine))
    }

    fun addMeal(date: String, slotId: String, name: String, kcal: Double, protein: Double, carb: Double = 0.0, fat: Double = 0.0, savePreset: Boolean = false, note: String = ""): MealItem {
        val item = MealItem(id = "m_${System.currentTimeMillis()}_${(100..999).random()}", slotId = slotId, name = name, kcal = kcal, proteinG = protein, carbG = carb, fatG = fat, timeMs = System.currentTimeMillis(), note = note.take(200))
        update { s ->
            val (s1, d) = ensureDay(s, date)
            // Logging a meal NEVER truncates or drops existing mealPresets! Only savePreset=true prepends one (up to 150 cap).
            val presets = if (savePreset && s1.mealPresets.size < com.personal.fitlog.core.plugin.PluginValidator.MAX_MEAL_PRESETS) {
                listOf(MealPreset("pr_${System.currentTimeMillis()}", slotId, name, kcal, protein, carb, fat)) + s1.mealPresets
            } else s1.mealPresets
            putDay(s1.copy(mealPresets = presets), d.copy(meals = d.meals + item))
        }
        return item
    }

    /** Logical delete only when deletePhotosNow=false so Snackbar Undo can restore photos intact. */
    fun deleteMeal(date: String, mealId: String, deletePhotosNow: Boolean = true) {
        val target = _state.value.nutritionDays[date]?.meals?.firstOrNull { it.id == mealId }
        update { s ->
            val (s1, d) = ensureDay(s, date)
            val cleaned = s1.copy(checkIns = s1.checkIns.map { if (it.linkedMealId == mealId) it.copy(linkedMealId = null) else it })
            putDay(cleaned, d.copy(meals = d.meals.filterNot { it.id == mealId }))
        }
        if (target != null && deletePhotosNow) cleanupUnreferencedPhotos(target.photoNames)
    }

    fun cleanupOrphanPhotos(candidates: List<String>) = cleanupUnreferencedPhotos(candidates)

    private fun cleanupUnreferencedPhotos(candidates: List<String>) {
        if (candidates.isEmpty()) return
        val refs = LogicV2.allReferencedPhotos(_state.value)
        PhotoStorage.deletePhotos(context, candidates.filterNot { it in refs }.distinct())
    }

    fun addPreset(slotId: String, name: String, kcal: Double, protein: Double, carb: Double, fat: Double) = update { s ->
        if (s.mealPresets.size >= com.personal.fitlog.core.plugin.PluginValidator.MAX_MEAL_PRESETS) s
        else s.copy(mealPresets = listOf(MealPreset("pr_${System.currentTimeMillis()}", slotId, name, kcal, protein, carb, fat)) + s.mealPresets)
    }

    fun updatePreset(updated: MealPreset) = update { s ->
        s.copy(mealPresets = s.mealPresets.map { if (it.id == updated.id) updated.copy(originPluginId = it.originPluginId) else it })
    }

    fun deletePreset(id: String) = update { s -> s.copy(mealPresets = s.mealPresets.filterNot { it.id == id }) }

    fun saveSensorSteps(date: String, steps: Int) = update { s ->
        if (steps < 0) s else {
            val (s1, d) = ensureDay(s, date)
            if (d.sensorSteps == steps) s else putDay(s1, d.copy(sensorSteps = steps.coerceIn(0, 200_000)))
        }
    }

    fun attachSessionHeartRate(sessionId: String, bpm: Int) = update { s ->
        if (bpm !in 30..240) s else s.copy(history = s.history.map { if (it.id == sessionId) it.copy(avgHeartRate = bpm) else it })
    }

    private fun attachHeartRateAsync(sessionId: String, startMs: Long, endMs: Long) {
        scope.launch(Dispatchers.IO) {
            val hr = runCatching { com.personal.fitlog.health.HealthConnectHelper(context).readAverageHeartRate(startMs, endMs) }.getOrNull()
            if (hr != null) attachSessionHeartRate(sessionId, hr)
        }
    }

    fun saveManualHealth(date: String, activeKcal: Double?, steps: Int?, sleepHours: Double?) = update { s ->
        val (s1, d) = ensureDay(s, date)
        putDay(s1, d.copy(manualActiveKcal = activeKcal, manualSteps = steps, manualSleepHours = sleepHours))
    }

    // ==================== Body Scans ====================

    fun upsertScan(scan: BodyScan) = update { s ->
        val filtered = s.bodyScans.filterNot { it.id == scan.id }
        s.copy(bodyScans = (filtered + scan.copy(updatedAt = System.currentTimeMillis())).sortedByDescending { it.date })
    }

    fun deleteScan(id: String) = update { s -> s.copy(bodyScans = s.bodyScans.filterNot { it.id == id }) }

    // ==================== Plans & Import ====================

    fun importPlans(newPlans: List<WorkoutPlan>) = update { s ->
        val existingIds = s.plans.map { it.id }.toMutableSet()
        val toAdd = mutableListOf<WorkoutPlan>()
        val ts = System.currentTimeMillis()
        for ((idx, raw) in newPlans.withIndex()) {
            val normPhase = if (raw.phase in listOf("P1", "P2", "CUSTOM")) raw.phase else "CUSTOM"
            val p = raw.copy(phase = normPhase, isCustom = normPhase == "CUSTOM" || raw.isCustom)
            if (p.id !in existingIds) {
                toAdd.add(p)
                existingIds.add(p.id)
            } else {
                val cur = s.plans.firstOrNull { it.id == p.id } ?: toAdd.firstOrNull { it.id == p.id }
                if (cur == null) {
                    toAdd.add(p.copy(originPluginId = ""))
                    existingIds.add(p.id)
                    continue
                }
                if (cur != p) {
                    val newId = "${p.id}_imp_${ts}_$idx"
                    toAdd.add(p.copy(id = newId, name = "${p.name}（导入）", isCustom = true))
                    existingIds.add(newId)
                }
            }
        }
        if (toAdd.isEmpty()) return@update s
        val mergedPlans = s.plans + toAdd
        val firstTarget = toAdd.first()
        val currentDraftHasChecks = s.draft?.exercises?.any { ex -> ex.sets.any { it.done } } == true
        if (currentDraftHasChecks) {
            s.copy(plans = mergedPlans)
        } else {
            s.copy(
                plans = mergedPlans,
                activePhase = if (firstTarget.phase in listOf("P1", "P2", "CUSTOM")) firstTarget.phase else s.activePhase,
                selectedPlanId = firstTarget.id,
                draft = draftForPlan(firstTarget)
            )
        }
    }

    fun savePlanTemplate(plan: WorkoutPlan) = update { s ->
        val existing = s.plans.firstOrNull { it.id == plan.id }
        val toSave = plan.copy(
            originPluginId = existing?.originPluginId ?: plan.originPluginId,
            userModified = if (existing != null && (existing.originPluginId.isNotBlank() || existing.userModified)) true else plan.userModified
        )
        val newPlans = if (existing != null) s.plans.map { if (it.id == toSave.id) toSave else it } else s.plans + toSave
        val hasChecked = s.draft?.exercises?.any { ex -> ex.sets.any { it.done } } == true
        val newDraft = when {
            s.draft?.planId != toSave.id -> s.draft
            !hasChecked -> draftForPlan(toSave)
            // V2.3.3: even with checked sets in progress, keep the draft header name in sync after a rename
            else -> s.draft?.copy(planName = toSave.name)
        }
        com.personal.fitlog.core.plugin.PluginLifecycle.reconcilePlanPointers(s.copy(plans = newPlans, draft = newDraft))
    }

    fun deletePlan(id: String) = update { s ->
        val remaining = s.plans.filterNot { it.id == id }
        val hasChecked = s.draft?.exercises?.any { ex -> ex.sets.any { it.done } } == true
        val draftRemoved = s.draft?.planId == id
        val newDraft = when {
            !draftRemoved -> s.draft
            hasChecked -> s.draft // NEVER wipe in-progress checked sets even when deleting the last template
            remaining.isEmpty() -> null
            else -> draftForPlan(remaining.first())
        }
        com.personal.fitlog.core.plugin.PluginLifecycle.reconcilePlanPointers(s.copy(plans = remaining, draft = newDraft))
    }

    /**
     * Applies a starter template option. Returns a human-readable summary message.
     * - replaceExisting=false: appends only missing templates (dedup by name), never deletes existing plans, never touches history.
     * - replaceExisting=true: replaces plan templates only (history / bodyScans / meals untouched).
     * If user has checked sets in an ongoing draft and replaceExisting=false, imported plans are added without interrupting the session.
     */
    fun applyStarterTemplatePack(option: com.personal.fitlog.core.SeedData.StarterTemplateOption, replaceExisting: Boolean = false): String {
        if (option.plans.isEmpty()) return "该模板包为空，未执行"
        val ts = System.currentTimeMillis()
        val incoming = option.plans.mapIndexed { idx, pl ->
            val newId = "tpl_${option.key}_${idx}_$ts"
            val newExs = pl.exercises.mapIndexed { ei, e -> e.copy(id = "${e.id}_${ts}_$ei") }
            pl.copy(
                id = newId, exercises = newExs,
                source = com.personal.fitlog.core.PlanStandards.SRC_STARTER,
                batchTitle = option.title.trim().take(30),
                createdAtMs = ts
            )
        }
        var msg = ""
        update { s ->
            val hasChecked = s.draft?.exercises?.any { ex -> ex.sets.any { it.done } } == true
            if (replaceExisting) {
            val first = incoming.first()
            msg = "已整套替换为「${option.title}」（${incoming.size} 个训练日），历史训练与体测记录保持不变"
            s.copy(
                plans = incoming,
                activePhase = first.phase,
                selectedPlanId = first.id,
                draft = draftForPlan(first)
            )
        } else {
            val existingNames = s.plans.map { it.name }.toSet()
            val toAdd = incoming.filterNot { it.name in existingNames }
            val mergedPlans = s.plans + toAdd
            if (s.plans.isEmpty()) {
                // When user has NO templates yet, loading starter templates should switch right to the first one to start training
                val targetPlan = toAdd.firstOrNull() ?: mergedPlans.first()
                msg = "已为你准备好「${option.title}」，当前课表已切到「${targetPlan.name}」，可直接开始训练"
                s.copy(
                    plans = mergedPlans,
                    activePhase = targetPlan.phase,
                    selectedPlanId = targetPlan.id,
                    draft = draftForPlan(targetPlan)
                )
            } else {
                // Non-empty library "并存追加": NEVER yanks user away from their current selected workout!
                msg = if (toAdd.isEmpty()) "这套模板里的训练日已都在你的计划列表中，当前课表未变动" else "已把 ${toAdd.size} 个新训练日并存追加到「训练日」，当前正在练的课表未变"
                s.copy(plans = mergedPlans)
            }
        }
        }
        return msg
    }

    fun restoreDefaultPlans() = update { s ->
        val defaults = if (s.seededBaseline) SeedData.defaultPlans() else SeedData.genericStarterPlans()
        val defaultIds = defaults.map { it.id }.toSet()
        // Preserve EVERY non-default plan regardless of phase (user-created P1/P2 plans and plugin plans are never deleted!)
        val keptNonDefault = s.plans.filter { it.id !in defaultIds }
        val newPlans = defaults + keptNonDefault
        val first = defaults.first()
        val hasChecked = s.draft?.exercises?.any { ex -> ex.sets.any { it.done } } == true
        val newDraft = if (hasChecked && s.draft != null) s.draft else draftForPlan(first)
        com.personal.fitlog.core.plugin.PluginLifecycle.reconcilePlanPointers(
            s.copy(
                plans = newPlans,
                draft = newDraft,
                activePhase = if (newDraft != null) newDraft.phase else first.phase,
                selectedPlanId = if (newDraft != null) newDraft.planId else first.id
            )
        )
    }

    fun addCustomLibraryExercise(lib: LibraryExercise) = update { s -> s.copy(customExercises = s.customExercises + lib) }

    fun setCustomMedia(libId: String, uri: String) = update { s ->
        s.copy(customMedia = if (uri.isBlank()) s.customMedia - libId else s.customMedia + (libId to uri))
    }

    // ==================== Health Connect ====================

    /** V2.5.0: anonymous install id for public trial API gateway (generated once, stored locally). */
    fun ensureTrialInstallId(): String {
        val cur = _state.value.settings.aiTrialInstallId
        if (cur.isNotBlank()) return cur
        val newId = "fl_" + java.util.UUID.randomUUID().toString().replace("-", "").take(24)
        update { s ->
            if (s.settings.aiTrialInstallId.isNotBlank()) s
            else s.copy(settings = s.settings.copy(aiTrialInstallId = newId))
        }
        return _state.value.settings.aiTrialInstallId.ifBlank { newId }
    }

    fun updateHealthCache(cache: HealthDailyCache) = update { s ->
        s.copy(healthDaily = s.healthDaily + (cache.date to cache))
    }

    // ==================== Backup / Restore ====================

    /** Always redacts API keys — raw unredacted state JSON is never exposed for sharing. */
    fun exportFullJson(): String {
        val st = _state.value
        return prettyJson.encodeToString(AppState.serializer(), st.copy(settings = st.settings.copy(aiKey = "", aiVisionKey = "", baiduApiKey = "", baiduSecretKey = "")))
    }

    fun restoreFullJson(text: String): Result<String> = runCatching {
        val root = kotlinx.serialization.json.Json.parseToJsonElement(text.trim().removePrefix("```json").removeSuffix("```").trim())
        require(root is kotlinx.serialization.json.JsonObject && (root.containsKey("schemaVersion") || root.containsKey("plans"))) { "这不是有效的 FitLog 状态备份 JSON" }
        val decoded = decodeStateJson(text)
        applyRestoredStateSync(decoded, forceOnboardingDone = true)
        "成功恢复备份（含 ${state.value.history.size} 条训练、${state.value.bodyScans.size} 条体测记录）"
    }

    fun resetAllToPersonalSeed() {
        val currentKeys = _state.value.settings
        val fresh = createFreshState("author", onboardingDone = true).copy(
            settings = SeedData.defaultSettings().copy(
                themeSkin = currentKeys.themeSkin,
                aiKey = currentKeys.aiKey, aiVisionKey = currentKeys.aiVisionKey,
                baiduApiKey = currentKeys.baiduApiKey, baiduSecretKey = currentKeys.baiduSecretKey,
                aiUrl = currentKeys.aiUrl, aiModel = currentKeys.aiModel
            )
        )
        applyRestoredStateSync(fresh, forceOnboardingDone = true)
    }

    /** Full wipe for handing phone / sharing app to friends: removes .bak, snapshots, photos, cached tokens and keys. */
    fun resetAllToCleanSeed() {
        runBlocking {
            mutex.withLock {
                val fresh = createFreshState("clean", onboardingDone = false)
                val text = json.encodeToString(AppState.serializer(), fresh)
                // Wipe private backup directory & snapshots
                runCatching { File(context.filesDir, "backups").listFiles()?.forEach { it.delete() } }
                runCatching { context.filesDir.listFiles()?.filter { it.name.startsWith("corrupted_state_") }?.forEach { it.delete() } }
                runCatching { bakFile.delete(); bakTmpFile.delete(); tmpFile.delete() }
                // Wipe all stored photos (none belong to clean fresh state)
                runCatching { PhotoStorage.photosDir(context).listFiles()?.forEach { it.delete() } }
                // Wipe cached OAuth tokens & shared prefs
                runCatching { context.getSharedPreferences("fitlog_baidu_oauth", Context.MODE_PRIVATE).edit().clear().commit() }
                runCatching { context.getSharedPreferences("fitlog_reminders", Context.MODE_PRIVATE).edit().clear().commit() }
                runCatching { context.getSharedPreferences("fitlog_market_remote", Context.MODE_PRIVATE).edit().clear().commit() }
                // V2.14.0: knowledge-center local data must not survive a "彻底清空" handoff wipe.
                runCatching { context.getSharedPreferences("fitlog_coach_tutorials", Context.MODE_PRIVATE).edit().clear().commit() }
                runCatching { context.getSharedPreferences("fitlog_kp_feedback", Context.MODE_PRIVATE).edit().clear().commit() }
                runCatching { com.personal.fitlog.timer.RestTimerService.skip(context) }
                runCatching { File(context.cacheDir, "shared").listFiles()?.forEach { it.delete() } }
                runCatching { File(context.cacheDir, "camera").listFiles()?.forEach { it.delete() } }
                // Write fresh state atomically without resurrecting old bak
                writeAtomicLocked(text, rotateBak = false)
                runCatching { File(context.filesDir, "fitlog_state.json.bak").writeText(text, Charsets.UTF_8) }
                synchronized(stateLock) {
                    _state.value = fresh
                    writeBlocked = false
                    _loadError.value = null
                    val v = writeVersion.incrementAndGet()
                    lastPersistedVersion.set(v)
                }
            }
        }
        runCatching { com.personal.fitlog.reminder.ReminderScheduler.schedule(context, _state.value.settings.reminders) }
    }

    // ==================== V2: Profile & Onboarding ====================


    private fun estimateTargetsForProfile(profile: UserProfile): AppSettings {
        val refWeight = (22.0 * (profile.heightCm / 100.0) * (profile.heightCm / 100.0)).coerceIn(42.0, 100.0)
        val bmr = LogicV2.estimateBmr(profile, refWeight)
        val trainK = (bmr * 1.45 - 120.0).coerceAtLeast(bmr).toInt() / 50 * 50
        val restK = (bmr * 1.35 - 120.0).coerceAtLeast(bmr * 1.05).toInt() / 50 * 50
        val pro = (refWeight * 1.6).toInt().coerceIn(70, 180)
        return SeedData.defaultSettings().copy(
            trainDayTargetKcal = trainK,
            restDayTargetKcal = restK,
            trainDayProteinG = pro,
            restDayProteinG = pro - 8
        )
    }

    /** V2.10.0 compatibility overload for onboarding basic+rhythm fields; full self-assessment fields default empty. */
    fun completeOnboarding(
        mode: String, nickname: String, heightCm: Double, age: Int, gender: String, weightKg: Double? = null,
        bedTime: String = "02:00", wakeTime: String = "11:00", workoutTime: String = "17:30",
        mealCount: Int = 3, mealRhythmNote: String = "", eveningSnack: String = ""
    ) {
        completeOnboarding(
            mode,
            UserProfile(
                nickname = nickname, heightCm = heightCm, age = age, gender = gender,
                bedTime = bedTime, wakeTime = wakeTime, workoutTime = workoutTime,
                mealCount = mealCount, mealRhythmNote = mealRhythmNote, eveningSnack = eveningSnack
            ),
            weightKg
        )
    }

    fun completeOnboarding(mode: String, rawProfile: UserProfile, weightKg: Double? = null) {
        fun hm(raw: String, fb: String): String = raw.trim().takeIf { Regex("^([01]\\d|2[0-3]):[0-5]\\d$").matches(it) } ?: fb
        val rawGoalList = (if (rawProfile.goalTypes.isNotEmpty()) rawProfile.goalTypes
            else rawProfile.goalType.split("、", "+", ",", "，").map { it.trim() })
            .map { it.trim() }.filter { it.isNotBlank() }.distinct().take(4)
        val profile = rawProfile.copy(
            nickname = rawProfile.nickname.trim().ifBlank { "朋友" },
            heightCm = (if (rawProfile.heightCm.isFinite()) rawProfile.heightCm else 170.0).coerceIn(120.0, 230.0),
            age = rawProfile.age.coerceIn(12, 100),
            bioGoal = rawProfile.bioGoal.trim().ifBlank { "科学增肌 · 健康减脂" },
            wakeTime = hm(rawProfile.wakeTime, "11:00"),
            workoutTime = hm(rawProfile.workoutTime, "17:30"),
            bedTime = hm(rawProfile.bedTime, "02:00"),
            mealCount = rawProfile.mealCount.coerceIn(1, 6),
            mealRhythmNote = rawProfile.mealRhythmNote.trim().take(160),
            eveningSnack = rawProfile.eveningSnack.trim().take(30),
            goalType = rawGoalList.joinToString("、").take(40),
            goalTypes = rawGoalList,
            trainingLevel = rawProfile.trainingLevel.trim().take(20),
            weeklyDays = rawProfile.weeklyDays.coerceIn(1, 7),
            trainingPlace = rawProfile.trainingPlace.trim().ifBlank { "健身房" }.take(20),
            injuryNote = rawProfile.injuryNote.trim().take(120),
            dietPreference = rawProfile.dietPreference.trim().take(120),
            dailyActivity = rawProfile.dailyActivity.trim().take(20),
            sleepQuality = rawProfile.sleepQuality.trim().take(20),
            dietContext = rawProfile.dietContext.trim().take(20),
            targetWeightKg = rawProfile.targetWeightKg?.takeIf { it.isFinite() && it in 30.0..300.0 },
            trainingNote = rawProfile.trainingNote.trim().take(160)
        )
        val estSettings = estimateTargetsForProfile(profile)
        val estSettingsWithWeight = if (weightKg != null && weightKg.isFinite() && weightKg in 25.0..250.0) {
            val bmr = LogicV2.estimateBmr(profile, weightKg)
            val trainK = (bmr * 1.45 - 120.0).coerceAtLeast(bmr).toInt() / 50 * 50
            val restK = (bmr * 1.35 - 120.0).coerceAtLeast(bmr * 1.05).toInt() / 50 * 50
            estSettings.copy(
                trainDayTargetKcal = trainK,
                restDayTargetKcal = restK,
                trainDayProteinG = (weightKg * 1.6).toInt().coerceIn(70, 180),
                restDayProteinG = ((weightKg * 1.6).toInt() - 8).coerceIn(60, 170)
            )
        } else estSettings

        update { s ->
            // Build on top of current state `s` — NEVER wipe existing history / nutritionDays / Keys / plugins if ever re-entered.
            val finalSettings = s.settings.copy(
                trainDayTargetKcal = estSettingsWithWeight.trainDayTargetKcal,
                restDayTargetKcal = estSettingsWithWeight.restDayTargetKcal,
                trainDayProteinG = estSettingsWithWeight.trainDayProteinG,
                restDayProteinG = estSettingsWithWeight.restDayProteinG
            )
            val hasChecked = s.draft?.exercises?.any { ex -> ex.sets.any { it.done } } == true
            val base = when (mode) {
                "author_full" -> {
                    if (s.plans.isNotEmpty()) s else {
                        val tpl = SeedData.defaultPlans()
                        s.copy(plans = tpl, selectedPlanId = tpl.first().id, draft = draftForPlan(tpl.first()), activePhase = tpl.first().phase, seededBaseline = true)
                    }
                }
                "templates_only" -> {
                    val tplPlans = SeedData.defaultPlans()
                    val keepCustom = if (s.history.isEmpty()) emptyList() else s.plans.filter { it.id !in tplPlans.map { t -> t.id }.toSet() }
                    val newPlans = tplPlans + keepCustom
                    val targetDraft = if (hasChecked && s.draft != null) s.draft else draftForPlan(tplPlans.first())
                    s.copy(
                        plans = newPlans, selectedPlanId = targetDraft.planId, activePhase = targetDraft.phase, draft = targetDraft,
                        seededBaseline = false
                    )
                }
                else -> {
                    val curPlans = if (s.plans.isNotEmpty()) s.plans else SeedData.genericStarterPlans()
                    val first = curPlans.first()
                    val targetDraft = if (s.draft != null && s.draft.exercises.isNotEmpty()) s.draft else draftForPlan(first)
                    s.copy(plans = curPlans, draft = targetDraft, selectedPlanId = targetDraft.planId, activePhase = targetDraft.phase, seededBaseline = false)
                }
            }
            val newScans = if (weightKg != null && weightKg.isFinite() && weightKg in 25.0..250.0) {
                val todayStr = LocalDate.now().toString()
                val existsToday = s.bodyScans.any { it.date == todayStr }
                if (existsToday) base.bodyScans else base.bodyScans + BodyScan(id = "scan_${System.currentTimeMillis()}", date = todayStr, source = "manual", updatedAt = System.currentTimeMillis(), weightKg = weightKg)
            } else base.bodyScans
            base.copy(userProfile = profile, settings = finalSettings, bodyScans = newScans, onboardingDone = true)
        }
        flushNow()
    }

    fun updateProfile(transform: (UserProfile) -> UserProfile) = update { s ->
        s.copy(userProfile = transform(s.userProfile))
    }

    // ==================== V2: Meals with photos & Undo ====================

    fun addMealWithPhotos(date: String, slotId: String, name: String, kcal: Double, protein: Double, carb: Double = 0.0, fat: Double = 0.0, savePreset: Boolean = false, photoNames: List<String> = emptyList(), aiDetail: MealAiDetail? = null): MealItem {
        val item = MealItem(id = "m_${System.currentTimeMillis()}_${(100..999).random()}", slotId = slotId, name = name, kcal = kcal, proteinG = protein, carbG = carb, fatG = fat, timeMs = System.currentTimeMillis(), photoNames = photoNames, aiDetail = aiDetail)
        update { s ->
            val (s1, d) = ensureDay(s, date)
            val presets = if (savePreset && s1.mealPresets.size < com.personal.fitlog.core.plugin.PluginValidator.MAX_MEAL_PRESETS) {
                listOf(MealPreset("pr_${System.currentTimeMillis()}", slotId, name, kcal, protein, carb, fat)) + s1.mealPresets
            } else s1.mealPresets
            putDay(s1.copy(mealPresets = presets), d.copy(meals = d.meals + item))
        }
        return item
    }

    fun restoreMeal(date: String, item: MealItem) = update { s ->
        val (s1, d) = ensureDay(s, date)
        if (d.meals.any { it.id == item.id }) s1 else putDay(s1, d.copy(meals = d.meals + item))
    }

    // ==================== V2: Coach Check-in & Feedback ====================

    fun addCheckIn(item: CheckInItem, syncToMeals: Boolean = false, syncToBody: Boolean = false, mealAiDetail: MealAiDetail? = null): CheckInItem {
        var finalItem = item
        update { s ->
            var curState = s
            var linkedMealId: String? = item.linkedMealId
            if (syncToMeals && item.type == "meal" && (item.kcal ?: 0) > 0) {
                val pair = addMealWithPhotosInternal(curState, item.date, item.slotId ?: "lunch", item.title, (item.kcal ?: 0).toDouble(), (item.proteinG ?: 0).toDouble(), 0.0, 0.0, item.photoNames, mealAiDetail)
                curState = pair.second
                linkedMealId = pair.first.id
            }
            if (syncToBody && item.type == "body" && (item.weightKg != null || item.waistCm != null)) {
                val scan = BodyScan(
                    id = "scan_${System.currentTimeMillis()}",
                    date = item.date, source = "manual", updatedAt = System.currentTimeMillis(),
                    weightKg = item.weightKg, waistCm = item.waistCm, notes = item.note
                )
                curState = curState.copy(bodyScans = (curState.bodyScans.filterNot { it.id == scan.id } + scan).sortedByDescending { it.date })
            }
            finalItem = item.copy(linkedMealId = linkedMealId)
            val list = listOf(finalItem) + curState.checkIns.filterNot { it.id == finalItem.id }
            return@update curState.copy(checkIns = list)
        }
        return finalItem
    }

    private fun addMealWithPhotosInternal(s: AppState, date: String, slotId: String, name: String, kcal: Double, pro: Double, carb: Double, fat: Double, photos: List<String>, aiDetail: MealAiDetail? = null): Pair<MealItem, AppState> {
        val mi = MealItem(id = "m_${System.currentTimeMillis()}_${(100..999).random()}", slotId = slotId, name = name, kcal = kcal, proteinG = pro, carbG = carb, fatG = fat, timeMs = System.currentTimeMillis(), photoNames = photos, aiDetail = aiDetail)
        val (s1, d) = ensureDay(s, date)
        val s2 = putDay(s1, d.copy(meals = d.meals + mi))
        return Pair(mi, s2)
    }

    fun createWorkoutCheckIn(session: WorkoutSession, note: String = ""): CheckInItem {
        val existing = _state.value.checkIns.firstOrNull { it.linkedSessionId == session.id }
        if (existing != null) return existing
        val item = CheckInItem(
            id = "ci_${System.currentTimeMillis()}",
            type = "workout",
            date = session.date,
            timeMs = session.endEpochMs,
            title = session.planName,
            note = listOf(session.cardioNote, session.notes, note).map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString("；"),
            tags = buildList {
                add("力量训练完成")
                add("${session.totalSets} 组")
                if (session.volumeKg > 0) add("容量 ${session.volumeKg.toInt()}kg")
                if (session.durationSec > 0) add("用时 ${(session.durationSec / 60).coerceAtLeast(1)} 分钟")
            }.take(4),
            volumeKg = session.volumeKg.toInt(),
            durationSec = session.durationSec,
            setsDone = session.totalSets,
            linkedSessionId = session.id
        )
        update { s -> s.copy(checkIns = listOf(item) + s.checkIns) }
        return item
    }

    fun deleteCheckIn(id: String, alsoDeleteMeal: Boolean = false) {
        val item = _state.value.checkIns.firstOrNull { it.id == id }
        update { s ->
            var ns = s.copy(checkIns = s.checkIns.filterNot { it.id == id })
            if (alsoDeleteMeal && item?.linkedMealId != null) {
                val day = ns.nutritionDays[item.date]
                if (day != null) {
                    ns = ns.copy(nutritionDays = ns.nutritionDays + (item.date to day.copy(meals = day.meals.filterNot { it.id == item.linkedMealId })))
                }
            }
            ns
        }
        if (item != null) cleanupUnreferencedPhotos(item.photoNames)
    }

    fun toggleStarCheckIn(id: String) = update { s ->
        s.copy(checkIns = s.checkIns.map { if (it.id == id) it.copy(starred = !it.starred) else it })
    }

    fun addCoachFeedback(checkInId: String, text: String) {
        if (text.isBlank()) return
        val fb = CoachFeedback(id = "fb_${System.currentTimeMillis()}_${(10..99).random()}", text = text.trim(), timeMs = System.currentTimeMillis())
        update { s ->
            s.copy(checkIns = s.checkIns.map { c ->
                if (c.id == checkInId) c.copy(coachFeedback = c.coachFeedback + fb) else c
            })
        }
    }

    fun toggleFeedbackResolved(checkInId: String, feedbackId: String) = update { s ->
        s.copy(checkIns = s.checkIns.map { c ->
            if (c.id == checkInId) c.copy(coachFeedback = c.coachFeedback.map { f -> if (f.id == feedbackId) f.copy(resolved = !f.resolved) else f }) else c
        })
    }

    fun deleteCoachFeedback(checkInId: String, feedbackId: String) = update { s ->
        s.copy(checkIns = s.checkIns.map { c ->
            if (c.id == checkInId) c.copy(coachFeedback = c.coachFeedback.filterNot { f -> f.id == feedbackId }) else c
        })
    }

    // ==================== V2: Tutorials, Lessons, Body Photos, QoL ====================

    fun addTutorialLink(libId: String, title: String, url: String) {
        if (url.isBlank()) return
        update { s ->
            val old = s.customTutorials[libId] ?: emptyList()
            val t = title.trim().ifBlank { "收藏的教程" }
            s.copy(customTutorials = s.customTutorials + (libId to (old + TutorialLink(t, url.trim()))))
        }
    }

    fun removeTutorialLink(libId: String, index: Int) = update { s ->
        val old = s.customTutorials[libId] ?: emptyList()
        val next = old.filterIndexed { i, _ -> i != index }
        s.copy(customTutorials = s.customTutorials + (libId to next))
    }

    fun toggleLessonLearned(lessonId: String) = update { s ->
        s.copy(learnedLessons = if (lessonId in s.learnedLessons) s.lessonRemoved(lessonId) else s.learnedLessons + lessonId)
    }

    private fun AppState.lessonRemoved(id: String) = learnedLessons.filterNot { it == id }

    fun addBodyPhotoRecord(photoName: String, label: String, date: String) {
        val rec = BodyPhotoRecord(id = "bp_${System.currentTimeMillis()}_${(10..99).random()}", date = date, photoName = photoName, label = label)
        var droppedPhotos: List<String> = emptyList()
        update { s ->
            val combined = listOf(rec) + s.bodyPhotoRecords
            val kept = combined.take(120)
            val dropped = combined.drop(120).map { it.photoName }
            droppedPhotos = dropped
            s.copy(bodyPhotoRecords = kept)
        }
        cleanupUnreferencedPhotos(droppedPhotos)
    }

    fun deleteBodyPhotoRecord(id: String) {
        val rec = _state.value.bodyPhotoRecords.firstOrNull { it.id == id }
        update { s -> s.copy(bodyPhotoRecords = s.bodyPhotoRecords.filterNot { it.id == id }) }
        if (rec != null) cleanupUnreferencedPhotos(listOf(rec.photoName))
    }

    /** Gym peak-hour swap: keeps position & set count, resets weight/reps/done to new exercise safe starting values. Returns true if muscle group changed. */
    fun swapDraftExercise(exIdx: Int, lib: LibraryExercise): Boolean {
        var patternChanged = false
        update { s ->
            val d = s.draft ?: return@update s
            val ex = d.exercises.getOrNull(exIdx) ?: return@update s
            patternChanged = ex.pattern != lib.pattern
            val targetKg = if (lib.isDuration || lib.equipment.contains("徒手") || lib.equipment.contains("弹力带")) 0.0 else lib.defaultWeightKg
            val isBw = targetKg <= 0.0
            val targetMinR = if (lib.isDuration) 30 else if (ex.minReps in 6..20 && !ex.isDuration) ex.minReps else 12
            val targetMaxR = if (lib.isDuration) 45 else maxOf(targetMinR, minOf(ex.maxReps, targetMinR + 5))
            val targetRest = lib.restSec.coerceIn(0, 600)
            val newEx = ex.copy(
                planExId = ex.planExId + "_sw" + (100..999).random(),
                name = lib.name, libId = lib.id, pattern = lib.pattern,
                minReps = targetMinR, maxReps = targetMaxR,
                stepKg = if (targetKg in 0.5..3.5) 1.0 else 2.5,
                restSec = targetRest,
                isDuration = lib.isDuration,
                isBodyweight = isBw,
                notes = "替换自「${ex.name}」，重量已重置为起步参考值，请先轻重量试做 1 组确认",
                perSide = lib.equipment.contains("哑铃") && !lib.name.contains("高脚杯") && !lib.name.contains("仰卧上拉"),
                sets = List(ex.targetSets.coerceAtLeast(1)) {
                    SetEntry(kg = targetKg, reps = targetMinR, warmup = false, done = false)
                }
            )
            s.copy(draft = d.copy(exercises = d.exercises.mapIndexed { i, e -> if (i == exIdx) newEx else e }))
        }
        return patternChanged
    }

    fun updateMeal(date: String, item: MealItem): Boolean {
        var ok = false
        update { s ->
            val day = s.nutritionDays[date] ?: return@update s
            if (day.meals.none { it.id == item.id }) return@update s
            ok = true
            val clean = item.copy(
                name = item.name.trim().take(60).ifBlank { "未命名餐食" },
                kcal = (if (item.kcal.isFinite()) item.kcal else 0.0).coerceIn(0.0, 3000.0),
                proteinG = (if (item.proteinG.isFinite()) item.proteinG else 0.0).coerceIn(0.0, 300.0),
                carbG = (if (item.carbG.isFinite()) item.carbG else 0.0).coerceIn(0.0, 600.0),
                fatG = (if (item.fatG.isFinite()) item.fatG else 0.0).coerceIn(0.0, 250.0),
                note = item.note.take(200),
                slotId = item.slotId.take(32)
            )
            putDay(s, day.copy(meals = day.meals.map { if (it.id == item.id) clean else it }))
        }
        return ok
    }

    /** Prepends 5 dynamic warm-up items to today's draft (warmup=true -> excluded from working tonnage). Returns count added. */
    fun addWarmupDynamicToDraft(): Int {
        val lib = allLibrary().filter { it.category == "练前动态热身" }.take(8)
        var added = 0
        update { s ->
            val d = s.draft ?: return@update s
            val existingLib = d.exercises.map { it.libId }.toSet()
            val picks = lib.filter { it.id !in existingLib }.take(5)
            added = picks.size
            if (picks.isEmpty()) return@update s
            val ts = System.currentTimeMillis()
            val news = picks.mapIndexed { i, l ->
                DraftExercise(
                    planExId = "wu_${ts}_$i", name = l.name, libId = l.id, pattern = "mobility",
                    targetSets = 1, minReps = 30, maxReps = 30, stepKg = 0.0, restSec = 15,
                    isDuration = true, isBodyweight = true, notes = "练前动态热身 · 活动关节不加重量",
                    sets = listOf(SetEntry(kg = 0.0, reps = 30, warmup = true, done = false)), metricType = "duration_sec"
                )
            }
            s.copy(draft = d.copy(exercises = news + d.exercises))
        }
        return added
    }

    /** Appends 4~6 static cooldown stretches tailored to today's trained muscle groups. Returns count added. */
    fun addStretchCooldownToDraft(): Int {
        var added = 0
        val lib = allLibrary().filter { it.category == "练后静态拉伸" }
        update { s ->
            val d = s.draft ?: return@update s
            val namesText = d.exercises.joinToString(" ") { it.name }
            val kws = mutableListOf<String>()
            if (Regex("胸|推|夹胸").containsMatchIn(namesText)) kws += listOf("胸", "肩前", "三头", "三角肌")
            if (Regex("背|拉|划船|下拉|引体").containsMatchIn(namesText)) kws += listOf("背阔", "背", "二头", "斜方", "颈")
            if (Regex("腿|深蹲|腿举|箭步|硬拉|臀").containsMatchIn(namesText)) kws += listOf("股四", "腘绳", "臀", "小腿", "髂腰", "髋", "腿")
            val scored = lib.map { l ->
                val hay = l.name + " " + l.muscles.joinToString(" ") + " " + l.target
                val sc = kws.count { k -> hay.contains(k) }
                Pair(l, sc)
            }.sortedByDescending { it.second }
            val existingLib = d.exercises.map { it.libId }.toSet()
            val picks = scored.map { it.first }.filter { it.id !in existingLib }.take(5)
            added = picks.size
            if (picks.isEmpty()) return@update s
            val ts = System.currentTimeMillis()
            val news = picks.mapIndexed { i, l ->
                DraftExercise(
                    planExId = "cool_${ts}_$i", name = l.name, libId = l.id, pattern = "mobility",
                    targetSets = 2, minReps = 30, maxReps = 30, stepKg = 0.0, restSec = 15,
                    isDuration = true, isBodyweight = true, notes = "练后静态拉伸 · 每侧保持30秒均匀呼吸",
                    sets = listOf(SetEntry(kg = 0.0, reps = 30, warmup = true, done = false), SetEntry(kg = 0.0, reps = 30, warmup = true, done = false)),
                    metricType = "duration_sec"
                )
            }
            s.copy(draft = d.copy(exercises = d.exercises + news))
        }
        return added
    }

    /** Log a past workout from a template with strict ISO date validation (throws IllegalArgumentException on bad/future date). */
    fun logPastWorkout(dateStr: String, plan: WorkoutPlan) {
        val d = runCatching { LocalDate.parse(dateStr.trim()) }.getOrNull()
            ?: throw IllegalArgumentException("日期格式须为 YYYY-MM-DD（如 2026-12-28）")
        require(!d.isAfter(LocalDate.now())) { "补记日期不能晚于今天" }
        val cleanDate = d.toString()
        val now = System.currentTimeMillis()
        val dayStart = d.atTime(18, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val recs = plan.exercises.map { pe ->
            val mt = Engine.metricTypeOf(pe)
            ExerciseRecord(
                name = pe.name, libId = pe.libId, pattern = pe.pattern, isDuration = pe.isDuration || mt == "cardio_dist_time",
                sets = List(pe.sets) {
                    SetRecord(
                        if (pe.isBodyweight) 0.0 else pe.weightKg, pe.minReps, warmup = false,
                        minutes = if (mt == "cardio_dist_time") (if (pe.targetMinutes > 0) pe.targetMinutes.toDouble() else 20.0) else 0.0,
                        distanceKm = if (mt == "cardio_dist_time") (if (pe.targetDistanceKm > 0) pe.targetDistanceKm else 3.0) else 0.0
                    )
                },
                metricType = mt
            )
        }
        val vol = recs.sumOf { r -> val mt = Engine.metricTypeOf(r); if (r.isDuration || mt == "cardio_dist_time" || mt == "assist_reps" || Engine.isStretchExercise(r.name, r.pattern)) 0.0 else r.sets.sumOf { s -> s.kg * s.reps } }
        val sess = WorkoutSession(
            id = "past_${now}_${(100..999).random()}",
            date = cleanDate, startEpochMs = dayStart, endEpochMs = dayStart + 50 * 60_000L, durationSec = 50 * 60,
            planId = plan.id, planName = plan.name, phase = plan.phase, code = plan.code,
            volumeKg = vol, totalSets = recs.sumOf { it.sets.size },
            records = recs, cardioNote = "（补记训练，按模板参考重量归档，可在详情修改）", notes = "补记历史训练"
        )
        update { s ->
            val dayNut = s.nutritionDays[cleanDate]
            val newNut = if (dayNut != null && dayNut.mode == "rest") s.nutritionDays + (cleanDate to dayNut.copy(mode = "auto")) else s.nutritionDays
            s.copy(history = (listOf(sess) + s.history).sortedByDescending { it.endEpochMs }, nutritionDays = newNut)
        }
    }

    /** One-tap complete all remaining sets of an exercise (for fast logging). Returns restSec. */
    fun completeRemainingSets(exIdx: Int): Int {
        var rest = 90
        update { s ->
            val d = s.draft ?: return@update s
            val ex = d.exercises.getOrNull(exIdx) ?: return@update s
            rest = ex.restSec
            val hasUndone = ex.sets.any { !it.done }
            if (!hasUndone) return@update s
            val firstStart = d.startedAtMs ?: System.currentTimeMillis()
            s.copy(draft = d.copy(
                startedAtMs = firstStart,
                startEpochMs = firstStart,
                date = if (d.startedAtMs == null) LocalDate.now().toString() else d.date,
                exercises = d.exercises.mapIndexed { i, e -> if (i == exIdx) e.copy(sets = e.sets.map { it.copy(done = true) }) else e }
            ))
        }
        return rest
    }
}
