package com.rewordly.app.feature.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.hilt.navigation.compose.hiltViewModel
import com.rewordly.app.R
import com.rewordly.app.core.ui.components.PrimaryButton
import com.rewordly.app.core.ui.components.PronunciationButton
import com.rewordly.app.core.ui.components.SecondaryButton
import com.rewordly.app.core.ui.components.SectionCard
import com.rewordly.app.core.ui.components.SectionHeader
import com.rewordly.app.core.ui.theme.Dimens
import com.rewordly.app.domain.model.Word
import com.rewordly.app.domain.service.TutorReply
import com.rewordly.app.domain.usecase.wordPattern

@Composable
fun TutorScreen(onBack: () -> Unit, onSettings: () -> Unit, vm: TutorViewModel = hiltViewModel()) {
    val scroll = rememberScrollState()
    LaunchedEffect(vm.error, vm.turns.size) {
        if (vm.error != null || vm.turns.isNotEmpty()) scroll.scrollTo(Int.MAX_VALUE)
    }
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().wrapContentWidth()
                .widthIn(max = Dimens.maxContentWidth)
                .verticalScroll(scroll).padding(Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.spaceMd),
        ) {
            SecondaryButton(stringResource(R.string.action_back), onBack)
            SectionHeader(stringResource(if (vm.explaining) R.string.tutor_explain else R.string.tutor_title))
            if (vm.targets.isNotEmpty()) {
                SectionCard(stringResource(R.string.tutor_data, vm.level)) {
                    Text(vm.words.joinToString())
                    Text(stringResource(R.string.tutor_privacy), style = MaterialTheme.typography.bodySmall)
                }
            }
            val reply = vm.reply
            when {
                reply != null && vm.task == "story" -> Story(reply, vm.targets)
                reply != null && vm.explaining -> Text(reply.text)
                vm.turns.isNotEmpty() -> Dialogue(vm)
                !vm.busy && vm.targets.isEmpty() -> {
                    Text(stringResource(R.string.tutor_empty))
                    SecondaryButton(stringResource(R.string.action_retry), vm::load)
                }
                !vm.busy && vm.explaining -> {
                    PrimaryButton(stringResource(R.string.tutor_explain), { vm.ask("explain") })
                }
                !vm.busy -> {
                    if (vm.words.size >= 5) {
                        PrimaryButton(
                            stringResource(R.string.tutor_story),
                            { vm.ask("story") },
                            Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(stringResource(R.string.tutor_minimum))
                    }
                    SecondaryButton(stringResource(R.string.tutor_shuffle), vm::load)
                    SectionCard(stringResource(R.string.tutor_chat)) {
                        SecondaryButton(stringResource(R.string.tutor_cafe), { vm.ask("cafe") })
                        SecondaryButton(stringResource(R.string.tutor_airport), { vm.ask("airport") })
                        SecondaryButton(stringResource(R.string.tutor_job), { vm.ask("job interview") })
                    }
                }
            }
            if (vm.busy) CircularProgressIndicator()
            vm.error?.let {
                Text(generationErrorMessage(it), color = MaterialTheme.colorScheme.error)
                SecondaryButton(stringResource(R.string.settings_title), onSettings)
            }
        }
    }
}

@Composable
private fun Dialogue(vm: TutorViewModel) {
    vm.turns.forEachIndexed { index, line ->
        SectionCard(stringResource(if (index % 2 == 0) R.string.tutor_peer else R.string.tutor_you)) {
            Text(line)
            if (index % 2 == 0) PronunciationButton(line)
        }
    }
    val remaining = vm.words - vm.used.toSet()
    if (remaining.isEmpty()) {
        Text(stringResource(R.string.tutor_done))
    } else {
        Text(stringResource(R.string.tutor_left, remaining.joinToString()))
        OutlinedTextField(
            vm.draft,
            { if (it.length <= 500) vm.draft = it },
            Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.tutor_answer)) },
            enabled = !vm.busy,
        )
        PrimaryButton(
            stringResource(R.string.tutor_send),
            { vm.ask(vm.task) },
            enabled = !vm.busy && vm.draft.isNotBlank(),
        )
    }
}

@Composable
private fun Story(reply: TutorReply, words: List<Word>) {
    var selected by remember { mutableStateOf<Word?>(null) }
    val style = TextLinkStyles(SpanStyle(MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    val story = remember(reply, style) {
        buildAnnotatedString {
            append(reply.text)
            words.forEach { word ->
                wordPattern(word.text).findAll(reply.text).forEach { hit ->
                    addLink(
                        LinkAnnotation.Clickable(word.id, style) { selected = word },
                        hit.range.first,
                        hit.range.last + 1,
                    )
                }
            }
        }
    }
    Text(story, style = MaterialTheme.typography.bodyLarge)
    selected?.let {
        SectionCard(it.text) {
            Text(it.translation.text)
            PronunciationButton(it.text)
        }
    }
    PronunciationButton(reply.text, label = stringResource(R.string.action_listen))
    reply.quiz.forEach { q ->
        var pick by rememberSaveable(q) { mutableStateOf<Int?>(null) }
        SectionCard(q.question) {
            q.options.forEachIndexed { i, option ->
                SecondaryButton(option, { pick = i }, Modifier.fillMaxWidth(), enabled = pick == null)
            }
            if (pick != null) {
                val label = if (pick == q.correct) R.string.train_right else R.string.learn_correct_answer
                Text("${stringResource(label)} ${q.options[q.correct]}")
            }
        }
    }
}
