package com.rewordly.app.feature.learn

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.rewordly.app.R
import com.rewordly.app.core.ui.components.ANSWER_FORGOT_TAG
import com.rewordly.app.core.ui.components.ANSWER_REMEMBERED_TAG
import com.rewordly.app.data.local.MockVocabulary
import com.rewordly.app.domain.model.LearningSession
import com.rewordly.app.domain.model.WordProgress
import com.rewordly.app.domain.model.WordStatus
import com.rewordly.app.domain.model.WordWithProgress
import com.rewordly.app.testing.setRewordlyContent
import com.rewordly.app.testing.uiString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LearnScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val items = MockVocabulary.words.take(3).map { WordWithProgress(it, WordProgress(it.id)) }
    private val session = LearningSession(
        sessionId = "test",
        wordIds = items.map { it.word.id },
        startedAt = 0L,
        completedWordIds = setOf(items[0].word.id),
    )
    private val events = mutableListOf<LearnUiEvent>()
    private var openedWordId: String? = null

    @OptIn(ExperimentalTestApi::class)
    private fun show(
        position: Int = 0,
        revealed: Boolean = false,
        submitting: Boolean = false,
        firstEncounter: Boolean = true,
        answerMode: StudyMode? = null,
        typed: String = "",
        typeMismatch: Boolean = false,
        pickedVariant: String? = null,
        correctPick: Boolean = false,
        variants: List<String> = items.map { it.word.text },
        currentMode: () -> StudyMode? = { answerMode },
        currentPosition: () -> Int = { position },
        failed: () -> Boolean = { false },
        size: DpSize? = null,
        fontScale: Float = 1f,
    ) {
        val input = mutableStateOf(typed)
        compose.setRewordlyContent {
            val index = currentPosition()
            val progress = if (firstEncounter) {
                WordProgress(items[index].word.id)
            } else {
                WordProgress(items[index].word.id, status = WordStatus.LEARNING, correctAnswers = 1)
            }
            val content: @androidx.compose.runtime.Composable () -> Unit = {
                LearnContent(
                    // A forced size already represents the space above the keyboard.
                    modifier = if (size == null) Modifier else Modifier.consumeWindowInsets(WindowInsets.ime),
                    state = LearnUiState.Content(
                        session = session.copy(currentPosition = index),
                        items = items,
                        current = items[index].copy(progress = progress),
                        variants = variants,
                        answerMode = currentMode(),
                        typed = input.value,
                        typeMismatch = typeMismatch,
                        pickedVariant = pickedVariant,
                        correctPick = correctPick,
                        revealed = revealed,
                        isSubmitting = submitting,
                        submitFailed = failed(),
                    ),
                    onEvent = {
                        if (it is LearnUiEvent.TypeText) input.value = it.text
                        events += it
                    },
                    onOpenWord = { openedWordId = it },
                )
            }
            if (size == null) {
                content()
            } else {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                    DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(fontScale), content)
                }
            }
        }
    }

    @Test
    fun narrowWindowWithLargeTextKeepsWordAndControlsReachable() {
        show(size = DpSize(320.dp, 216.dp), fontScale = 2f)
        compose.onNodeWithText(items.first().word.text).assertIsDisplayed()
        compose.onNodeWithTag(ANSWER_REMEMBERED_TAG).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag(ANSWER_FORGOT_TAG).assertIsDisplayed()
    }

    @Test
    fun shortWideScreenKeepsWordAndAnswersVisible() {
        show(size = DpSize(580.dp, 164.dp))
        compose.onNodeWithText(items.first().word.text).assertIsDisplayed()
        compose.onNodeWithTag(ANSWER_REMEMBERED_TAG).assertIsDisplayed()
        compose.onNodeWithTag(ANSWER_FORGOT_TAG).assertIsDisplayed()
    }

    @Test
    fun batchRewardGivesWayToCountAndCombo() {
        val xp = mutableStateOf<Int?>(15)
        compose.setRewordlyContent {
            PracticeHeader(session.copy(combo = 3), xp.value)
        }
        compose.onNodeWithText(uiString(R.string.practice_batch, 15)).assertIsDisplayed()
        compose.runOnIdle { xp.value = null }
        compose.onNodeWithText(uiString(R.string.practice_count, 1, 3)).assertIsDisplayed()
        compose.onNodeWithText(uiString(R.string.practice_combo, 3)).assertIsDisplayed()
    }

    @Test
    fun changingCard_removesPreviousWordOnFirstFrame() {
        val index = mutableStateOf(0)
        show(currentPosition = { index.value })
        compose.mainClock.autoAdvance = false
        try {
            for (next in 1..2) {
                compose.runOnIdle { index.value = next }
                compose.mainClock.advanceTimeByFrame()
                compose.onNodeWithText(items[next - 1].word.text, useUnmergedTree = true).assertDoesNotExist()
                compose.onNodeWithText(items[next].word.text, useUnmergedTree = true).assertIsDisplayed()
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun aWordInProgress_showsTheTranslation_butKeepsTheWordHidden() {
        show(firstEncounter = false)
        compose.onNodeWithText(items[0].word.translation.text, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(items[0].word.text, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun revealing_showsTheEnglishWord() {
        show(firstEncounter = false, revealed = true)
        compose.onNodeWithText(items[0].word.text, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun reviewHidesPronunciationAndCompleteExamples() {
        show(firstEncounter = false, revealed = false)
        val word = items[0].word
        compose.onNodeWithText(word.pronunciation, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText(uiString(R.string.action_listen)).assertDoesNotExist()
        compose.onNodeWithText(word.examples.first().text, substring = true, useUnmergedTree = true)
            .assertDoesNotExist()
    }

    @Test
    fun newCardShowsPronunciationAndCompleteExamples() {
        show(firstEncounter = true, revealed = false)
        val word = items[0].word
        compose.onNodeWithText(word.pronunciation, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(uiString(R.string.action_listen)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(word.examples.first().text, substring = true, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    /** A word the user has never met is new information, so it is the English word that is face up. */
    @Test
    fun aBrandNewWord_showsTheWord_butKeepsTheTranslationHidden() {
        show(firstEncounter = true)
        compose.onNodeWithText(items[0].word.text, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(items[0].word.translation.text, useUnmergedTree = true).assertDoesNotExist()
    }

    /** All three modes stay available, even on a word the user meets for the first time. */
    @Test
    fun aBrandNewWord_offersAllThreeModes() {
        show(firstEncounter = true)
        compose.onNodeWithContentDescription(uiString(R.string.learn_mode_type)).assertIsDisplayed()
        compose.onNodeWithContentDescription(uiString(R.string.learn_mode_see)).assertIsDisplayed()
        compose.onNodeWithContentDescription(uiString(R.string.learn_mode_options)).assertIsDisplayed()
    }

    @Test
    fun theSeeMode_reportsSelectMode() {
        show(firstEncounter = true)
        compose.onNodeWithContentDescription(uiString(R.string.learn_mode_see)).performClick()
        assertEquals(listOf<LearnUiEvent>(LearnUiEvent.SelectMode(StudyMode.SEE)), events)
    }

    @Test
    fun theThreeModeButtons_sendSelectModeEvents() {
        show(firstEncounter = false)
        compose.onNodeWithContentDescription(uiString(R.string.learn_mode_type)).performClick()
        assertEquals(listOf<LearnUiEvent>(LearnUiEvent.SelectMode(StudyMode.TYPE)), events)
    }

    @Test
    fun beforeAModeIsChosen_allThreeModeButtonsAreThere() {
        show(firstEncounter = false)
        compose.onNodeWithContentDescription(uiString(R.string.learn_mode_type)).assertIsDisplayed()
        compose.onNodeWithContentDescription(uiString(R.string.learn_mode_see)).assertIsDisplayed()
        compose.onNodeWithContentDescription(uiString(R.string.learn_mode_options)).assertIsDisplayed()
    }

    @Test
    fun selectingAMode_hidesTheWholeRow_andReturningRestoresIt() {
        val mode = mutableStateOf<StudyMode?>(null)
        show(firstEncounter = false, currentMode = { mode.value })
        val see = compose.onNodeWithContentDescription(uiString(R.string.learn_mode_see))
        val type = compose.onNodeWithContentDescription(uiString(R.string.learn_mode_type))
        val options = compose.onNodeWithContentDescription(uiString(R.string.learn_mode_options))
        for (next in StudyMode.entries) {
            compose.runOnIdle { mode.value = next }
            see.assertDoesNotExist()
            type.assertDoesNotExist()
            options.assertDoesNotExist()
            compose.onNodeWithTag(ANSWER_REMEMBERED_TAG).assertIsDisplayed()
            compose.runOnIdle { mode.value = null }
            see.assertIsDisplayed()
            type.assertIsDisplayed()
            options.assertIsDisplayed()
        }
    }

    @Test
    fun typingInShortWindow_keepsFieldAndCheckButtonFullyVisible() {
        show(firstEncounter = false, answerMode = StudyMode.TYPE, size = DpSize(320.dp, 216.dp))
        val field = compose.onNode(hasSetTextAction())
        field.performScrollTo().performTextInput("plan")
        val check = compose.onNodeWithText(uiString(R.string.learn_type_check))
        for (item in listOf(field, check)) {
            val node = item.fetchSemanticsNode()
            assertEquals(node.toString(), node.size.height.toFloat(), node.boundsInRoot.height, 1f)
            item.assertIsDisplayed()
        }
        check.performClick()
        assertEquals(LearnUiEvent.TypeCheck, events.last())
    }

    @Test
    fun keyboardSend_checksAnswerOnce() {
        show(firstEncounter = false, answerMode = StudyMode.TYPE)
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("plan")
        field.performImeAction()
        assertEquals(listOf(LearnUiEvent.TypeText("plan"), LearnUiEvent.TypeCheck), events)
    }

    @Test
    fun typingPanel_acceptsInput_andChecksIt() {
        show(firstEncounter = false, answerMode = StudyMode.TYPE)
        val field = compose.onNodeWithText(uiString(R.string.learn_type_hint))
        field.performScrollTo().performClick()
        field.performTextInput("plan")
        val check = compose.onNodeWithText(uiString(R.string.learn_type_check))
        // The IME animation can still be resizing the window when the text event arrives.
        val answer = compose.onNodeWithText("plan")
        compose.waitUntil(timeoutMillis = WAIT_MILLIS) { answer.isDisplayed() && check.isDisplayed() }
        answer.assertIsDisplayed()
        check.performClick()
        compose.onNodeWithText(uiString(R.string.learn_type_hint_letter)).performClick()

        assertEquals(
            listOf(
                LearnUiEvent.TypeText("plan"),
                LearnUiEvent.TypeCheck,
                LearnUiEvent.TypeHint,
            ),
            events,
        )
    }

    @Test
    fun englishPrompt_reportsThePickedTranslation() {
        val translations = items.map { it.word.translation.text }
        show(answerMode = StudyMode.OPTIONS, variants = translations)
        compose.onNodeWithText(translations.first()).performScrollTo().performClick()
        assertEquals(listOf<LearnUiEvent>(LearnUiEvent.PickVariant(translations.first())), events)
    }

    @Test
    fun newWord_wrongAnswerShowsTheRussianTranslation() {
        show(answerMode = StudyMode.OPTIONS, typeMismatch = true)
        compose.onNodeWithText(items[0].word.translation.text, useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
    }

    @Test
    fun newWord_typingAsksForRussian() {
        show(answerMode = StudyMode.TYPE)
        compose.onNodeWithText(uiString(R.string.learn_translation_hint)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun optionsPanel_offersVariants_andReportsThePick() {
        val expectedVariant = items[1].word.text
        show(firstEncounter = false, answerMode = StudyMode.OPTIONS)
        compose.onNodeWithText(expectedVariant).performScrollTo().performClick()
        assertEquals(listOf<LearnUiEvent>(LearnUiEvent.PickVariant(expectedVariant)), events)
    }

    @Test
    fun whileTheCorrectPickFlashes_theOptionsAreLocked() {
        show(
            firstEncounter = false,
            answerMode = StudyMode.OPTIONS,
            pickedVariant = items[1].word.text,
            correctPick = true,
        )
        compose.onNodeWithText(items[1].word.text).performScrollTo().assertIsNotEnabled()
    }

    /** A wrong answer ends the panel: the buttons are gone and the right word stands in their place. */
    @Test
    fun aWrongAnswer_replacesThePanelWithTheRightWord() {
        show(firstEncounter = false, answerMode = StudyMode.TYPE, typeMismatch = true)
        compose.onNodeWithText(uiString(R.string.learn_type_mismatch)).performScrollTo().assertIsDisplayed()
        // The answer can sit below the viewport even when the error heading is visible.
        compose.onNodeWithText(items[0].word.text, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(uiString(R.string.learn_type_hint)).assertDoesNotExist()
        compose.onNodeWithText(uiString(R.string.learn_type_check)).assertDoesNotExist()
    }

    /** A word the user has never met is triaged, so the answers talk about knowing, not remembering. */
    @Test
    fun aBrandNewWord_asksWhetherItIsAlreadyKnown() {
        show(firstEncounter = true)
        compose.onNodeWithText(uiString(R.string.study_answer_known)).assertIsDisplayed()
        compose.onNodeWithText(uiString(R.string.study_answer_study)).assertIsDisplayed()
    }

    @Test
    fun aWordInProgress_asksWhetherItWasRemembered() {
        show(firstEncounter = false)
        compose.onNodeWithText(uiString(R.string.study_answer_remembered)).assertIsDisplayed()
        compose.onNodeWithText(uiString(R.string.study_answer_forgot)).assertIsDisplayed()
    }

    @Test
    fun answerBar_reportsRememberedAndForgotten() {
        show(firstEncounter = false)
        compose.onNodeWithTag(ANSWER_REMEMBERED_TAG).performClick()
        compose.onNodeWithTag(ANSWER_FORGOT_TAG).performClick()
        assertEquals(
            listOf(LearnUiEvent.Answer(remembered = true), LearnUiEvent.Answer(remembered = false)),
            events,
        )
    }

    @Test
    fun swipingTheCardLeft_answersRemembered() {
        show(firstEncounter = false)
        compose.onNodeWithText(items[0].word.translation.text, useUnmergedTree = true)
            .performTouchInput { swipeLeft() }
        compose.waitUntil(timeoutMillis = WAIT_MILLIS) { events.isNotEmpty() }
        assertEquals(listOf(LearnUiEvent.Answer(remembered = true)), events)
    }

    @Test
    fun swipingTheCardRight_answersNotRemembered() {
        show(firstEncounter = false)
        compose.onNodeWithText(items[0].word.translation.text, useUnmergedTree = true)
            .performTouchInput { swipeRight() }
        compose.waitUntil(timeoutMillis = WAIT_MILLIS) { events.isNotEmpty() }
        assertEquals(listOf(LearnUiEvent.Answer(remembered = false)), events)
    }

    @Test
    fun withoutDistractors_optionsStayVisibleButDisabled() {
        show(variants = emptyList())
        compose.onNodeWithContentDescription(uiString(R.string.learn_mode_options))
            .assertIsDisplayed()
            .assertIsNotEnabled()
    }

    @Test
    fun failedSwipe_returnsTheSameCardToTheScreen() {
        val failed = mutableStateOf(false)
        show(firstEncounter = false, failed = { failed.value })
        val card = compose.onNodeWithText(items[0].word.translation.text, useUnmergedTree = true)
        card.performTouchInput { swipeLeft() }
        compose.waitUntil(timeoutMillis = WAIT_MILLIS) { events.isNotEmpty() }
        compose.runOnIdle { failed.value = true }
        card.assertIsDisplayed()
    }

    @Test
    fun whileSaving_bothAnswersAreDisabled() {
        show(submitting = true)
        compose.onNodeWithTag(ANSWER_REMEMBERED_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(ANSWER_FORGOT_TAG).assertIsNotEnabled()
    }

    /** Saving and the full entry share one overflow menu in the corner of the card. */
    @Test
    fun saveAndDetails_liveInTheOverflowMenu() {
        show()
        compose.onNodeWithContentDescription(uiString(R.string.learn_more_actions)).performClick()
        compose.onNodeWithText(uiString(R.string.action_save)).performClick()
        compose.onNodeWithContentDescription(uiString(R.string.learn_more_actions)).performClick()
        compose.onNodeWithText(uiString(R.string.learn_open_word)).performClick()

        assertTrue(events.contains(LearnUiEvent.ToggleSaved))
        assertEquals(items[0].word.id, openedWordId)
    }

    private companion object {
        const val WAIT_MILLIS = 5_000L
    }
}
