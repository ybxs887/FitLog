package com.personal.fitlog.ui.common

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Haptics & gentle feedback sounds with user-controlled toggles. Never blocks UI, safe release. */
object FeedbackFx {

    private fun vibratorOf(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    /** Crisp light tap vibration (no sound — gym-friendly). */
    fun tick(context: Context, enabled: Boolean) {
        if (!enabled) return
        runCatching {
            val v = vibratorOf(context) ?: return@runCatching
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            } else {
                v.vibrate(VibrationEffect.createOneShot(16L, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
    }

    /** Stronger double-beat for completing a group milestone. */
    fun milestone(context: Context, enabled: Boolean) {
        if (!enabled) return
        runCatching {
            val v = vibratorOf(context) ?: return@runCatching
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 35, 45, 45), -1))
        }
    }

    /** Workout completion chime (two gentle ascending notes) + double vibration. */
    fun success(context: Context, hapticOn: Boolean, soundOn: Boolean) {
        if (hapticOn) {
            runCatching {
                vibratorOf(context)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 45, 55, 100), -1))
            }
        }
        if (soundOn) {
            runCatching {
                val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
                tg.startTone(ToneGenerator.TONE_PROP_ACK, 110)
                Handler(Looper.getMainLooper()).postDelayed({
                    runCatching { tg.startTone(ToneGenerator.TONE_PROP_PROMPT, 170) }
                }, 135L)
                Handler(Looper.getMainLooper()).postDelayed({
                    runCatching { tg.release() }
                }, 650L)
            }
        }
    }
}
