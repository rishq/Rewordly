package com.rewordly.app.core.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rewordly.app.core.ui.rememberMotionEnabled
import com.rewordly.app.core.ui.theme.Dimens
import kotlinx.coroutines.launch

/** Which way the card was thrown. [LEFT] is the "I remembered it" side, [RIGHT] the "not yet" side. */
enum class SwipeSide { LEFT, RIGHT }

/**
 * Wraps [content] in a card the user can throw sideways to answer without hunting for a button.
 *
 * - Dragging past [SWIPE_THRESHOLD], or flicking fast enough, flings the card off screen and reports the direction.
 * - A slow drag under both thresholds springs the card back, so a nervous finger never answers by accident.
 * - A badge slides in on the uncovered edge to say what the gesture is about to do.
 *
 * The same two answers are always reachable as real buttons (see [StudyAnswerBar]) and as
 * accessibility actions, because a drag-only interaction is unusable with a screen reader.
 *
 * [resetKey] must identify the card being shown. When it changes the offset starts from the middle again,
 * so the next word is centred; it also changes when an answer fails, which springs the card back.
 */
@Composable
fun SwipeableCard(
    leftLabel: String,
    rightLabel: String,
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    resetKey: Any? = null,
    content: @Composable () -> Unit,
) {
    val threshold = with(LocalDensity.current) { SWIPE_THRESHOLD.toPx() }
    val velocityThreshold = with(LocalDensity.current) { SWIPE_VELOCITY_THRESHOLD.toPx() }
    val motionEnabled = rememberMotionEnabled()
    // Keyed on the card, so a new word (or a failed answer) starts centred without a frame of stale offset.
    val offset = remember(resetKey) { Animatable(0f) }
    // Cancel an outgoing fling if another action advances the card before its animation finishes.
    val scope = key(resetKey) { rememberCoroutineScope() }
    val scheme = MaterialTheme.colorScheme
    val actions = remember(leftLabel, rightLabel, onSwipeLeft, onSwipeRight) {
        listOf(
            CustomAccessibilityAction(leftLabel) {
                onSwipeLeft()
                true
            },
            CustomAccessibilityAction(rightLabel) {
                onSwipeRight()
                true
            },
        )
    }

    Box(
        modifier = modifier
            .semantics { customActions = if (enabled) actions else emptyList() }
            .pointerInput(enabled, resetKey) {
                if (!enabled) return@pointerInput
                val velocityTracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = { velocityTracker.resetTracking() },
                    onDragEnd = {
                        val velocity = velocityTracker.calculateVelocity().x
                        val travelled = offset.value
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        // Distance counts, but so does a fast flick over a short distance: the card
                        // leaves when the finger says "throw", not only when it says "far enough".
                        val flingLeft = travelled <= -threshold ||
                            (velocity <= -velocityThreshold && travelled < threshold)
                        val flingRight = travelled >= threshold ||
                            (velocity >= velocityThreshold && travelled > -threshold)
                        when {
                            flingLeft -> scope.launch {
                                if (motionEnabled) {
                                    offset.animateTo(-width, FLING_SPRING, initialVelocity = velocity)
                                } else {
                                    offset.snapTo(-width)
                                }
                                onSwipeLeft()
                            }
                            flingRight -> scope.launch {
                                if (motionEnabled) {
                                    offset.animateTo(width, FLING_SPRING, initialVelocity = velocity)
                                } else {
                                    offset.snapTo(width)
                                }
                                onSwipeRight()
                            }
                            else -> scope.launch {
                                // A snap-back is a correction, not a fling: quick, no lingering overshoot.
                                if (motionEnabled) {
                                    offset.animateTo(0f, SNAP_BACK_SPRING, initialVelocity = velocity)
                                } else {
                                    offset.snapTo(0f)
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            if (motionEnabled) offset.animateTo(0f, SNAP_BACK_SPRING) else offset.snapTo(0f)
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        // While the finger is down the card IS the finger: 1:1 tracking, no easing.
                        velocityTracker.addPointerInputChange(change)
                        scope.launch { offset.snapTo(offset.value + dragAmount) }
                    },
                )
            },
    ) {
        // The badges read the drag offset inside their own layer lambdas, so a drag moves them without
        // recomposing anything. Reading it here in the composition body would recompose the whole card
        // (and both badges) once per touch event.
        SwipeBadge(
            text = rightLabel,
            container = scheme.surfaceContainerHigh,
            content = scheme.onSurface,
            alignment = Alignment.TopStart,
            rotation = -BADGE_ROTATION,
            alpha = { (offset.value / threshold).coerceIn(-1f, 1f).coerceAtLeast(0f) },
        )
        SwipeBadge(
            text = leftLabel,
            container = scheme.surfaceContainerHigh,
            content = scheme.onSurface,
            alignment = Alignment.TopEnd,
            rotation = BADGE_ROTATION,
            alpha = { (-offset.value / threshold).coerceIn(-1f, 1f).coerceAtLeast(0f) },
        )
        Box(
            modifier = Modifier.graphicsLayer {
                translationX = offset.value
                rotationZ = if (motionEnabled) (offset.value / threshold).coerceIn(-1f, 1f) * MAX_ROTATION else 0f
            },
        ) {
            content()
        }
    }
}

@Composable
private fun BoxScope.SwipeBadge(
    text: String,
    container: Color,
    content: Color,
    alignment: Alignment,
    rotation: Float,
    alpha: () -> Float,
) {
    Surface(
        modifier = Modifier
            .align(alignment)
            .padding(Dimens.spaceMd)
            .graphicsLayer {
                this.alpha = alpha()
                rotationZ = rotation
            }
            .clearAndSetSemantics { },
        shape = MaterialTheme.shapes.medium,
        color = container,
        contentColor = content,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = Dimens.spaceMd, vertical = Dimens.spaceXs),
        )
    }
}

/** How far the card must travel before letting go counts as an answer. */
private val SWIPE_THRESHOLD = 96.dp

/** A fast flick answers even before the card has travelled the full distance. */
private val SWIPE_VELOCITY_THRESHOLD = 400.dp

/** The release keeps the speed of the finger, so no two flings land the same way. */
private val FLING_SPRING = spring<Float>(dampingRatio = 1f, stiffness = 500f, visibilityThreshold = 1f)

/** A failed gesture is corrected quickly, with no visible overshoot. */
private val SNAP_BACK_SPRING = spring<Float>(dampingRatio = 1f, stiffness = 700f, visibilityThreshold = 1f)

private const val MAX_ROTATION = 2f
private const val BADGE_ROTATION = 2f
