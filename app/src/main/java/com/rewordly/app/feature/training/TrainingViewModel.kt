package com.rewordly.app.feature.training

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rewordly.app.core.common.AppResult
import com.rewordly.app.core.common.TimeProvider
import com.rewordly.app.core.database.dao.CollectionDao
import com.rewordly.app.core.database.dao.ReviewLogDao
import com.rewordly.app.core.database.dao.WordDao
import com.rewordly.app.core.database.safeDbCall
import com.rewordly.app.domain.model.ReviewRating
import com.rewordly.app.domain.model.WordWithProgress
import com.rewordly.app.domain.model.isUntouched
import com.rewordly.app.domain.repository.SettingsRepository
import com.rewordly.app.domain.repository.VocabularyRepository
import com.rewordly.app.domain.usecase.StartStudyingWordUseCase
import com.rewordly.app.domain.usecase.SubmitReviewAnswerUseCase
import com.rewordly.app.domain.usecase.TrainingMode
import com.rewordly.app.domain.usecase.confusableQuestions
import com.rewordly.app.domain.usecase.gapExample
import com.rewordly.app.domain.usecase.modeFor
import com.rewordly.app.domain.usecase.quickQueue
import com.rewordly.app.domain.usecase.translationPrompt
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class Exercise(
    val wordId: String,
    val mode: TrainingMode,
    val english: String,
    val translation: String,
    val prompt: String,
    val choices: List<String>,
    val textPrompt: String = translation,
)

@HiltViewModel
class TrainingViewModel @Inject constructor(
    state: SavedStateHandle,
    private val vocabulary: VocabularyRepository,
    private val settings: SettingsRepository,
    private val log: ReviewLogDao,
    private val collections: CollectionDao,
    private val words: WordDao,
    private val clock: TimeProvider,
    private val introduce: StartStudyingWordUseCase,
    private val submit: SubmitReviewAnswerUseCase,
) : ViewModel() {
    private val collectionId = state.get<String>("collectionId").orEmpty()
    private val session = UUID.randomUUID().toString()
    var source by mutableStateOf(state.get<String>("start").orEmpty())
        private set
    var busy by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var exercises by mutableStateOf<List<Exercise>?>(null)
        private set
    var index by mutableIntStateOf(0)
        private set
    var correct by mutableIntStateOf(0)
        private set
    var verdict by mutableStateOf<Boolean?>(null)
        private set
    val mistakes get() = source in listOf("recent", "frequent", "week")

    init {
        if (source == "quick" || collectionId.isNotEmpty()) start(source)
    }

    fun start(selection: String) {
        if (busy || exercises != null) return
        source = selection
        busy = true
        failed = false
        viewModelScope.launch {
            when (val result = safeDbCall { load() }) {
                is AppResult.Success -> exercises = result.data
                is AppResult.Failure -> failed = true
            }
            busy = false
        }
    }

    private suspend fun load(): List<Exercise> {
        if (source == "PAIR") {
            return confusableQuestions.shuffled().map {
                Exercise("", TrainingMode.PAIR, it.answer, "", it.prompt, listOf(it.answer, it.other).shuffled())
            }
        }
        val prefs = settings.settings.first()
        val size = prefs.sessionLength
        val ids = when {
            collectionId.isNotEmpty() -> collections.batch(collectionId, size)
            source == "GAP" -> words.exampleIds(prefs.learningLanguage.tag, size * 3)
            mistakes -> {
                val since = if (source == "week") {
                    clock.today().minusDays(6).atStartOfDay(clock.zone()).toInstant().toEpochMilli()
                } else {
                    0L
                }
                log.mistakes(since, source == "frequent", size)
            }
            source == "quick" -> quickQueue(vocabulary.studyBatch(prefs.learningLanguage, 5))
            else -> vocabulary.studyBatch(prefs.learningLanguage, size)
        }
        val pool = vocabulary.observeWordsByIds(ids).first().associateBy { it.word.id }
        val batch = ids.mapNotNull { pool[it] }
            .filter { source != "GAP" || it.word.gapExample() != null }
            .take(if (source == "quick") 5 else size)
        val alternatives = words.alternatives(prefs.learningLanguage.tag, batch.map { it.word.translation.text })
            .groupBy({ it.translation }, { it.text })
        return batch.map { exercise(it, batch, alternatives[it.word.translation.text].orEmpty()) }
    }

    private fun exercise(item: WordWithProgress, pool: List<WordWithProgress>, synonyms: List<String>): Exercise {
        val word = item.word
        val gap = word.gapExample()
        val selected = TrainingMode.entries.find { it.name == source }
        var mode = selected ?: if (item.progress.isUntouched) {
            TrainingMode.INTRO
        } else {
            modeFor(item.progress.consecutiveCorrect)
        }
        if (mode == TrainingMode.GAP && gap == null) mode = TrainingMode.TYPE
        val listen = mode == TrainingMode.LISTEN
        val answer = if (listen) word.translation.text else word.text
        val others = pool.filterNot { it.word.translation.text.equals(word.translation.text, true) }
            .map { if (listen) it.word.translation.text else it.word.text }
            .filterNot { it.equals(answer, true) }.distinctBy { it.lowercase() }.shuffled().take(3)
        if (mode == TrainingMode.CHOICE && others.isEmpty()) mode = TrainingMode.TYPE
        val textPrompt = translationPrompt(
            word.translation.text,
            word.text,
            synonyms.filterNot { it.equals(word.text, true) },
        )
        val prompt = when (mode) {
            TrainingMode.GAP -> listOfNotNull(gap?.text, gap?.translation).joinToString("\n")
            TrainingMode.INTRO -> "${word.text} · ${word.translation.text}"
            TrainingMode.SPEAK -> word.text
            else -> textPrompt
        }
        val choices = (others + answer).shuffled()
        return Exercise(word.id, mode, word.text, word.translation.text, prompt, choices, textPrompt)
    }

    fun answer(card: Exercise, passed: Boolean, skill: TrainingMode = card.mode) {
        if (busy || verdict != null || exercises?.getOrNull(index) !== card) return
        if (card.mode == TrainingMode.PAIR) {
            if (passed) correct++
            verdict = passed
            return
        }
        busy = true
        failed = false
        viewModelScope.launch {
            val result = if (card.mode == TrainingMode.INTRO) {
                introduce(card.wordId, session)
            } else {
                val rating = if (passed) ReviewRating.GOOD else ReviewRating.AGAIN
                submit(card.wordId, session, rating, null, skill.name)
            }
            if (result is AppResult.Failure) {
                failed = true
            } else if (card.mode == TrainingMode.INTRO) {
                index++
            } else {
                if (passed) correct++
                verdict = passed
            }
            busy = false
        }
    }

    fun next() {
        if (verdict == null) return
        verdict = null
        index++
    }
}
