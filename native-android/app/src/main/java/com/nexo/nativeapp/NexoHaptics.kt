package com.nexo.nativeapp

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Uses Android's view haptic-feedback pipeline for semantic UI confirmations.
 *
 * Unlike calling Vibrator directly, performHapticFeedback lets the platform and
 * device manufacturer apply the user's system haptic settings and tuned effect.
 */
internal object NexoHaptics {
    fun tick(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }
}
