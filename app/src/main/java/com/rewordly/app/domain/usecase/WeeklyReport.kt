package com.rewordly.app.domain.usecase

import com.rewordly.app.domain.model.DailyActivity
import com.rewordly.app.domain.model.LearningRules
import com.rewordly.app.domain.model.ReviewKind
import com.rewordly.app.domain.model.ReviewLogEntry
import com.rewordly.app.domain.model.WeeklyReport
import java.time.LocalDate
import kotlin.math.roundToInt

fun weeklyReport(today: LocalDate, activity: Collection<DailyActivity>, graduated: Int): WeeklyReport {
    val monday = today.minusDays(today.dayOfWeek.value - 1L)
    val current = activity.filter { it.date in monday..today && it.actions > 0 }
    val previous = activity.filter { it.date in monday.minusWeeks(1)..today.minusWeeks(1) }
    val recent = activity.filter { it.date in today.minusDays(29)..today && it.actions > 0 }
    val span = recent.maxOfOrNull { today.toEpochDay() - it.date.toEpochDay() + 1 } ?: 0L
    val forecast = if (span >= 7 && recent.size >= 3) (graduated * 30.0 / span).roundToInt() else null
    return WeeklyReport(
        actions = current.sumOf { it.actions },
        previous = previous.sumOf { it.actions },
        days = current.size,
        record = activity.maxOfOrNull { it.actions } ?: 0,
        forecast = forecast,
    )
}

/** Count each word once when it reaches five passes in a run in the ordered journal. */
fun recentGraduations(log: List<ReviewLogEntry>, since: Long, end: Long): Int {
    val streaks = mutableMapOf<String, Int>()
    val words = mutableSetOf<String>()
    for (entry in log) {
        val id = entry.wordId
        val passed = entry.kind == ReviewKind.REVIEW && entry.quality in 3..5
        val count = if (passed) (streaks[id] ?: 0) + 1 else 0
        streaks[id] = count
        if (count == LearningRules.GRADUATION_REPETITIONS && entry.reviewedAt in since until end) words += id
    }
    return words.size
}
