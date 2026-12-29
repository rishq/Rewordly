package com.rewordly.app.domain.usecase

import com.rewordly.app.domain.model.DailyActivity
import com.rewordly.app.domain.model.Streak
import java.time.LocalDate
import javax.inject.Inject

/**
 * Local learning streak from the calendar days the user was active.
 * A day counts as active when at least one word was learned or reviewed. No scheduling involved.
 */
class ComputeStreakUseCase @Inject constructor() {
    operator fun invoke(
        activity: List<DailyActivity>,
        today: LocalDate,
        earlierDays: Set<LocalDate> = emptySet(),
    ): Streak = compute(activity, today, earlierDays)

    companion object {
        fun compute(activity: List<DailyActivity>, today: LocalDate, earlierDays: Set<LocalDate> = emptySet()): Streak {
            val activeDays = activity.filter { it.actions > 0 }.map { it.date }.toSortedSet()
            activeDays.addAll(earlierDays)
            if (activeDays.isEmpty()) return Streak()
            val lastActive = activeDays.last()
            var longest = 0
            var run = 0
            var charge = 0
            var previous = activeDays.first()
            for (day in activeDays) {
                val distance = day.toEpochDay() - previous.toEpochDay()
                if (distance > 1) {
                    if (distance != 2L || charge < 7) run = 0
                    charge = 0
                }
                run++
                charge++
                previous = day
                if (run > longest) longest = run
            }
            val gap = today.toEpochDay() - lastActive.toEpochDay()
            val frozen = gap == 2L && charge >= 7
            val current = if (gap in 0L..1L || frozen) run else 0
            return Streak(current, longest, lastActive, freezeReady = gap in 0L..1L && charge >= 7, frozen = frozen)
        }
    }
}
