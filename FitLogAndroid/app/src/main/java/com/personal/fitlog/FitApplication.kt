package com.personal.fitlog

import android.app.Application
import com.personal.fitlog.data.FitRepository
import com.personal.fitlog.health.HealthConnectHelper
import com.personal.fitlog.health.SystemStepSensor
import com.personal.fitlog.core.coach.CoachHistoryManager
import com.personal.fitlog.data.update.UpdateManager
import java.io.File

class FitApplication : Application() {
    lateinit var repo: FitRepository
        private set
    lateinit var healthHelper: HealthConnectHelper
        private set
    lateinit var stepSensor: SystemStepSensor
        private set
    lateinit var coachHistory: CoachHistoryManager
        internal set
    lateinit var updateManager: UpdateManager
        private set

    override fun onCreate() {
        super.onCreate()
        repo = FitRepository(this)
        // V2.14.0: persist own-key token usage reported by AiClient (local only; never uploaded).
        com.personal.fitlog.ai.AiUsageBus.onUsage = { ev -> runCatching { repo.recordOwnAiUsage(ev) } }
        healthHelper = HealthConnectHelper(this)
        stepSensor = SystemStepSensor(this)
        coachHistory = CoachHistoryManager(File(filesDir, "ai_coach_history.json"))
        updateManager = UpdateManager(this)
        runCatching { stepSensor.startIfPermitted() }
    }
}
