package com.rewordly.app.data.repository

import com.rewordly.app.core.common.TimeProvider
import com.rewordly.app.core.common.di.ApplicationScope
import com.rewordly.app.core.database.dao.DailyActivityDao
import com.rewordly.app.core.database.dao.ReviewLogDao
import com.rewordly.app.core.database.dao.WordDao
import com.rewordly.app.core.database.dao.WordProgressDao
import com.rewordly.app.data.local.toDomain
import com.rewordly.app.data.local.toStorageKey
import com.rewordly.app.domain.model.DailyActivity
import com.rewordly.app.domain.model.DailyProgress
import com.rewordly.app.domain.model.ProgressOverview
import com.rewordly.app.domain.model.ReviewDay
import com.rewordly.app.domain.model.ReviewHistory
import com.rewordly.app.domain.model.ReviewStatistics
import com.rewordly.app.domain.repository.ProgressRepository
import com.rewordly.app.domain.repository.SettingsRepository
import com.rewordly.app.domain.usecase.ComputeStreakUseCase
import com.rewordly.app.domain.usecase.ReviewHistoryCalculator
import com.rewordly.app.domain.usecase.ReviewQueueBuilder
import com.rewordly.app.domain.usecase.ReviewStatisticsCalculator
import com.rewordly.app.domain.usecase.ReviewTotals
import com.rewordly.app.domain.usecase.recentGraduations
import com.rewordly.app.domain.usecase.weeklyReport
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn

/** Daily goal, totals, streak, statistics and history computed from local Room data only. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class DefaultProgressRepository @Inject constructor(
    private val progressDao: WordProgressDao,
    private val activityDao: DailyActivityDao,
    private val reviewLogDao: ReviewLogDao,
    private val wordDao: WordDao,
    private val settingsRepository: SettingsRepository,
    private val timeProvider: TimeProvider,
    private val computeStreak: ComputeStreakUseCase,
    @ApplicationScope private val scope: CoroutineScope,
) : ProgressRepository {

    private val calendar = flow {
        while (true) {
            emit(timeProvider.today() to timeProvider.zone())
            delay((timeProvider.startOfTomorrowMillis() - timeProvider.nowMillis()).coerceIn(1L, 60_000L))
        }
    }.distinctUntilChanged().shareIn(scope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), replay = 1)

    private val sharing = SharingStarted.WhileSubscribed(OVERVIEW_STOP_TIMEOUT_MILLIS, replayExpirationMillis = 0)

    // Group once per log change, independent of progress updates (views, favourites, goals).
    private val grouped = calendar.flatMapLatest { (today, zone) ->
        reviewLogDao.observeSince(historyStart(today)).map { rows ->
            val log = rows.map { it.toDomain() }
            val since = today.minusDays(29).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            Triple(today, ReviewHistoryCalculator.byDay(log, zone), recentGraduations(log, since, end))
        }
    }.shareIn(scope, sharing, replay = 1)

    private fun historyStart(today: LocalDate) = today.minusDays((ACTIVITY_WINDOW_DAYS - 1).toLong())
        .atStartOfDay(timeProvider.zone()).toInstant().toEpochMilli()

    private fun daysFor(today: LocalDate): Flow<List<ReviewDay>> =
        grouped.filter { it.first == today }.map { it.second }

    private val overview = calendar.flatMapLatest { (today, _) -> buildOverview(today) }
        .shareIn(scope, sharing, replay = 1)

    override fun observeOverview(): Flow<ProgressOverview> = overview.filter { it.today.date == timeProvider.today() }

    private fun buildOverview(today: LocalDate): Flow<ProgressOverview> {
        val goalAndTotal = settingsRepository.settings
            .map { it.learningLanguage.tag to it.dailyGoal }
            .distinctUntilChanged()
            .flatMapLatest { (language, goal) -> wordDao.observeCount(language).map { goal to it } }

        return combine(
            progressDao.observeCounts(dueBoundary(), invalidBoundary()),
            goalAndTotal,
            activityDao.observeRange(
                fromDay = "0001-01-01",
                toDay = today.toStorageKey(),
            ),
            grouped.filter { it.first == today },
            combine(
                reviewLogDao.observeOlderTimes(historyStart(today)).distinctUntilChanged(),
                reviewLogDao.skills(),
            ) { times, skills ->
                val zone = timeProvider.zone()
                val older = times.groupingBy { ReviewHistoryCalculator.localDate(it, zone) }.eachCount()
                Triple(times.size, older, skills.associate { it.skill to it.total })
            },
        ) { counts, totals, legacy, (_, days, graduated), (olderCount, older, skills) ->
            val (goal, totalWords) = totals
            val byDay = ReviewHistoryCalculator.activity(days, legacy.map { it.toDomain() })
                .associateBy { it.date }
            val reviewedToday = days.firstOrNull { it.date == today }?.reviewedWords ?: 0
            ProgressOverview(
                today = progressOf(byDay[today], today, goal),
                wordsLearned = counts.learned,
                wordsReviewed = counts.reviewed,
                wordsDueToday = counts.due,
                newWordsAvailable = (totalWords - counts.started).coerceAtLeast(0),
                reviewedToday = reviewedToday,
                savedWords = counts.saved,
                totalWords = totalWords,
                streak = computeStreak(byDay.values.toList(), today, older.keys),
                weekly = weeklyReport(today, byDay.values, graduated).let {
                    it.copy(record = maxOf(it.record, older.values.maxOrNull() ?: 0), skills = skills)
                },
                practiceCount = olderCount + days.sumOf { it.activity },
                activity = (CHART_WINDOW_DAYS - 1 downTo 0).map { offset ->
                    val date = today.minusDays(offset.toLong())
                    progressOf(byDay[date], date, goal)
                },
            )
        }
    }

    override fun observeStatistics(): Flow<ReviewStatistics> = calendar.flatMapLatest { (today, _) ->
        combine(
            progressDao.observeCounts(dueBoundary(), invalidBoundary()),
            reviewLogDao.observeTotals(),
            daysFor(today),
        ) { counts, totals, days ->
            val reviewedToday = days.firstOrNull { it.date == today }?.reviewedWords ?: 0
            ReviewStatisticsCalculator.calculate(
                totals = ReviewTotals(totals.total, totals.correct, totals.qualitySum),
                wordsRemembered = counts.remembered,
                wordsForgotten = counts.forgotten,
                wordsReviewedToday = reviewedToday,
                wordsStillDue = counts.due,
            )
        }
    }

    override fun observeHistory(): Flow<ReviewHistory> = grouped.map { ReviewHistory(it.second) }

    private fun dueBoundary(): Long = timeProvider.startOfTomorrowMillis()

    private fun invalidBoundary(): Long = timeProvider.nowMillis() + ReviewQueueBuilder.MAX_VALID_FUTURE_MILLIS

    private fun progressOf(activity: DailyActivity?, date: LocalDate, goal: Int) = DailyProgress(
        date = date,
        wordsLearned = activity?.wordsLearned ?: 0,
        wordsReviewed = activity?.wordsReviewed ?: 0,
        goal = goal,
    )

    private companion object {
        const val CHART_WINDOW_DAYS = 7
        const val ACTIVITY_WINDOW_DAYS = 365

        /** How long the shared overview keeps its upstream alive after the last subscriber leaves. */
        const val OVERVIEW_STOP_TIMEOUT_MILLIS = 5_000L
    }
}
