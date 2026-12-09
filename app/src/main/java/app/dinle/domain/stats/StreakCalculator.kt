package app.dinle.domain.stats

import java.time.LocalDate

/** Everything the Now ring and the Journal header show about today and the streak. */
data class StreakSummary(
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val todaySeconds: Long,
    /** Today already has [StreakCalculator.QUALIFYING_SECONDS] of reading or listening. */
    val todayStreakQualified: Boolean,
    val todayGoalMet: Boolean,
    /** todaySeconds / goal, clamped to 0..1, for the ring. */
    val goalProgress: Float,
)

/**
 * The flexible streak (v1.1 spec §3.5, locked): a day counts when it has at least one minute of reading or listening,
 * whatever the daily goal is. The goal only drives the ring and "goal met".
 */
object StreakCalculator {
    const val QUALIFYING_SECONDS: Long = 60
    const val MIN_GOAL_MINUTES: Int = 5
    const val MAX_GOAL_MINUTES: Int = 180
    const val DEFAULT_GOAL_MINUTES: Int = 20

    fun clampGoal(minutes: Int): Int = minutes.coerceIn(MIN_GOAL_MINUTES, MAX_GOAL_MINUTES)

    /**
     * [dailySeconds]: total active seconds per local date (days with none may be absent).
     * A streak still counts as current until [today] ends: if today has not qualified yet, it is the run ending
     * yesterday.
     */
    fun compute(dailySeconds: Map<LocalDate, Long>, today: LocalDate, dailyGoalMinutes: Int): StreakSummary {
        val qualified = dailySeconds.filterValues { it >= QUALIFYING_SECONDS }.keys
        val todaySeconds = dailySeconds[today] ?: 0L
        val todayQualified = today in qualified

        var current = 0
        var day = if (todayQualified) today else today.minusDays(1)
        while (day in qualified) {
            current++
            day = day.minusDays(1)
        }

        var longest = 0
        var run = 0
        var previous: LocalDate? = null
        for (d in qualified.sorted()) {
            run = if (previous != null && previous.plusDays(1) == d) run + 1 else 1
            if (run > longest) longest = run
            previous = d
        }

        val goalSeconds = clampGoal(dailyGoalMinutes) * 60L
        return StreakSummary(
            currentStreakDays = current,
            longestStreakDays = maxOf(longest, current),
            todaySeconds = todaySeconds,
            todayStreakQualified = todayQualified,
            todayGoalMet = todaySeconds >= goalSeconds,
            goalProgress = (todaySeconds.toFloat() / goalSeconds).coerceIn(0f, 1f),
        )
    }
}
