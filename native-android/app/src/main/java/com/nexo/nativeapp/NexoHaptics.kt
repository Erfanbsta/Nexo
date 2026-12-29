package com.nexo.nativeapp

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Emits a subtle confirmation while respecting both the in-app preference gate
 * and Android's global touch-haptics setting. Prefer the platform semantic API;
 * use the system's short tick effect only when the view API cannot perform it.
 */
internal object NexoHaptics {
    fun tick(context: Context, view: View) {
        val systemEnabled = runCatching {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1,
            ) != 0
        }.getOrDefault(true)
        if (!systemEnabled) return

        val semantic = if (Build.VERSION.SDK_INT >= 34) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        if (view.isAttachedToWindow && view.performHapticFeedback(semantic)) return
        if (semantic != HapticFeedbackConstants.KEYBOARD_TAP &&
            view.isAttachedToWindow &&
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        ) return

        // Some OEM Compose view hierarchies decline semantic feedback even when
        // system haptics are enabled. EFFECT_TICK is a short, platform-tuned pulse.
        runCatching {
            context.getSystemService(VibratorManager::class.java)
                ?.defaultVibrator
                ?.takeIf { it.hasVibrator() }
                ?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        }
    }
}
