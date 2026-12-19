package com.rewordly.app.core.ui

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset

/**
 * True when the user allows motion. Reads the platform animation scale and, on Android 13+, the
 * "remove animations" accessibility toggle, so every animation in the app can honour it.
 */
@Composable
fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.motionEnabled() }
}

/** Animation duration that collapses to [DURATION_DISABLED] when the user asked for less motion. */
@Composable
fun motionMillis(durationMillis: Int): Int = if (rememberMotionEnabled()) durationMillis else DURATION_DISABLED

const val DURATION_DISABLED = 0

private fun Context.motionEnabled(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    ValueAnimator.areAnimatorsEnabled()
} else {
    Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
}

private val ease = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

@Composable
fun <T> motionTween(millis: Int = 160) = tween<T>(motionMillis(millis), easing = ease)

@Composable
fun LazyItemScope.listItemMotion(): Modifier {
    if (!rememberMotionEnabled()) return Modifier
    return Modifier.animateItem(
        fadeInSpec = motionTween(120),
        placementSpec = motionTween<IntOffset>(),
        fadeOutSpec = motionTween(100),
    )
}
