package com.rewordly.app.core.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.rewordly.app.core.ui.motionTween

/** Fade through the midpoint so only one face is exposed to accessibility at a time. */
@Composable
fun FlipCard(
    flipped: Boolean,
    modifier: Modifier = Modifier,
    front: @Composable () -> Unit,
    back: @Composable () -> Unit,
) {
    val progress by animateFloatAsState(
        targetValue = if (flipped) 1f else 0f,
        animationSpec = motionTween(),
        label = "flipCard",
    )
    Box(modifier = modifier.graphicsLayer { alpha = kotlin.math.abs(2f * progress - 1f) }) {
        if (progress < 0.5f) front() else back()
    }
}
