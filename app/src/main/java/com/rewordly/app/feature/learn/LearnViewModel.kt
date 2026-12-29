package com.rewordly.app.feature.learn

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rewordly.app.core.common.AppResult
import com.rewordly.app.core.common.TimeProvider
import com.rewordly.app.domain.model.LearningSession
import com.rewordly.app.domain.model.ReviewRating
import com.rewordly.app.domain.model.ReviewSubmitResult
import com.rewordly.app.domain.model.WordWithProgress
import com.rewordly.app.domain.model.XP_PER_CARD
import com.rewordly.app.domain.model.isUntouched
import com.rewordly.app.domain.repository.SettingsRepository
import com.rewordly.app.domain.repository.VocabularyRepository
import com.rewordly.app.domain.usecase.MarkWordKnownUseCase
import com.rewordly.app.domain.usecase.StartLearningSessionUseCase
import com.rewordly.app.domain.usecase.StartStudyingWordUseCase
import com.rewordly.app.domain.usecase.SubmitReviewAnswerUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface LearnUiState {
    data object Loading : LearnUiState

    data object Empty : LearnUiState

    data class Content(
        val session: LearningSession,
        val items: List<WordWithProgress>,
        val current: WordWithProgress,
        val variants: List<String>,
        val answerMode: StudyMode?,
        val typed: String,
        val typeMismatch: Boolean,
        val pickedVariant: String?,
        val correctPick: Boolean,
        val revealed: Boolean,
        val isSubmitting: Boolean,
        val submitFailed: Boolean,
    ) : LearnUiState {
        val index: Int get() = session.currentPosition
        val total: Int get() = session.total
        val completedCount: Int get() = session.completedCount
        val cardKey: Pair<String, String> get() = session.sessionId to current.word.id
        val hasOptions: Boolean get() = variants.size > 1

        /**
         * A word the user has never answered is triaged ("do you already know it?") instead of reviewed
         * ("did you remember it?"), so the two answers need different wording.
         */
        val isFirstEncounter: Boolean get() = current.progress.isUntouched
        val showWordInfo: Boolean get() = isFirstEncounter || revealed || typeMismatch
        val expectedAnswer: String get() = current.answerFor(isFirstEncounter)

        /**
         * What sits under the card. Only one thing at a time: the panel of the chosen mode, or the right
         * answer once a wrong answer ended that panel.
         */
        val panel: LearnPanel
            get() = when {
                correctPick -> LearnPanel.OPTIONS
                typeMismatch -> LearnPanel.VERDICT
                answerMode == StudyMode.TYPE -> LearnPanel.TYPE
                answerMode == StudyMode.OPTIONS && hasOptions -> LearnPanel.OPTIONS
                else -> LearnPanel.NONE
            }
    }
}

private fun WordWithProgress.answerFor(englishFirst: Boolean): String =
    (if (englishFirst) word.translation.text else word.text).trim()

enum class LearnPanel { NONE, TYPE, OPTIONS, VERDICT }

/** Each mode checks or reveals the hidden side of the card. */
enum class StudyMode { TYPE, SEE, OPTIONS }

sealed interface LearnUiEvent {
    /** The swipe (or the matching half of the answer bar): true when the word was recognised. */
    data class Answer(val remembered: Boolean) : LearnUiEvent

    /** Chooses the verification panel shown under the card; tapping it again folds it away. */
    data class SelectMode(val mode: StudyMode) : LearnUiEvent

    /** The typed answer changes with every keystroke. */
    data class TypeText(val text: String) : LearnUiEvent

    /** Checks the typed answer against the word: a match answers the card as remembered. */
    data object TypeCheck : LearnUiEvent

    /** Reveals the next letter of the answer; the first letter when the field is empty. */
    data object TypeHint : LearnUiEvent

    /** One of the offered options was picked. */
    data class PickVariant(val text: String) : LearnUiEvent

    /** Shows the hidden answer before answering. */
    data object Reveal : LearnUiEvent

    data object ToggleSaved : LearnUiEvent
}

/** Transient state of the single card on screen, kept out of [LearnUiState] to keep it a plain snapshot. */
private data class CardFlags(
    val answerMode: StudyMode? = null,
    val typed: String = "",
    val typeMismatch: Boolean = false,
    val pickedVariant: String? = null,
    val correctPick: Boolean = false,
    val revealed: Boolean = false,
    val isSubmitting: Boolean = false,
    val submitFailed: Boolean = false,
)

/** The words of a batch together with the ids they were loaded for. */
private data class WordSet(
    val sessionId: String?,
    val ids: List<String>,
    val words: List<WordWithProgress>,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LearnViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val settingsRepository: SettingsRepository,
    private val vocabularyRepository: VocabularyRepository,
    private val startLearningSession: StartLearningSessionUseCase,
    private val startStudyingWord: StartStudyingWordUseCase,
    private val markWordKnown: MarkWordKnownUseCase,
    private val submitReviewAnswer: SubmitReviewAnswerUseCase,
    private val timeProvider: TimeProvider,
) : ViewModel() {
    private val session = MutableStateFlow(restoreSession())
    private val flags = MutableStateFlow(CardFlags())
    private val reward = MutableStateFlow<Int?>(null)
    val batchXp: StateFlow<Int?> = reward
    private var hideReward: Job? = null
    private var shownAt: Long = 0L

    private val visible = MutableStateFlow(true)

    fun setVisible(value: Boolean) {
        visible.value = value
    }

    /**
     * Only the words the session actually uses. Observing the whole vocabulary meant every recorded view
     * (once per card shown) re-hydrated and re-mapped every imported word, for a queue that never holds
     * more than a day's worth of cards. The ids only change when a new session starts, so answering a card
     * does not re-run the query at all.
     *
     * The ids travel with the words: when a new batch starts, the words on hand still belong to the old
     * one for a moment, and the pair is what tells the two apart.
     */
    private val words = visible.flatMapLatest { active ->
        if (!active) return@flatMapLatest emptyFlow()
        session
            .distinctUntilChangedBy { it?.sessionId to it?.wordIds }
            .flatMapLatest { batch ->
                val ids = batch?.wordIds.orEmpty()
                vocabularyRepository.observeWordsByIds(ids).map { rows ->
                    if (batch != null && rows.size != ids.size && session.value?.sessionId == batch.sessionId) {
                        val replacement = buildSession()
                        if (session.value?.sessionId == batch.sessionId) {
                            flags.value = CardFlags()
                            session.value = replacement.also(::persist)
                        }
                    }
                    WordSet(batch?.sessionId, ids, rows)
                }
            }
    }

    /**
     * The queue is a batch of [settings.sessionLength] cards; finishing one chains straight into the
     * next batch, so the loop runs with no end screen until the vocabulary itself runs out.
     */
    val uiState: StateFlow<LearnUiState> = combine(session, words, flags) { current, wordSet, cardFlags ->
        Triple(current, wordSet, cardFlags)
    }.scan<Triple<LearningSession?, WordSet, CardFlags>, LearnUiState>(
        LearnUiState.Loading,
    ) { previous, (current, wordSet, cardFlags) ->
        toState(current, wordSet, cardFlags, previous)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), LearnUiState.Loading)

    init {
        viewModelScope.launch {
            val restored = session.value
            if (restored == null || restored.isFinished) startNewSession()
        }
        // An empty tab may stay alive while the user adds words on another tab.
        viewModelScope.launch {
            combine(session, visible) { batch, active -> active && batch?.wordIds?.isEmpty() == true }
                .distinctUntilChanged()
                .collectLatest { empty ->
                    if (empty) {
                        val language = settingsRepository.settings.first().learningLanguage
                        vocabularyRepository.observeStudyIds(language).first { it.isNotEmpty() }
                        startNewSession()
                    }
                }
        }
        // The same word can appear on both sides of a batch boundary.
        viewModelScope.launch {
            uiState
                .map { (it as? LearnUiState.Content)?.cardKey }
                .distinctUntilChanged()
                .collect { card ->
                    if (card != null) {
                        shownAt = timeProvider.nowMillis()
                        vocabularyRepository.recordView(card.second)
                    }
                }
        }
    }

    fun onEvent(event: LearnUiEvent) {
        val state = uiState.value as? LearnUiState.Content ?: return
        if (flags.value.isSubmitting || state.isSubmitting) return
        if (state.session.sessionId != session.value?.sessionId) return
        when (event) {
            is LearnUiEvent.Answer -> answer(event.remembered)
            is LearnUiEvent.SelectMode -> {
                if (event.mode == StudyMode.OPTIONS && !state.hasOptions) return
                if (flags.value.correctPick) return
                val current = flags.value.copy(pickedVariant = null, typeMismatch = false)
                // All three modes stay available on every card, including a word the user meets for the
                // first time: the user decides how to study it rather than being limited to a reveal.
                flags.value = when {
                    // The eye folds the panel away without un-revealing what the user already saw.
                    event.mode == StudyMode.SEE && current.answerMode == StudyMode.SEE ->
                        current.copy(answerMode = null)
                    event.mode == StudyMode.SEE -> current.copy(answerMode = StudyMode.SEE, revealed = true)
                    event.mode == current.answerMode -> current.copy(answerMode = null)
                    else -> current.copy(answerMode = event.mode)
                }
            }
            is LearnUiEvent.TypeText -> flags.value = flags.value.copy(typed = event.text, typeMismatch = false)
            LearnUiEvent.TypeCheck -> typeCheck()
            LearnUiEvent.TypeHint -> hintNextLetter()
            is LearnUiEvent.PickVariant -> {
                if (state.hasOptions && event.text in state.variants) pickVariant(event.text)
            }
            LearnUiEvent.Reveal -> flags.value = flags.value.copy(revealed = true)
            LearnUiEvent.ToggleSaved -> toggleSaved()
        }
    }

    /**
     * An option is never answered silently: the picked button colours itself first вЂ” green when it is
     * right, red when it is not вЂ” and only a correct pick advances, after the flash has been seen.
     */
    private fun pickVariant(text: String) {
        val current = flags.value
        if (current.isSubmitting || current.correctPick) return
        if (isCorrectAnswer(text)) {
            val card = (uiState.value as? LearnUiState.Content)?.cardKey ?: return
            flags.value = current.copy(pickedVariant = text, correctPick = true, typeMismatch = false)
            viewModelScope.launch {
                delay(VARIANT_FLASH_MILLIS)
                // Let the green fade back out before the card changes, so the two motions never overlap.
                if ((uiState.value as? LearnUiState.Content)?.cardKey != card || !flags.value.correctPick) return@launch
                flags.value = flags.value.copy(pickedVariant = null)
                delay(VARIANT_SETTLE_MILLIS)
                // Only this card may be answered: a swipe in the meantime may already have moved on.
                val state = uiState.value as? LearnUiState.Content
                if (state?.cardKey == card && flags.value.correctPick) {
                    answer(remembered = true)
                }
            }
        } else {
            flags.value = current.copy(pickedVariant = text, typeMismatch = true)
        }
    }

    /** Typing the correct answer is the same as answering "remembered" by hand. */
    private fun typeCheck() {
        if (isCorrectAnswer(flags.value.typed)) {
            answer(remembered = true)
        } else {
            flags.value = flags.value.copy(typeMismatch = true)
        }
    }

    private fun isCorrectAnswer(text: String): Boolean {
        val guess = normalizeAnswer(text)
        if (guess.isEmpty()) return false
        val word = (uiState.value as? LearnUiState.Content)?.expectedAnswer.orEmpty()
        return normalizeAnswer(word) == guess
    }

    /**
     * The comparison is deliberately lenient: case and runs of whitespace do not matter, but a different
     * word stays wrong so typing is worth the same credit as a remembered card.
     */
    private fun normalizeAnswer(value: String): String = value.trim().lowercase().replace(WHITESPACE_REGEX, " ")

    /**
     * The hint always builds the hidden answer, because that is what the user must recall.
     *
     * The button never dead-ends: text that already is the beginning of the word grows by one letter,
     * text whose letters are in the word but in the wrong places gets the missing letter back where it
     * belongs, and text that shares nothing with the word is wiped - a wrong start is better cleared
     * than left to rot.
     */
    private fun hintNextLetter() {
        val state = uiState.value as? LearnUiState.Content ?: return
        val target = state.expectedAnswer
        val typed = flags.value.typed
        val next = when {
            typed.isEmpty() -> target.take(1)
            target.startsWith(typed, ignoreCase = true) -> target.take(typed.length + 1)
            else -> fillMissingLetters(target, typed) ?: target.take(1)
        }
        flags.value = flags.value.copy(typed = next, typeMismatch = false)
    }

    /**
     * The typed letters in the order the word has them, with the ones the user skipped written back in.
     * Null when the typed text shares nothing with the word.
     */
    private fun fillMissingLetters(target: String, typed: String): String? {
        var index = 0
        var last = -1
        for (char in typed) {
            val found = target.indexOf(char, index, ignoreCase = true)
            if (found < 0) return null
            last = found
            index = found + 1
        }
        return if (last < 0) null else target.take(last + 1)
    }

    /**
     * Up to four options for the card, stable for a given card: three distractors from the same
     * batch plus the real word, shuffled with a seed derived from the word id.
     */
    private fun variantsFor(current: WordWithProgress, pool: List<WordWithProgress>, position: Int): List<String> {
        // The prompt determines the language of every option, even in a mixed batch.
        val englishFirst = current.progress.isUntouched
        val correct = current.answerFor(englishFirst)
        if (correct.isBlank()) return emptyList()
        val wrong = pool.asSequence()
            .map { it.answerFor(englishFirst) }
            .filter { it.isNotEmpty() && normalizeAnswer(it) != normalizeAnswer(correct) }
            .distinctBy(::normalizeAnswer)
            .toList()
        if (wrong.isEmpty()) return emptyList()
        val random = Random(current.word.id.hashCode() + position)
        val picks = wrong.shuffled(random).take(VARIANT_COUNT - 1)
        return (picks + correct).shuffled(random)
    }

    /**
     * Answers the card on screen. A word the user has never met is only triaged: "I know it" graduates it
     * right away (tomorrow's review still checks the claim), "study it" puts it into the rotation. Every
     * other answer is a normal review answer, and the word graduates once it collects enough correct
     * answers in a row.
     */
    private fun answer(remembered: Boolean) {
        val state = uiState.value as? LearnUiState.Content ?: return
        if (flags.value.isSubmitting) return
        val word = state.current
        val sessionId = state.session.sessionId
        val duration = (timeProvider.nowMillis() - shownAt).coerceIn(0, MAX_CARD_DURATION_MILLIS)
        flags.value = flags.value.copy(isSubmitting = true, submitFailed = false)
        viewModelScope.launch {
            val stored = when {
                state.isFirstEncounter && remembered -> markWordKnown(word.word.id, sessionId)
                state.isFirstEncounter -> startStudyingWord(word.word.id, sessionId)
                else -> submitReviewAnswer(
                    wordId = word.word.id,
                    sessionId = sessionId,
                    rating = if (remembered) ReviewRating.GOOD else ReviewRating.AGAIN,
                    durationMs = duration,
                )
            }
            if (session.value?.sessionId != sessionId) return@launch
            if (stored is AppResult.Success) {
                val duplicate = stored.data == ReviewSubmitResult.Duplicate
                val combo = when {
                    duplicate || state.isFirstEncounter -> state.session.combo
                    remembered -> state.session.combo + 1
                    else -> 0
                }
                complete(word.word.id, combo, if (duplicate) 0 else XP_PER_CARD)
                flags.value = CardFlags()
            } else {
                // The card stays and can be answered again; any half-played pick flash is dropped with it.
                flags.value = flags.value.copy(
                    isSubmitting = false,
                    submitFailed = true,
                    pickedVariant = null,
                    correctPick = false,
                )
            }
        }
    }

    private fun toggleSaved() {
        val state = uiState.value as? LearnUiState.Content ?: return
        viewModelScope.launch {
            vocabularyRepository.setSaved(state.current.word.id, !state.current.progress.isSaved)
        }
    }

    /**
     * Finishes the card and in one breath continues the loop: if this was the last card of the batch,
     * the next one starts without an end screen вЂ” the user simply never runs out of cards.
     */
    private suspend fun complete(wordId: String, combo: Int, points: Int) {
        val current = session.value ?: return
        hideReward?.cancel()
        reward.value = null
        // Save the final answer too: loading the next batch can suspend across process recreation.
        val updated = current.copy(
            completedWordIds = current.completedWordIds + wordId,
            combo = combo,
            earnedXp = current.earnedXp + points,
            completedAt = null,
            currentPosition = current.currentPosition + 1,
        ).also(::persist)
        session.value = updated
        if (updated.isFinished) startNewSession()
    }

    private suspend fun buildSession(): LearningSession {
        val settings = settingsRepository.settings.first()
        return startLearningSession(settings.learningLanguage, settings.sessionLength)
    }

    private suspend fun startNewSession() {
        val previous = session.value
        val next = buildSession()
        if (session.value != previous) return
        val finished = previous?.takeIf { it.isFinished }
        session.value = next.copy(combo = finished?.combo ?: 0).also(::persist)
        if (finished != null) {
            reward.value = finished.earnedXp
            hideReward = viewModelScope.launch {
                delay(2_200)
                reward.value = null
            }
        }
    }

    private fun toState(
        current: LearningSession?,
        wordSet: WordSet,
        flags: CardFlags,
        previous: LearnUiState,
    ): LearnUiState {
        if (current == null) return LearnUiState.Loading
        if (current.isFinished || wordSet.sessionId != current.sessionId || wordSet.ids != current.wordIds) {
            // The words on hand still belong to the previous batch: the card that is on screen stays,
            // so a finished batch does not flash an empty screen while the new words are on their way.
            return (previous as? LearnUiState.Content)?.copy(isSubmitting = true) ?: LearnUiState.Loading
        }
        val ordered = orderOf(current, wordSet.words)
        if (ordered.isEmpty()) return LearnUiState.Empty
        val position = current.currentPosition.coerceIn(0, ordered.lastIndex)
        return LearnUiState.Content(
            session = current.copy(currentPosition = position),
            items = ordered,
            current = ordered[position],
            variants = variantsFor(ordered[position], ordered, position),
            answerMode = flags.answerMode,
            typed = flags.typed,
            typeMismatch = flags.typeMismatch,
            pickedVariant = flags.pickedVariant,
            correctPick = flags.correctPick,
            revealed = flags.revealed,
            isSubmitting = flags.isSubmitting,
            submitFailed = flags.submitFailed,
        )
    }

    private fun orderOf(session: LearningSession, words: List<WordWithProgress>): List<WordWithProgress> {
        val byId = words.associateBy { it.word.id }
        return session.wordIds.mapNotNull(byId::get)
    }

    // Session state is mirrored into SavedStateHandle so it survives configuration changes and process death.
    private fun persist(value: LearningSession) {
        savedStateHandle[KEY_SESSION_ID] = value.sessionId
        savedStateHandle[KEY_WORD_IDS] = ArrayList(value.wordIds)
        savedStateHandle[KEY_STARTED_AT] = value.startedAt
        savedStateHandle[KEY_POSITION] = value.currentPosition
        savedStateHandle[KEY_COMBO] = value.combo
        savedStateHandle[KEY_XP] = value.earnedXp
        savedStateHandle[KEY_COMPLETED] = ArrayList(value.completedWordIds.toList())
        value.completedAt?.let { savedStateHandle[KEY_COMPLETED_AT] = it }
    }

    private fun restoreSession(): LearningSession? {
        val wordIds = savedStateHandle.get<ArrayList<String>>(KEY_WORD_IDS)?.takeIf { it.isNotEmpty() } ?: return null
        return LearningSession(
            sessionId = savedStateHandle[KEY_SESSION_ID] ?: return null,
            wordIds = wordIds,
            currentPosition = savedStateHandle[KEY_POSITION] ?: 0,
            combo = savedStateHandle[KEY_COMBO] ?: 0,
            earnedXp = savedStateHandle[KEY_XP] ?: 0,
            startedAt = savedStateHandle[KEY_STARTED_AT] ?: 0L,
            completedAt = savedStateHandle[KEY_COMPLETED_AT],
            completedWordIds = savedStateHandle.get<ArrayList<String>>(KEY_COMPLETED)?.toSet() ?: emptySet(),
        )
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val MAX_CARD_DURATION_MILLIS = 120_000L
        const val VARIANT_COUNT = 4
        const val VARIANT_FLASH_MILLIS = 450L
        const val VARIANT_SETTLE_MILLIS = 160L
        val WHITESPACE_REGEX = Regex("\\s+")
        const val KEY_SESSION_ID = "session_id"
        const val KEY_WORD_IDS = "session_word_ids"
        const val KEY_STARTED_AT = "session_started_at"
        const val KEY_POSITION = "session_position"
        const val KEY_COMBO = "session_combo"
        const val KEY_XP = "session_xp"
        const val KEY_COMPLETED = "session_completed"
        const val KEY_COMPLETED_AT = "session_completed_at"
    }
}
