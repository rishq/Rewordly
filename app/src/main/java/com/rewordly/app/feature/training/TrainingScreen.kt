package com.rewordly.app.feature.training

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.hilt.navigation.compose.hiltViewModel
import com.rewordly.app.R
import com.rewordly.app.core.audio.LocalPronunciationEngine
import com.rewordly.app.core.ui.components.AnswerInputGroup
import com.rewordly.app.core.ui.components.LoadingState
import com.rewordly.app.core.ui.components.PrimaryButton
import com.rewordly.app.core.ui.components.PronunciationButton
import com.rewordly.app.core.ui.components.SecondaryButton
import com.rewordly.app.core.ui.components.SectionCard
import com.rewordly.app.core.ui.components.SectionHeader
import com.rewordly.app.core.ui.theme.Dimens
import com.rewordly.app.domain.usecase.TrainingMode
import com.rewordly.app.domain.usecase.speechResult

@Composable
fun TrainingScreen(onBack: () -> Unit, vm: TrainingViewModel = hiltViewModel()) {
    val cards = vm.exercises
    Scaffold { padding ->
        key(vm.source, vm.index, cards != null) {
            Column(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().wrapContentWidth()
                    .widthIn(max = Dimens.maxContentWidth)
                    .verticalScroll(rememberScrollState()).padding(Dimens.screenPadding),
                verticalArrangement = Arrangement.spacedBy(Dimens.spaceMd),
            ) {
                SecondaryButton(stringResource(R.string.action_back), onBack)
                SectionHeader(stringResource(R.string.train_title))
                if (vm.failed) Text(stringResource(R.string.error_database), color = MaterialTheme.colorScheme.error)
                when {
                    cards == null && vm.busy -> LoadingState()
                    cards == null && vm.failed -> {
                        PrimaryButton(stringResource(R.string.action_retry), { vm.start(vm.source) })
                    }
                    cards == null -> TrainingMenu(vm)
                    cards.isEmpty() -> Text(stringResource(R.string.train_empty))
                    vm.index >= cards.size -> {
                        val tested = cards.count { it.mode != TrainingMode.INTRO }
                        val label = if (vm.mistakes) R.string.train_fixed else R.string.train_score
                        SectionCard(stringResource(R.string.train_finished)) {
                            if (tested > 0) Text(stringResource(label, vm.correct, tested))
                            if (tested < cards.size) Text(stringResource(R.string.train_new, cards.size - tested))
                        }
                    }
                    else -> SectionCard(stringResource(R.string.placement_progress, vm.index + 1, cards.size)) {
                        ExerciseCard(cards[vm.index], vm)
                    }
                }
            }
        }
    }
}

@Composable
private fun TrainingMenu(vm: TrainingViewModel) {
    @Composable fun option(id: String, label: Int) {
        SecondaryButton(stringResource(label), { vm.start(id) }, Modifier.fillMaxWidth())
    }
    if (vm.source != "errors") {
        PrimaryButton(stringResource(R.string.train_auto), { vm.start("auto") }, Modifier.fillMaxWidth())
        option("GAP", R.string.train_gap)
        option("LISTEN", R.string.train_listen)
        option("SPEAK", R.string.learn_pronunciation)
        option("PAIR", R.string.train_pairs)
        option("CHOICE", R.string.learn_mode_options)
        option("TYPE", R.string.learn_mode_type)
        option("RECALL", R.string.train_recall)
    }
    SectionCard(stringResource(R.string.train_errors)) {
        option("recent", R.string.train_recent)
        option("frequent", R.string.train_frequent)
        option("week", R.string.train_week)
    }
}

internal fun TrainingMode.answerSkill(options: Boolean, fallback: Boolean): TrainingMode = when {
    fallback -> TrainingMode.TYPE
    this == TrainingMode.CHOICE || this == TrainingMode.TYPE -> if (options) TrainingMode.CHOICE else TrainingMode.TYPE
    else -> this
}

@Composable
private fun ExerciseCard(card: Exercise, vm: TrainingViewModel) {
    var typed by rememberSaveable { mutableStateOf("") }
    val pair = card.mode == TrainingMode.PAIR
    var options by rememberSaveable { mutableStateOf(card.mode == TrainingMode.CHOICE || pair) }
    var heard by rememberSaveable { mutableStateOf("") }
    var fallback by rememberSaveable { mutableStateOf(false) }
    val engine = LocalPronunciationEngine.current
    DisposableEffect(engine) { onDispose { engine.stop() } }
    val listen = card.mode == TrainingMode.LISTEN
    val verdict = vm.verdict
    if (verdict != null) {
        Text(stringResource(if (verdict) R.string.train_right else R.string.learn_type_mismatch))
        if (heard.isNotEmpty()) Text(stringResource(R.string.train_heard, heard))
        if (pair) {
            Text(card.prompt.replace("___", card.english), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(
                    when (card.english) {
                        "affect", "effect" -> R.string.pair_effect
                        "borrow", "lend" -> R.string.pair_lend
                        "say", "tell" -> R.string.pair_tell
                        else -> R.string.pair_make
                    },
                ),
            )
        } else {
            Text("${card.english} · ${card.translation}", style = MaterialTheme.typography.titleLarge)
        }
        PronunciationButton(card.english)
        PrimaryButton(stringResource(R.string.action_next), vm::next, Modifier.fillMaxWidth())
        return
    }
    if (card.mode == TrainingMode.SPEAK && !fallback) {
        Text(card.english, style = MaterialTheme.typography.headlineMedium)
        PronunciationButton(card.english, label = stringResource(R.string.action_listen))
        Text(stringResource(R.string.train_speech_note))
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val alternatives = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
            if (result.resultCode == Activity.RESULT_OK) {
                speechResult(card.english, alternatives)?.let {
                    heard = it
                    vm.answer(card, it == card.english)
                }
            }
        }
        PrimaryButton(
            stringResource(R.string.train_speak),
            {
                engine.stop()
                try {
                    launcher.launch(
                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM),
                    )
                } catch (_: ActivityNotFoundException) {
                    fallback = true
                } catch (_: SecurityException) {
                    fallback = true
                }
            },
            enabled = !vm.busy,
        )
        SecondaryButton(stringResource(R.string.train_text), { fallback = true })
        return
    }
    if (listen && !fallback) {
        val switchToText = {
            fallback = true
            options = false
        }
        PronunciationButton(card.english, label = stringResource(R.string.action_listen), onUnavailable = switchToText)
        SecondaryButton(stringResource(R.string.train_text), switchToText)
    } else if (fallback) {
        Text(stringResource(R.string.train_fallback))
        Text(card.textPrompt, style = MaterialTheme.typography.titleLarge)
    } else {
        Text(card.prompt, style = MaterialTheme.typography.titleLarge)
    }
    if (card.mode == TrainingMode.INTRO) {
        PronunciationButton(card.english)
        PrimaryButton(stringResource(R.string.action_next), { vm.answer(card, false) }, enabled = !vm.busy)
        return
    }
    val skill = card.mode.answerSkill(options, fallback)
    if (options) {
        if (listen) Text(stringResource(R.string.placement_question_prompt))
        card.choices.forEach { choice ->
            SecondaryButton(
                choice,
                { vm.answer(card, choice == (if (listen) card.translation else card.english), skill) },
                Modifier.fillMaxWidth(),
                enabled = !vm.busy,
            )
        }
    } else {
        val keyboard = LocalSoftwareKeyboardController.current
        val canCheck = typed.isNotBlank() && !vm.busy
        val check = {
            if (canCheck) {
                keyboard?.hide()
                vm.answer(card, typed.trim().equals(card.english.trim(), true), skill)
            }
        }
        AnswerInputGroup(spacing = Dimens.spaceMd) { field ->
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                label = { Text(stringResource(R.string.learn_type_hint)) },
                singleLine = true,
                modifier = field,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { check() }),
            )
            PrimaryButton(
                stringResource(R.string.learn_type_check),
                check,
                Modifier.fillMaxWidth(),
                enabled = canCheck,
            )
        }
    }
    if (!pair && !fallback && card.mode != TrainingMode.RECALL && card.choices.size > 1) {
        SecondaryButton(
            stringResource(if (options) R.string.learn_mode_type else R.string.learn_mode_options),
            { options = !options },
        )
    }
    SecondaryButton(stringResource(R.string.train_forgot), { vm.answer(card, false, skill) }, enabled = !vm.busy)
}
