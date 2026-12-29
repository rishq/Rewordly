package com.rewordly.app.feature.learn

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.rewordly.app.R
import com.rewordly.app.core.ui.components.ExampleSentence
import com.rewordly.app.core.ui.components.PronunciationButton
import com.rewordly.app.core.ui.motionTween
import com.rewordly.app.core.ui.theme.Dimens
import com.rewordly.app.core.ui.theme.RewordlyTextStyles
import com.rewordly.app.domain.model.Word
import com.rewordly.app.domain.usecase.gapExample

/**
 * The card face. A word in progress is shown as its Russian translation with the English word hidden,
 * because the English word is what the user has to recall. A brand new word is the other way round: the
 * English word is the new information and the translation is what the user reveals.
 */
@Composable
internal fun StudyCard(
    word: Word,
    revealed: Boolean,
    englishFirst: Boolean,
    showWordInfo: Boolean,
    compact: Boolean,
    cardHeight: Dp,
    saved: Boolean,
    onToggleSaved: () -> Unit,
    onOpenWord: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val minHeight = if (compact) cardHeight else cardHeight.coerceAtLeast(Dimens.vocabularyCardMinHeight)
    val background = remember(colors) {
        Brush.verticalGradient(listOf(colors.primaryContainer, colors.surfaceContainerLowest))
    }
    ElevatedCard(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight),
        shape = MaterialTheme.shapes.extraLarge,
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = Dimens.cardElevation),
    ) {
        Box {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .background(background)
                    .padding(
                        horizontal = if (compact) Dimens.buttonHeight else Dimens.cardPadding,
                        vertical = if (compact) Dimens.spaceSm else Dimens.cardPadding,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Dimens.spaceMd, Alignment.CenterVertically),
            ) {
                if (compact) {
                    Text(
                        text = if (englishFirst) word.text else word.translation.text,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    return@Column
                }
                if (englishFirst) {
                    EnglishFace(word)
                } else {
                    Text(
                        text = word.translation.text,
                        style = RewordlyTextStyles.cardWord,
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }
                AnimatedVisibility(
                    visible = revealed,
                    enter = fadeIn(motionTween()) + expandVertically(motionTween(), expandFrom = Alignment.Top),
                    exit = fadeOut(motionTween()) + shrinkVertically(motionTween(), shrinkTowards = Alignment.Top),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Dimens.spaceMd),
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.width(Dimens.spaceHuge).padding(vertical = Dimens.spaceXs),
                            color = colors.outlineVariant,
                        )
                        if (englishFirst) {
                            Text(
                                text = word.translation.text,
                                style = RewordlyTextStyles.cardWord,
                                color = colors.onSurface,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            EnglishFace(word)
                        }
                    }
                }
                if (showWordInfo) {
                    WordInfo(word = word)
                } else {
                    remember(word) { word.gapExample() }?.let { example ->
                        var hint by remember(word) { mutableStateOf(false) }
                        if (hint) {
                            ExampleSentence(example, showTranslation = false)
                        } else {
                            androidx.compose.material3.TextButton(onClick = { hint = true }) {
                                Text(stringResource(R.string.learn_example))
                            }
                        }
                    }
                }
            }
            // Saving and the full entry are one overflow menu in the corner, not two buttons on the screen.
            CardOverflowMenu(
                saved = saved,
                onToggleSaved = onToggleSaved,
                onOpenWord = onOpenWord,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(Dimens.spaceSm),
            )
        }
    }
}

/** The English word; transcription, audio and examples live in [WordInfo]. */
@Composable
private fun EnglishFace(word: Word) {
    Text(
        text = word.text,
        style = RewordlyTextStyles.cardWord,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
    )
}

/** Shown immediately on new words, or after revealing a review. */
@Composable
private fun WordInfo(word: Word) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.spaceSm),
    ) {
        HorizontalDivider(
            modifier = Modifier.width(Dimens.spaceHuge).padding(vertical = Dimens.spaceXs),
            color = colors.outlineVariant,
        )
        if (word.pronunciation.isNotBlank()) {
            Text(
                text = word.pronunciation,
                style = RewordlyTextStyles.pronunciation,
                color = colors.onSurfaceVariant,
            )
        }
        PronunciationButton(
            text = word.text,
            label = stringResource(R.string.action_listen),
            language = word.language,
        )
        word.examples.forEach { example ->
            ExampleSentence(example = example, targetWord = word.text, playable = true)
        }
    }
}

/** The two actions that do not belong on the card face, behind one button in the corner. */
@Composable
private fun CardOverflowMenu(
    saved: Boolean,
    onToggleSaved: () -> Unit,
    onOpenWord: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val moreLabel = stringResource(R.string.learn_more_actions)
    val saveLabel = stringResource(if (saved) R.string.action_unsave else R.string.action_save)
    val openLabel = stringResource(R.string.learn_open_word)
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = moreLabel },
        ) {
            Icon(imageVector = Icons.Outlined.MoreVert, contentDescription = null)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(saveLabel) },
                onClick = {
                    expanded = false
                    onToggleSaved()
                },
            )
            DropdownMenuItem(
                text = { Text(openLabel) },
                onClick = {
                    expanded = false
                    onOpenWord()
                },
            )
        }
    }
}
