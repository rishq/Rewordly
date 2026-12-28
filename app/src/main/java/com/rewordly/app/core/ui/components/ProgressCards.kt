package com.rewordly.app.core.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rewordly.app.R
import com.rewordly.app.core.ui.motionTween
import com.rewordly.app.core.ui.theme.Dimens
import com.rewordly.app.core.ui.theme.LightPrimary
import com.rewordly.app.core.ui.theme.RewordlyTextStyles
import com.rewordly.app.core.ui.theme.extraColors
import com.rewordly.app.domain.model.DailyLearningPlan
import com.rewordly.app.domain.model.DailyProgress
import com.rewordly.app.domain.model.ProgressOverview
import com.rewordly.app.domain.model.XP_PER_LEVEL

@Composable
fun LevelProgress(overview: ProgressOverview) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.spaceXs),
    ) {
        Icon(Icons.Filled.Bolt, null, tint = MaterialTheme.extraColors.streak)
        Text(
            stringResource(R.string.practice_level, overview.level),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(R.string.practice_xp, overview.xp),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    PracticeBar(overview.levelXp.toFloat() / XP_PER_LEVEL)
}

@Composable
fun PracticeBar(fraction: Float) {
    val progress = animateFloatAsState(fraction, motionTween(300), label = "practice")
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    Canvas(
        Modifier.fillMaxWidth().height(7.dp).clip(shape).background(colors.primaryContainer)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) },
    ) {
        val width = size.width * progress.value
        if (width > 0f) {
            drawRoundRect(colors.primary, size = Size(width, size.height), cornerRadius = CornerRadius(size.height / 2))
        }
    }
}

/** Today's learning progress with a brand-gradient ring and a primary call to action. */
@Composable
fun ProgressCard(
    today: DailyProgress,
    plan: DailyLearningPlan,
    onContinue: () -> Unit,
    continueEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val animated by animateFloatAsState(
        targetValue = today.goalFraction,
        animationSpec = motionTween(420),
        label = "progress",
    )
    val progressDescription = pluralStringResource(R.plurals.a11y_progress, today.goal, today.wordsLearned, today.goal)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier.background(MaterialTheme.extraColors.brandGradient).padding(Dimens.cardPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.spaceLg),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimens.spaceLg),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.spaceXs)) {
                    Text(
                        stringResource(if (today.isGoalReached) R.string.practice_done else R.string.home_plan_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        stringResource(R.string.home_progress_value, today.wordsLearned, today.goal),
                        style = MaterialTheme.typography.displaySmall,
                        modifier = Modifier.clearAndSetSemantics { contentDescription = progressDescription },
                    )
                    Text(
                        stringResource(R.string.practice_plan, plan.newWordCount, plan.totalDue),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Box(contentAlignment = Alignment.Center) {
                    BrandProgressRing(
                        fraction = animated,
                        modifier = Modifier.size(Dimens.progressRing),
                    )
                    Icon(
                        if (today.isGoalReached) Icons.Filled.EmojiEvents else Icons.Filled.Flag,
                        contentDescription = null,
                        modifier = Modifier.size(Dimens.iconLg),
                        tint = if (today.isGoalReached) Color(0xFFFFDA80) else Color.White,
                    )
                }
            }
            if (plan.easedOff) {
                Text(stringResource(R.string.home_plan_eased_off), style = MaterialTheme.typography.bodySmall)
            }
            if (continueEnabled) {
                Button(
                    onClick = onContinue,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = LightPrimary),
                    modifier = Modifier.fillMaxWidth().heightIn(min = Dimens.buttonHeight),
                ) {
                    Text(stringResource(R.string.practice_continue), style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = Dimens.spaceSm))
                }
            } else {
                Text(stringResource(R.string.home_plan_all_done_message), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun BrandProgressRing(fraction: Float, modifier: Modifier = Modifier) {
    val track = Color.White.copy(alpha = 0.24f)
    Canvas(modifier = modifier) {
        val stroke = Dimens.progressStroke.toPx()
        for (radius in listOf(0.66f, 0.83f, 1f)) {
            drawCircle(Color.White.copy(alpha = 0.09f), size.width * radius, style = Stroke(1.dp.toPx()))
        }
        val inset = stroke / 2
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(
            color = track,
            startAngle = RING_START_DEGREES,
            sweepAngle = FULL_SWEEP_DEGREES,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawArc(
            color = Color.White,
            startAngle = RING_START_DEGREES,
            sweepAngle = FULL_SWEEP_DEGREES * fraction.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

/** Compact metric tile (streak, totals). */
@Composable
fun StatTile(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null,
) {
    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimens.spaceLg)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(Dimens.spaceXs),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint)
            Text(text = value, style = RewordlyTextStyles.statValue, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large, colors = colors) {
            content()
        }
    } else {
        Card(modifier = modifier, shape = MaterialTheme.shapes.large, colors = colors) {
            content()
        }
    }
}

private val RING_START_DEGREES = -90f
private const val FULL_SWEEP_DEGREES = 360f
