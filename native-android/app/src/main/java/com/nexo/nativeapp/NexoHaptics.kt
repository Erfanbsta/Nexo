package com.nexo.nativeapp

import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings

/** Device-level haptic confirmation for connection and completed-ping events. */
internal object NexoHaptics {
    fun tick(context: Context) {
        val systemHapticsEnabled = runCatching {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1,
            ) != 0
        }.getOrDefault(true)
        if (!systemHapticsEnabled) return

        runCatching {
            val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
                ?: return
            if (!vibrator.hasVibrator()) return
            vibrator.vibrate(VibrationEffect.createOneShot(32L, 110))
        }
    }
}
