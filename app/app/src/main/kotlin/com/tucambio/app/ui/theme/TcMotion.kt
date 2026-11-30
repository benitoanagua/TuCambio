package com.tucambio.app.ui.theme

import android.animation.ValueAnimator
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

object TcMotion {
    val Productive = CubicBezierEasing(0.2f, 0f, 0.38f, 0.9f)
    val Expressive = CubicBezierEasing(0.4f, 0.14f, 0.3f, 1f)
    val Entrance = CubicBezierEasing(0f, 0f, 0.38f, 0.9f)
    val Exit = CubicBezierEasing(0.2f, 0f, 1f, 0.9f)
    val Emphasis = Expressive

    const val DURATION_MICRO = 70
    const val DURATION_FAST = 100
    const val DURATION_BASE = 150
    const val DURATION_BASE_SLOW = 200
    const val DURATION_LAYOUT = 250
    const val DURATION_LAYOUT_MAX = 300
    const val STAGGER_STEP = 50
    const val DURATION_SHORT = 100
    const val DURATION_MEDIUM = 150
    const val DURATION_PAGE = 250
    const val DURATION_PULSE = 250
    const val PRESS_SCALE = 0.98f
    const val PRESS_ALPHA = 0.92f

    val Standard get() = Productive
    val EmphasizedPrecise get() = Emphasis
    val EmphasizedDecelerate get() = Entrance
    val EmphasizedAccelerate get() = Exit
}

/** True when Android has animations disabled for accessibility/user preference. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) { !ValueAnimator.areAnimatorsEnabled() }
}
