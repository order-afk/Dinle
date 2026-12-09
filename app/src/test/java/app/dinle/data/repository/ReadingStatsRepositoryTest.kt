package app.dinle.data.repository

import android.database.sqlite.SQLiteConstraintException
import app.dinle.data.db.BreakdownRow
import app.dinle.data.db.DayTotalRow
import app.dinle.data.db.ReadingSessionDao
import app.dinle.data.db.ReadingSessionEntity
import app.dinle.domain.stats.PendingSession
import app.dinle.domain.stats.SessionKey
import app.dinle.domain.stats.SessionMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * Audit regression: minutes counted for a book that was deleted before ReadingSessionTracker flushed them failed the
 * reading_sessions → books foreign key (a crash in appScope). They now land in the Journal without a book, as the
 * key's ON DELETE SET NULL keeps the rows written before the delete.
 */
class ReadingStatsRepositoryTest {

    private class FakeSessionDao(private val books: Set<String>) : ReadingSessionDao {
        val rows = ArrayList<ReadingSessionEntity>()

        override suspend fun insertAll(sessions: List<ReadingSessionEntity>) {
            // One statement per batch: a single dangling key rolls the whole batch back, as Room's insert does.
            if (sessions.any { it.bookId != null && it.bookId !in books }) {
                throw SQLiteConstraintException("FOREIGN KEY constraint failed")
            }
            rows += sessions
        }

        override suspend fun existingBookIds(ids: List<String>): List<String> = ids.filter { it in books }
        override fun observeDailyTotals(): Flow<List<DayTotalRow>> = emptyFlow()
        override fun observeBreakdown(from: String, to: String): Flow<List<BreakdownRow>> = emptyFlow()
        override fun observeAllTimeBreakdown(): Flow<List<BreakdownRow>> = emptyFlow()
    }

    private fun session(bookId: String?, seconds: Int, startedAt: Long) =
        PendingSession(SessionKey(bookId, SessionMode.LISTEN, "en"), LocalDate.of(2026, 12, 9), startedAt, seconds)

    @Test
    fun `minutes of a deleted book are kept without the book`() = runTest {
        val dao = FakeSessionDao(books = setOf("present0000000000"))
        ReadingStatsRepository(dao).record(listOf(session("deleted000000000", 90, 1L), session("present0000000000", 30, 2L)))
        assertEquals(listOf(null to 90, "present0000000000" to 30), dao.rows.map { it.bookId to it.durationSec })
    }

    @Test
    fun `a batch with only present books is written as it is`() = runTest {
        val dao = FakeSessionDao(books = setOf("present0000000000"))
        ReadingStatsRepository(dao).record(listOf(session("present0000000000", 30, 2L), session(null, 12, 3L)))
        assertEquals(listOf("present0000000000" to 30, null to 12), dao.rows.map { it.bookId to it.durationSec })
    }
}
