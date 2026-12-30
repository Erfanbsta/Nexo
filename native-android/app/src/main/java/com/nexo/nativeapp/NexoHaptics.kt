package com.nexo.nativeapp

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager

/**
 * One light click for a finished ping test or a new connection.
 *
 * It drives the vibrator directly: View haptic feedback is silently dropped when the phone's
 * touch vibration is off, and the app has its own "Haptic feedback" switch. It is sent as media
 * vibration, so it is also felt while the phone is on silent.
 */
internal object NexoHaptics {
    fun tick(context: Context) {
        runCatching {
            val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
            if (!vibrator.hasVibrator()) return
            val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
            } else {
                vibrator.vibrate(effect)
            }
        }
    }
}
