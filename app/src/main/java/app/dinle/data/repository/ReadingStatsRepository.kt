package app.dinle.data.repository

import app.dinle.data.db.BreakdownRow
import app.dinle.data.db.ReadingSessionDao
import app.dinle.data.db.ReadingSessionEntity
import app.dinle.domain.stats.PendingSession
import app.dinle.domain.stats.SessionMode
import app.dinle.domain.stats.StreakCalculator
import app.dinle.domain.stats.StreakSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** Reading and listening time (v1.1 spec §3.3). Written only by ReadingSessionTracker; read by Now and Journal. */
class ReadingStatsRepository(private val dao: ReadingSessionDao) {
    /** Every day with any time, oldest first. Small: one row per active day. */
    fun observeDailyTotals(): Flow<List<DayTotal>> = dao.observeDailyTotals().map { rows ->
        rows.mapNotNull { row -> parseDate(row.localDate)?.let { DayTotal(it, row.seconds) } }
    }

    /** The streak and today's goal progress; [today] and [dailyGoalMinutes] come from the caller. */
    fun observeStreak(today: () -> LocalDate, dailyGoalMinutes: Flow<Int>): Flow<StreakSummary> =
        combine(observeDailyTotals(), dailyGoalMinutes) { days, goal ->
            StreakCalculator.compute(days.associate { it.date to it.seconds }, today(), goal)
        }

    /** Seconds by mode and language from [from] to [to], both inclusive. */
    fun observeBreakdown(from: LocalDate, to: LocalDate): Flow<StatsBreakdown> =
        dao.observeBreakdown(from.toString(), to.toString()).map(::toBreakdown)

    fun observeAllTimeBreakdown(): Flow<StatsBreakdown> = dao.observeAllTimeBreakdown().map(::toBreakdown)

    suspend fun record(sessions: List<PendingSession>) {
        if (sessions.isEmpty()) return
        dao.insertAll(
            sessions.filter { it.durationSec > 0 }.map {
                ReadingSessionEntity(
                    bookId = it.key.bookId,
                    localDate = it.localDate.toString(),
                    startedAtEpochMs = it.startedAtEpochMs,
                    durationSec = it.durationSec,
                    mode = it.key.mode.name,
                    bookLanguage = it.key.bookLanguage,
                )
            },
        )
    }

    private fun toBreakdown(rows: List<BreakdownRow>): StatsBreakdown {
        var b = StatsBreakdown()
        rows.forEach { row ->
            b = when (row.mode) {
                SessionMode.LISTEN.name -> b.copy(listenSeconds = b.listenSeconds + row.seconds)
                else -> b.copy(readSeconds = b.readSeconds + row.seconds)
            }
            b = when (row.bookLanguage) {
                "tr" -> b.copy(turkishSeconds = b.turkishSeconds + row.seconds)
                "en" -> b.copy(englishSeconds = b.englishSeconds + row.seconds)
                else -> b.copy(otherSeconds = b.otherSeconds + row.seconds)
            }
        }
        return b
    }

    private fun parseDate(iso: String): LocalDate? = runCatching { LocalDate.parse(iso) }.getOrNull()
}
