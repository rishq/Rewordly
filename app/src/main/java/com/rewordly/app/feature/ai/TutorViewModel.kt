package com.rewordly.app.feature.ai

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.rewordly.app.core.common.AppError
import com.rewordly.app.core.common.AppResult
import com.rewordly.app.core.database.dao.WordDao
import com.rewordly.app.core.navigation.TutorRoute
import com.rewordly.app.data.repository.TutorRepository
import com.rewordly.app.domain.model.Word
import com.rewordly.app.domain.repository.SettingsRepository
import com.rewordly.app.domain.repository.VocabularyRepository
import com.rewordly.app.domain.service.TutorReply
import com.rewordly.app.domain.service.tutorPrompt
import com.rewordly.app.domain.service.usedWords
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltViewModel
class TutorViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val repo: TutorRepository,
    private val settings: SettingsRepository,
    private val vocabulary: VocabularyRepository,
    private val dao: WordDao,
) : ViewModel() {
    private val id = handle.toRoute<TutorRoute>().wordId
    val explaining = id.isNotEmpty()
    var targets by mutableStateOf(emptyList<Word>())
        private set
    var level by mutableStateOf("A2")
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<AppError?>(null)
        private set
    var reply by mutableStateOf<TutorReply?>(null)
        private set
    var turns by mutableStateOf(emptyList<String>())
        private set
    var draft by mutableStateOf("")
    var task by mutableStateOf("")
        private set
    val words get() = targets.map { it.text }
    val used get() = usedWords(words, turns.filterIndexed { i, _ -> i % 2 == 1 })

    init {
        load()
    }

    fun load() = runRequest {
        val prefs = settings.settings.first()
        level = prefs.level?.name ?: "A2"
        val ids = if (explaining) {
            listOf(id)
        } else {
            dao.studyCandidates(prefs.learningLanguage.tag).first().filterNot { it.fresh }
                .shuffled().take(10).map { it.id }
        }
        targets = vocabulary.observeWordsByIds(ids).first().map { it.word }.distinctBy { it.text.lowercase() }
    }

    fun ask(mode: String) = runRequest {
        val chat = mode != "story" && mode != "explain"
        val next = if (turns.isEmpty()) turns else turns + draft.trim()
        val history = next.mapIndexed { i, line -> if (i % 2 == 0) "Tutor: $line" else "Student: $line" }
        val language = settings.settings.first().interfaceLanguage.tag
        val prompt = tutorPrompt(mode, words, level, language, history)
        when (val result = repo.ask(prompt)) {
            is AppResult.Failure -> error = result.error
            is AppResult.Success -> {
                if (!result.data.validFor(mode, words)) {
                    error = AppError.InvalidResponse()
                } else {
                    task = mode
                    reply = result.data
                    if (chat) turns = next + result.data.text
                    draft = ""
                }
            }
        }
    }

    private fun runRequest(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = AppError.Database(e)
            } finally {
                busy = false
            }
        }
    }
}
