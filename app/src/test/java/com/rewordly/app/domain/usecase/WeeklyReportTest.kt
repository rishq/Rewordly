package com.rewordly.app.domain.usecase

import com.rewordly.app.domain.model.DailyActivity
import com.rewordly.app.domain.model.ReviewKind
import com.rewordly.app.domain.model.ReviewLogEntry
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeeklyReportTest {
    private val monday = LocalDate.of(2026, 12, 28)
    private val activity = (0L..7L).map { DailyActivity(monday.minusDays(it), 1, it.toInt()) }

    @Test fun onlyOneGapIsProtectedWithoutAddingActivity() {
        assertEquals(8, ComputeStreakUseCase.compute(activity, monday.plusDays(2)).current)
        assertEquals(0, ComputeStreakUseCase.compute(activity, monday.plusDays(3)).current)
        val more = activity + DailyActivity(monday.plusDays(2), 1, 0)
        assertEquals(9, ComputeStreakUseCase.compute(more, monday.plusDays(2)).current)
        assertEquals(0, ComputeStreakUseCase.compute(more, monday.plusDays(4)).current)
    }

    @Test fun comparesOnlyMondayAndDoesNotExtrapolateOneDay() {
        val report = weeklyReport(monday, activity, 3)
        assertEquals(1, report.actions)
        assertEquals(8, report.previous)
        assertEquals(8, report.record)
        assertNull(weeklyReport(monday, activity.take(1), 1).forecast)
    }

    @Test fun forecastIncludesTodayAndStartsAtFirstActiveDay() {
        assertEquals(30, weeklyReport(monday, activity.take(7), 7).forecast)
        val log = (0..10).map { ReviewLogEntry("apple", ReviewKind.REVIEW, 4, it.toLong(), null) }
        assertEquals(1, recentGraduations(log, 0, 11))
        assertEquals(0, recentGraduations(log, 5, 11))
    }
}
