package com.rewordly.app.feature.training

import androidx.lifecycle.SavedStateHandle
import com.rewordly.app.core.database.dao.CollectionDao
import com.rewordly.app.core.database.dao.Membership
import com.rewordly.app.core.database.dao.WordCollection
import com.rewordly.app.data.local.MockVocabulary
import com.rewordly.app.domain.model.WordProgress
import com.rewordly.app.domain.model.WordStatus
import com.rewordly.app.domain.model.WordWithProgress
import com.rewordly.app.domain.service.SpacedRepetitionService
import com.rewordly.app.domain.usecase.StartStudyingWordUseCase
import com.rewordly.app.domain.usecase.SubmitReviewAnswerUseCase
import com.rewordly.app.testing.FakeReviewLogDao
import com.rewordly.app.testing.FakeReviewRepository
import com.rewordly.app.testing.FakeSettingsRepository
import com.rewordly.app.testing.FakeVocabularyRepository
import com.rewordly.app.testing.FakeWordDao
import com.rewordly.app.testing.MainDispatcherRule
import com.rewordly.app.testing.TestTimeProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TrainingViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()
    private val clock = TestTimeProvider()
    private val words = MockVocabulary.words.take(2).map {
        WordWithProgress(it, WordProgress(it.id, WordStatus.LEARNING))
    }
    private val vocabulary = FakeVocabularyRepository(words)
    private val reviews = FakeReviewRepository(vocabulary)
    private val service = SpacedRepetitionService()
    private val collections = object : CollectionDao {
        override fun observe(word: String) = error("Unexpected observation")
        override fun words(id: String) = error("Unexpected observation")
        override suspend fun batch(id: String, size: Int) = listOf(words.first().word.id)
        override suspend fun save(collection: WordCollection) = error("Unexpected save")
        override suspend fun delete(id: String) = error("Unexpected delete")
        override suspend fun add(link: Membership) = error("Unexpected add")
        override suspend fun remove(collection: String, word: String) = error("Unexpected removal")
    }

    private fun vm(collection: String = "", source: String = "quick") = TrainingViewModel(
        SavedStateHandle(mapOf("start" to source, "collectionId" to collection)),
        vocabulary,
        FakeSettingsRepository(),
        FakeReviewLogDao(),
        collections,
        FakeWordDao(vocabulary.items.value.map { it.word }),
        clock,
        StartStudyingWordUseCase(reviews, service, clock),
        SubmitReviewAnswerUseCase(reviews, service, clock),
    )

    @Test
    fun gapModePrioritizesExamplesAndDoesNotLeakTheWord() = runTest {
        val first = words.first()
        val last = words.last()
        vocabulary.items.value = listOf(first, last.copy(word = last.word.copy(examples = emptyList())))
        val vm = vm(source = "")
        vm.start("GAP")
        val card = vm.exercises!!.single()
        assertTrue("___" in card.prompt)
        assertTrue(!card.prompt.contains(card.english, ignoreCase = true))
    }

    @Test
    fun matchingTranslationsNeverBecomeDistractors() = runTest {
        val first = words.first()
        val last = words.last()
        vocabulary.items.value = listOf(first, last.copy(word = last.word.copy(translation = first.word.translation)))
        val vm = vm()
        assertTrue(vm.exercises!!.all { it.choices.size == 1 && "_" in it.prompt })
    }

    @Test
    fun doubleTapDuringWriteAndAfterFeedbackOnlyAdvancesOnce() = runTest {
        val vm = vm()
        val card = vm.exercises!!.first()
        reviews.gate = CompletableDeferred()
        vm.answer(card, true)
        vm.answer(card, false)
        reviews.gate!!.complete(Unit)
        vm.answer(card, true)
        vm.next()
        vm.next()
        vm.answer(card, true)
        assertEquals(1, vm.index)
        assertEquals(1, vm.correct)
        assertEquals(1, reviews.submissions.size)
    }

    @Test
    fun failedSaveDoesNotAdvanceOrScoreAndSingleWordCollectionEnds() = runTest {
        val vm = vm("collection")
        val card = vm.exercises!!.single()
        reviews.failNext = true
        vm.answer(card, true)
        assertTrue(vm.failed)
        assertEquals(0, vm.correct)
        assertEquals(0, vm.index)
        vm.answer(card, true)
        vm.next()
        assertEquals(vm.exercises!!.size, vm.index)
    }
}
