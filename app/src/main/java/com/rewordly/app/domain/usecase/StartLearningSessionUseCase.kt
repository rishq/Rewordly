package com.rewordly.app.domain.usecase

import com.rewordly.app.core.common.TimeProvider
import com.rewordly.app.domain.model.LearningLanguage
import com.rewordly.app.domain.model.LearningSession
import com.rewordly.app.domain.model.WordWithProgress
import com.rewordly.app.domain.model.isGraduated
import com.rewordly.app.domain.model.isUntouched
import com.rewordly.app.domain.repository.VocabularyRepository
import javax.inject.Inject
import kotlin.random.Random

/**
 * Builds the study session shown by the "Cards" tab: a random mix of words the user has never seen and
 * words still being practised. Words that graduated ([isGraduated]) are left out for good - after that
 * they only come back through the spaced-repetition queue.
 */
class StartLearningSessionUseCase @Inject constructor(
    private val vocabularyRepository: VocabularyRepository,
    private val timeProvider: TimeProvider,
) {
    suspend operator fun invoke(language: LearningLanguage, size: Int = DEFAULT_SIZE): LearningSession =
        newSession(vocabularyRepository.studyBatch(language, size))

    private fun newSession(ids: List<String>): LearningSession {
        val startedAt = timeProvider.nowMillis()
        return LearningSession(
            sessionId = sessionId(startedAt),
            wordIds = ids,
            startedAt = startedAt,
        )
    }

    companion object {
        const val DEFAULT_SIZE = 10

        fun sessionId(startedAt: Long): String = "session-$startedAt"
    }
}

/**
 * Pure session content, deterministic for a given [random]. New words and words in progress are shuffled
 * inside their own group and then drawn alternately, so a large backlog of brand new words can never push
 * the words the user is actually practising out of the session - and a session that has both kinds of word
 * always contains both.
 */
object StudyQueueBuilder {
    fun build(words: List<WordWithProgress>, size: Int, random: Random = Random.Default): List<WordWithProgress> {
        return pick(words, size, random) { if (it.progress.isGraduated) null else it.progress.isUntouched }
    }

    /** Null excludes the item. Draw only the requested prefix of a Fisher-Yates shuffle. */
    internal inline fun <T> pick(
        pool: List<T>,
        size: Int,
        random: Random = Random.Default,
        classify: (T) -> Boolean?,
    ): List<T> {
        if (size <= 0) return emptyList()
        val fresh = ArrayList<T>()
        val active = ArrayList<T>()
        for (item in pool) {
            when (classify(item)) {
                true -> fresh.add(item)
                false -> active.add(item)
                null -> continue
            }
        }
        val result = ArrayList<T>(minOf(size, fresh.size + active.size))
        var preferFresh = random.nextBoolean()
        while (result.size < size && (fresh.isNotEmpty() || active.isNotEmpty())) {
            val group = if (active.isEmpty() || (preferFresh && fresh.isNotEmpty())) fresh else active
            val index = random.nextInt(group.size)
            result.add(group[index])
            group[index] = group.last()
            group.removeAt(group.lastIndex)
            preferFresh = !preferFresh
        }
        return result
    }
}
