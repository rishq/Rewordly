package com.rewordly.app.data.repository

import com.rewordly.app.core.database.entity.DailyActivityEntity
import com.rewordly.app.core.database.entity.ReviewLogEntity
import com.rewordly.app.data.local.MockVocabulary
import com.rewordly.app.domain.model.WordStatus
import com.rewordly.app.domain.usecase.ComputeStreakUseCase
import com.rewordly.app.testing.FakeDailyActivityDao
import com.rewordly.app.testing.FakeReviewLogDao
import com.rewordly.app.testing.FakeSettingsRepository
import com.rewordly.app.testing.FakeWordDao
import com.rewordly.app.testing.FakeWordProgressDao
import com.rewordly.app.testing.TestTimeProvider
import com.rewordly.app.testing.progressOf
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultProgressRepositoryTest {
    private val wordDao = FakeWordDao(MockVocabulary.words)
    private val progressDao = FakeWordProgressDao(wordDao.progress)
    private val activityDao = FakeDailyActivityDao()
    private val logDao = FakeReviewLogDao(wordDao.progress)
    private val settings = FakeSettingsRepository()
    private val time = TestTimeProvider()

    /**
     * The repository shares its overview in an app-wide scope; the test hands it the scope it can cancel,
     * because the sharing coroutine outlives a single collection by design.
     */
    private fun TestScope.repository() = DefaultProgressRepository(
        progressDao,
        activityDao,
        logDao,
        wordDao,
        settings,
        time,
        ComputeStreakUseCase(),
        backgroundScope,
    )

    @Test
    fun levelIncludesOldAnswersAndCountsEachLogOnce() = runTest {
        val entry = ReviewLogEntity(
            wordId = "word",
            sessionId = "first",
            kind = "LEARN",
            quality = -1,
            reviewedAt = 1L,
            durationMs = null,
            intervalBefore = 0,
            intervalAfter = 1,
        )
        logDao.insertLog(entry)
        logDao.insertLog(entry)
        repeat(19) {
            logDao.insertLog(
                entry.copy(
                    sessionId = "review-$it",
                    reviewedAt = if (it == 0) 2L else time.nowMillis(),
                    kind = "REVIEW",
                    quality = 1,
                ),
            )
        }
        val overview = repository().observeOverview().first()
        assertEquals(20, overview.practiceCount)
        assertEquals(100, overview.xp)
        assertEquals(2, overview.level)
        assertEquals(0, overview.levelXp)
        assertEquals(95, overview.copy(practiceCount = 19).levelXp)
    }

    @Test
    fun streakIncludesDaysBeforeHistoryWindow() = runTest {
        activityDao.rows.value = List(400) {
            DailyActivityEntity(time.today().minusDays(it.toLong()).toString(), wordsLearned = 1, wordsReviewed = 0)
        }
        assertEquals(400, repository().observeOverview().first().streak.current)
    }

    @Test
    fun activeOverview_rollsOverAtMidnight() = runTest {
        time.setNow(time.startOfTomorrowMillis() - 1000)
        val tomorrow = time.today().plusDays(1)
        val repo = repository()
        val next = async { repo.observeOverview().first { it.today.date == tomorrow } }
        assertEquals(time.today(), repo.observeOverview().first().today.date)
        time.advanceMillis(1000)
        kotlinx.coroutines.delay(1001)
        assertEquals(tomorrow, next.await().today.date)
    }

    @Test
    fun overview_usesTheStoredDailyGoalAndRealCounts() = runTest {
        settings.setDailyGoal(15)
        wordDao.addProgress(progressOf("en-beautiful", updatedAt = 1) { copy(status = WordStatus.LEARNED) })
        wordDao.addProgress(progressOf("en-improve", updatedAt = 1) { copy(isSaved = true) })
        activityDao.rows.value =
            listOf(DailyActivityEntity(time.today().toString(), wordsLearned = 4, wordsReviewed = 2))

        val overview = repository().observeOverview().first()
        assertEquals(15, overview.today.goal)
        assertEquals(4, overview.today.wordsLearned)
        assertEquals(2, overview.today.wordsReviewed)
        assertEquals(1, overview.wordsLearned)
        assertEquals(1, overview.savedWords)
        // A learned word without a schedule is due, a merely saved word is not.
        assertEquals(1, overview.wordsDueToday)
        assertEquals(MockVocabulary.words.size - 1, overview.newWordsAvailable)
        assertEquals(MockVocabulary.words.size, overview.totalWords)
        assertEquals(1, overview.streak.current)
    }

    @Test
    fun activityChart_alwaysHasSevenDaysEndingToday() = runTest {
        val overview = repository().observeOverview().first()
        assertEquals(7, overview.activity.size)
        assertEquals(time.today(), overview.activity.last().date)
        assertEquals(0, overview.activity.sumOf { it.wordsLearned })
        assertEquals(0, overview.streak.current)
        assertEquals(1, overview.level)
        assertEquals(0, overview.xp)
    }
}
