package com.nexo.nativeapp.ui.components

import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeIn
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally

/** One motion language for the whole app: a fast start with a long, soft landing. */
object NexoMotion {
    val Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    const val DURATION = 420

    /** [forward] enters from the trailing edge, otherwise from the leading edge. */
    fun enter(forward: Boolean, reduced: Boolean, distance: Float = 1f): EnterTransition =
        if (reduced) EnterTransition.None
        else slideInHorizontally(tween(DURATION, easing = Easing)) { width -> ((if (forward) width else -width) * distance).toInt() }

    /** The screen underneath moves a shorter [distance] and dims, which gives depth. */
    fun exit(forward: Boolean, reduced: Boolean, distance: Float = 1f): ExitTransition {
        if (reduced) return ExitTransition.None
        val slide = slideOutHorizontally(tween(DURATION, easing = Easing)) { width -> ((if (forward) -width else width) * distance).toInt() }
        return if (distance < 1f) slide + fadeOut(tween(DURATION, easing = Easing), targetAlpha = 0.6f) else slide
    }

    /** Bottom tabs sit side by side, so they cross-fade in place instead of sliding. */
    fun tabEnter(reduced: Boolean): EnterTransition =
        if (reduced) EnterTransition.None
        else fadeIn(tween(260, delayMillis = 60, easing = Easing)) + scaleIn(tween(320, easing = Easing), initialScale = 0.97f)

    fun tabExit(reduced: Boolean): ExitTransition =
        if (reduced) ExitTransition.None else fadeOut(tween(110))
}
