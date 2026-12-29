package com.rewordly.app.feature.learn

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rewordly.app.R
import com.rewordly.app.core.ui.components.AnswerInputGroup
import com.rewordly.app.core.ui.components.EmptyState
import com.rewordly.app.core.ui.components.LoadingState
import com.rewordly.app.core.ui.components.PracticeBar
import com.rewordly.app.core.ui.components.PrimaryButton
import com.rewordly.app.core.ui.components.SecondaryButton
import com.rewordly.app.core.ui.components.StudyAnswerBar
import com.rewordly.app.core.ui.components.SwipeableCard
import com.rewordly.app.core.ui.motionTween
import com.rewordly.app.core.ui.rememberMotionEnabled
import com.rewordly.app.core.ui.theme.Dimens
import com.rewordly.app.core.ui.theme.RewordlyTextStyles
import com.rewordly.app.core.ui.theme.extraColors
import com.rewordly.app.domain.model.LearningSession

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnScreen(onOpenWord: (String) -> Unit, viewModel: LearnViewModel = hiltViewModel()) {
    androidx.lifecycle.compose.LifecycleStartEffect(viewModel) {
        viewModel.setVisible(true)
        onStopOrDispose { viewModel.setVisible(false) }
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val batchXp by viewModel.batchXp.collectAsStateWithLifecycle()
    Scaffold(topBar = {
        val session = (uiState as? LearnUiState.Content)?.session
        if (session != null || batchXp != null) {
            Box(Modifier.fillMaxWidth().statusBarsPadding(), contentAlignment = Alignment.Center) {
                PracticeHeader(session, batchXp)
            }
        } else {
            TopAppBar(title = { Text(stringResource(R.string.learn_title)) })
        }
    }) { padding ->
        when (val state = uiState) {
            LearnUiState.Loading -> LoadingState(Modifier.padding(padding))
            LearnUiState.Empty -> EmptyState(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                title = stringResource(R.string.learn_empty_title),
                message = stringResource(R.string.learn_empty_message),
                modifier = Modifier.padding(padding),
            )
            is LearnUiState.Content -> LearnContent(
                state = state,
                onEvent = viewModel::onEvent,
                onOpenWord = onOpenWord,
                modifier = Modifier.padding(padding),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PracticeHeader(session: LearningSession?, batchXp: Int?) {
    val colors = MaterialTheme.colorScheme
    val highlight = MaterialTheme.extraColors.streak
    Column(
        modifier = Modifier.padding(horizontal = Dimens.screenPadding, vertical = Dimens.spaceSm)
            .widthIn(max = Dimens.maxContentWidth).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Dimens.spaceSm),
    ) {
        val enter = fadeIn(motionTween(160)) + slideInVertically(motionTween(200)) { it / 3 }
        val exit = fadeOut(motionTween(100))
        AnimatedContent(
            targetState = batchXp,
            transitionSpec = { (enter togetherWith exit).using(null) },
            label = "batch-reward",
        ) { xp ->
            if (xp != null) {
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                    horizontalArrangement = Arrangement.spacedBy(Dimens.spaceSm, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.EmojiEvents, null, tint = highlight)
                    Text(stringResource(R.string.practice_batch, xp), style = MaterialTheme.typography.titleMedium)
                }
            } else if (session != null) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(R.string.practice_count, session.completedCount, session.total),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (session.combo >= 2) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.LocalFireDepartment, null, tint = highlight)
                            Text(
                                stringResource(R.string.practice_combo, session.combo),
                                style = MaterialTheme.typography.titleMedium,
                                color = highlight,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Bolt, null, tint = colors.primary)
                        Text(
                            stringResource(R.string.practice_earned, session.earnedXp),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.primary,
                        )
                    }
                }
            }
        }
        PracticeBar(if (batchXp != null) 1f else session?.fraction ?: 0f)
    }
}

@Composable
fun LearnContent(
    state: LearnUiState.Content,
    onEvent: (LearnUiEvent) -> Unit,
    onOpenWord: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // A brand new word is triaged ("do you know it?"), a word in progress is reviewed ("did you recall it?").
    val remembered = stringResource(
        if (state.isFirstEncounter) R.string.study_answer_known else R.string.study_answer_remembered,
    )
    val forgotten = stringResource(
        if (state.isFirstEncounter) R.string.study_answer_study else R.string.study_answer_forgot,
    )
    val mode = state.answerMode
    BackHandler(enabled = mode != null && !state.isSubmitting && !state.correctPick) {
        mode?.let { onEvent(LearnUiEvent.SelectMode(it)) }
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = Dimens.screenPadding, vertical = Dimens.spaceSm),
    ) {
        val wide = maxHeight < 300.dp && maxWidth >= 480.dp
        val card: @Composable (Modifier) -> Unit = { cardModifier ->
            BoxWithConstraints(modifier = cardModifier.widthIn(max = Dimens.maxContentWidth)) {
                CardWithPanel(
                    viewport = maxHeight,
                    scrollKey = state.cardKey,
                    card = { cardHeight ->
                        StudyWord(state, remembered, forgotten, cardHeight, onEvent, onOpenWord)
                    },
                    panel = { StudyPanel(state, onEvent) },
                )
            }
        }
        val controls: @Composable ColumnScope.() -> Unit = {
            AnimatedVisibility(
                visible = mode == null,
                enter = fadeIn(motionTween()) + expandVertically(motionTween()),
                exit = fadeOut(motionTween()) + shrinkVertically(motionTween()),
            ) {
                Column {
                    if (!wide) Spacer(Modifier.height(Dimens.spaceSm))
                    LearnModeSelector(state = state, onEvent = onEvent, compact = wide)
                }
            }
            StudyAnswerBar(
                rememberedLabel = remembered,
                forgottenLabel = forgotten,
                onAnswer = { onEvent(LearnUiEvent.Answer(remembered = it)) },
                enabled = !state.isSubmitting && !state.correctPick,
                modifier = Modifier.widthIn(max = Dimens.maxContentWidth).padding(top = Dimens.spaceSm),
            )
        }
        // Choose the layout before applying IME insets so opening the keyboard keeps the same focused field.
        val layout = Modifier.imePadding()
        if (wide) {
            Row(
                modifier = layout,
                horizontalArrangement = Arrangement.spacedBy(Dimens.spaceMd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                card(Modifier.weight(1f))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), content = controls)
            }
        } else if (maxHeight < 300.dp) {
            val scroll = key(state.cardKey) { rememberScrollState() }
            Column(layout.verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
                card(Modifier)
                controls()
            }
        } else {
            Column(layout, horizontalAlignment = Alignment.CenterHorizontally) {
                card(Modifier.weight(1f))
                controls()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudyWord(
    state: LearnUiState.Content,
    remembered: String,
    forgotten: String,
    cardHeight: Dp,
    onEvent: (LearnUiEvent) -> Unit,
    onOpenWord: (String) -> Unit,
) {
    SwipeableCard(
        leftLabel = remembered,
        rightLabel = forgotten,
        onSwipeLeft = { onEvent(LearnUiEvent.Answer(remembered = true)) },
        onSwipeRight = { onEvent(LearnUiEvent.Answer(remembered = false)) },
        enabled = !state.isSubmitting && !state.correctPick,
        resetKey = state.cardKey to state.submitFailed,
        modifier = Modifier
            .widthIn(max = Dimens.maxContentWidth)
            .fillMaxWidth(),
    ) {
        // Dispose the old face before centering the next one, including any reveal animation.
        key(state.cardKey) {
            val motion = rememberMotionEnabled()
            val arrival = remember { Animatable(if (motion) 0f else 1f) }
            val spec = motionTween<Float>(220)
            LaunchedEffect(Unit) { arrival.animateTo(1f, spec) }
            StudyCard(
                modifier = Modifier.graphicsLayer {
                    val remaining = 1f - arrival.value
                    alpha = 1f - 0.4f * remaining
                    translationY = 12.dp.toPx() * remaining
                    scaleX = 1f - 0.025f * remaining
                    scaleY = scaleX
                },
                word = state.current.word,
                revealed = state.revealed,
                englishFirst = state.isFirstEncounter,
                showWordInfo = state.showWordInfo,
                compact = state.panel == LearnPanel.TYPE && WindowInsets.isImeVisible,
                cardHeight = cardHeight,
                saved = state.current.progress.isSaved,
                onToggleSaved = { onEvent(LearnUiEvent.ToggleSaved) },
                onOpenWord = { onOpenWord(state.current.word.id) },
            )
        }
    }
}

@Composable
private fun StudyPanel(state: LearnUiState.Content, onEvent: (LearnUiEvent) -> Unit) {
    val fadeTween = motionTween<Float>()
    val sizeTween = motionTween<IntSize>()
    AnimatedContent(
        targetState = state.panel,
        transitionSpec = {
            (fadeIn(fadeTween) togetherWith fadeOut(fadeTween)).using(
                SizeTransform { _, _ -> sizeTween },
            )
        },
        label = "learn-mode-panel",
    ) { panel ->
        when (panel) {
            LearnPanel.TYPE -> LearnTypingPanel(state = state, onEvent = onEvent)
            LearnPanel.OPTIONS -> LearnOptionsPanel(state = state, onEvent = onEvent)
            LearnPanel.VERDICT -> LearnVerdictPanel(state = state)
            LearnPanel.NONE -> Box(Modifier.fillMaxWidth())
        }
    }
    AnimatedVisibility(
        visible = state.submitFailed,
        enter = fadeIn(motionTween()) + expandVertically(motionTween()),
        exit = fadeOut(motionTween()) + shrinkVertically(motionTween()),
    ) {
        Text(
            text = stringResource(R.string.study_submit_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .widthIn(max = Dimens.maxContentWidth)
                .fillMaxWidth(),
        )
    }
}

/** Measure the animated panel first so the card fills the remaining space on every frame.
 * Long examples can still grow beyond the viewport and scroll with the panel.
 */
@Composable
private fun CardWithPanel(
    viewport: Dp,
    scrollKey: Pair<String, String>,
    card: @Composable (Dp) -> Unit,
    panel: @Composable ColumnScope.() -> Unit,
) {
    val bounded = viewport != Dp.Infinity
    val layout = if (bounded) {
        Modifier.fillMaxSize().verticalScroll(key(scrollKey) { rememberScrollState() })
    } else {
        Modifier.fillMaxWidth()
    }
    SubcomposeLayout(layout) { constraints ->
        val controls = subcompose("panel") {
            Column(horizontalAlignment = Alignment.CenterHorizontally, content = panel)
        }.single().measure(constraints.copy(minHeight = 0))
        val gap = minOf(controls.height, Dimens.spaceSm.roundToPx())
        val available = if (bounded) viewport - (controls.height + gap).toDp() else 0.dp
        val height = available.coerceAtLeast(0.dp)
        val face = subcompose("card") { card(height) }.single().measure(constraints.copy(minHeight = 0))
        layout(constraints.maxWidth, face.height + gap + controls.height) {
            face.placeRelative((constraints.maxWidth - face.width) / 2, 0)
            controls.placeRelative((constraints.maxWidth - controls.width) / 2, face.height + gap)
        }
    }
}

@Composable
private fun LearnModeSelector(state: LearnUiState.Content, onEvent: (LearnUiEvent) -> Unit, compact: Boolean) {
    val typeLabel = stringResource(R.string.learn_mode_type)
    val seeLabel = stringResource(R.string.learn_mode_see)
    val optionsLabel = stringResource(R.string.learn_mode_options)
    Row(
        modifier = Modifier
            .widthIn(max = Dimens.maxContentWidth)
            .fillMaxWidth()
            .height(if (compact) Dimens.buttonHeight else MODE_BUTTON_SIZE),
        horizontalArrangement = Arrangement.spacedBy(Dimens.spaceSm),
    ) {
        ModeButton(
            label = typeLabel,
            icon = Icons.Outlined.Keyboard,
            active = state.answerMode == null,
            onClick = { onEvent(LearnUiEvent.SelectMode(StudyMode.TYPE)) },
            modifier = Modifier.weight(1f),
        )
        ModeButton(
            label = seeLabel,
            icon = Icons.Outlined.Visibility,
            active = state.answerMode == null,
            onClick = { onEvent(LearnUiEvent.SelectMode(StudyMode.SEE)) },
            modifier = Modifier.weight(1f),
        )
        ModeButton(
            label = optionsLabel,
            icon = Icons.Outlined.GridView,
            enabled = state.hasOptions,
            active = state.answerMode == null,
            onClick = { onEvent(LearnUiEvent.SelectMode(StudyMode.OPTIONS)) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ModeButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val content = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.38f)
    Surface(
        onClick = onClick,
        enabled = enabled && active,
        modifier = modifier.semantics { contentDescription = label },
        shape = MaterialTheme.shapes.medium,
        color = Color.Transparent,
        contentColor = content,
        border = BorderStroke(width = 1.dp, color = scheme.outline),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(MODE_BUTTON_SIZE),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(Dimens.iconLg))
        }
    }
}

/** Typing the hidden answer, with a per-letter hint and an explicit check. */
@Composable
private fun LearnTypingPanel(state: LearnUiState.Content, onEvent: (LearnUiEvent) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val check: () -> Unit = {
        onEvent(LearnUiEvent.TypeCheck)
        keyboard?.hide()
    }
    AnswerInputGroup(spacing = Dimens.spaceSm, modifier = Modifier.widthIn(max = Dimens.maxContentWidth)) { field ->
        OutlinedTextField(
            value = state.typed,
            onValueChange = { onEvent(LearnUiEvent.TypeText(it)) },
            modifier = field,
            placeholder = {
                val hint = if (state.isFirstEncounter) R.string.learn_translation_hint else R.string.learn_type_hint
                Text(stringResource(hint))
            },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            isError = state.typeMismatch,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { check() }),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Dimens.spaceSm),
        ) {
            SecondaryButton(
                text = stringResource(R.string.learn_type_hint_letter),
                onClick = { onEvent(LearnUiEvent.TypeHint) },
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                text = stringResource(R.string.learn_type_check),
                icon = Icons.Outlined.Check,
                onClick = check,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Picking the answer from a short list of options, laid out as an even two-column grid. */
@Composable
private fun LearnOptionsPanel(state: LearnUiState.Content, onEvent: (LearnUiEvent) -> Unit) {
    Column(
        modifier = Modifier
            .widthIn(max = Dimens.maxContentWidth)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Dimens.spaceSm),
    ) {
        // The options belong to one card. Without the key the buttons are reused from card to card, and
        // the green flash of the previous card keeps fading into a button of the next one, which looks
        // like a wrong answer being marked as the right one.
        key(state.cardKey) {
            // Rows of two equal cells; a trailing spacer keeps an odd last cell the same width as the rest,
            // so the grid never stretches one lonely option across the full line.
            state.variants.chunked(OPTION_COLUMNS).forEach { rowVariants ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.spaceSm),
                ) {
                    rowVariants.forEach { variant ->
                        val picked = variant == state.pickedVariant
                        VariantButton(
                            label = variant,
                            feedback = when {
                                !picked -> VariantFeedback.NONE
                                state.correctPick -> VariantFeedback.CORRECT
                                else -> VariantFeedback.WRONG
                            },
                            enabled = !state.correctPick,
                            onClick = { onEvent(LearnUiEvent.PickVariant(variant)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(OPTION_COLUMNS - rowVariants.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * A wrong answer ends the panel: the buttons are gone and the right word stands in their place, so the
 * screen gives back the space and the answer is what the user reads.
 */
@Composable
private fun LearnVerdictPanel(state: LearnUiState.Content) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .widthIn(max = Dimens.maxContentWidth)
            .fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.spaceSm),
    ) {
        Text(
            text = stringResource(R.string.learn_type_mismatch),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.error,
        )
        Text(
            text = stringResource(R.string.learn_correct_answer),
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        Text(
            text = state.expectedAnswer,
            style = RewordlyTextStyles.cardTranslation,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}

/** How the picked option reads back: green on the way to the next card, red for another try. */
private enum class VariantFeedback { NONE, CORRECT, WRONG }

@Composable
private fun VariantButton(
    label: String,
    feedback: VariantFeedback,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val good = MaterialTheme.extraColors.know
    val motion = motionTween<Color>(120)
    val container by animateColorAsState(
        targetValue = when (feedback) {
            VariantFeedback.CORRECT -> good.copy(alpha = 0.18f)
            VariantFeedback.WRONG -> scheme.error.copy(alpha = 0.14f)
            VariantFeedback.NONE -> Color.Transparent
        },
        animationSpec = motion,
        label = "variant-container",
    )
    val content by animateColorAsState(
        targetValue = when (feedback) {
            VariantFeedback.CORRECT -> good
            VariantFeedback.WRONG -> scheme.error
            VariantFeedback.NONE -> scheme.onSurface
        },
        animationSpec = motion,
        label = "variant-content",
    )
    val border by animateColorAsState(
        targetValue = when (feedback) {
            VariantFeedback.CORRECT -> good
            VariantFeedback.WRONG -> scheme.error
            VariantFeedback.NONE -> scheme.outline
        },
        animationSpec = motion,
        label = "variant-border",
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.semantics { contentDescription = label },
        shape = MaterialTheme.shapes.medium,
        color = container,
        contentColor = content,
        border = BorderStroke(width = 1.dp, color = border),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = VARIANT_BUTTON_MIN_HEIGHT)
                .padding(horizontal = Dimens.spaceMd, vertical = Dimens.spaceSm),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private val MODE_BUTTON_SIZE = 88.dp
private val VARIANT_BUTTON_MIN_HEIGHT = 56.dp
private const val OPTION_COLUMNS = 2
