package com.infinitestudio.chronoapplock.util

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.infinitestudio.chronoapplock.data.PrefsManager

/**
 * Provides keypad haptic vibration and touch tone feedback based on user preferences.
 */
class HapticsAndSoundHelper(
    context: Context,
    private val prefs: PrefsManager
) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private var toneGenerator: ToneGenerator? = runCatching {
        ToneGenerator(AudioManager.STREAM_SYSTEM, 45)
    }.getOrNull()

    fun onKeyPress() {
        if (prefs.hapticVibrationEnabled) {
            vibrate(22L)
        }
        if (prefs.touchSoundEnabled) {
            runCatching {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 35)
            }
        }
    }

    fun onError() {
        if (prefs.hapticVibrationEnabled) {
            vibrate(140L)
        }
        if (prefs.touchSoundEnabled) {
            runCatching {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_NACK, 120)
            }
        }
    }

    private fun vibrate(durationMs: Long) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            vib.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    fun release() {
        runCatching { toneGenerator?.release() }
        toneGenerator = null
    }
}
