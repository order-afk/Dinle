package app.dinle.domain.stats

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionAccumulatorTest {
    private val zone: ZoneId = ZoneId.of("Europe/Istanbul")
    private val listenA = SessionKey("a", SessionMode.LISTEN, "tr")
    private val listenB = SessionKey("b", SessionMode.LISTEN, "en")
    private val readA = SessionKey("a", SessionMode.READ, "tr")
    private val day: LocalDate = LocalDate.of(2026, 3, 10)
    private val t0: Long = ms(LocalDateTime.of(2026, 3, 10, 12, 0, 0))

    private fun ms(t: LocalDateTime): Long = t.atZone(zone).toInstant().toEpochMilli()
    private fun acc(): SessionAccumulator = SessionAccumulator(zone)
    private fun total(rows: List<PendingSession>): Int = rows.sumOf { it.durationSec }

    @Test
    fun `listen 90 seconds then stop gives one row`() {
        val a = acc()
        a.start(listenA, t0)
        a.stop(t0 + 90_000)
        assertNull(a.activeKey)
        assertEquals(listOf(PendingSession(listenA, day, t0, 90)), a.drain())
    }

    @Test
    fun `draining twice does not duplicate`() {
        val a = acc()
        a.start(listenA, t0)
        a.stop(t0 + 10_000)
        assertEquals(1, a.drain().size)
        assertTrue(a.drain().isEmpty())
    }

    @Test
    fun `sub-second remainders carry over`() {
        val a = acc()
        a.start(listenA, t0)
        a.tick(t0 + 1_500)
        val first = a.drain()
        assertEquals(1, total(first))
        a.tick(t0 + 3_000)
        val second = a.drain()
        assertEquals(2, total(second))
        assertEquals(t0, second.single().startedAtEpochMs)
        assertEquals(3, total(first) + total(second))
    }

    @Test
    fun `time is split at local midnight`() {
        val a = acc()
        val start = ms(LocalDateTime.of(2026, 3, 10, 23, 59, 30))
        a.start(listenA, start)
        a.stop(ms(LocalDateTime.of(2026, 3, 11, 0, 0, 45)))
        val rows = a.drain()
        assertEquals(2, rows.size)
        assertEquals(PendingSession(listenA, day, start, 30), rows[0])
        assertEquals(
            PendingSession(listenA, LocalDate.of(2026, 3, 11), ms(LocalDateTime.of(2026, 3, 11, 0, 0)), 45),
            rows[1],
        )
    }

    @Test
    fun `read without interaction counts only the idle cap`() {
        val a = acc()
        a.start(readA, t0)
        a.tick(t0 + 5 * 60_000)
        assertEquals(60, total(a.drain()))
    }

    @Test
    fun `interaction resets the idle window`() {
        val a = acc()
        a.start(readA, t0)
        a.interaction(t0 + 50_000)
        a.tick(t0 + 150_000)
        assertEquals(110, total(a.drain()))
    }

    @Test
    fun `idle time is dropped not deferred`() {
        val a = acc()
        a.start(readA, t0)
        a.tick(t0 + 300_000) // 60 s counted, 240 s idle dropped
        a.interaction(t0 + 400_000)
        a.tick(t0 + 430_000) // 30 s from the interaction
        assertEquals(90, total(a.drain()))
    }

    @Test
    fun `starting another key closes the first`() {
        val a = acc()
        a.start(listenA, t0)
        a.start(listenB, t0 + 30_000)
        assertEquals(listenB, a.activeKey)
        a.stop(t0 + 50_000)
        val rows = a.drain()
        assertEquals(2, rows.size)
        assertEquals(PendingSession(listenA, day, t0, 30), rows[0])
        assertEquals(PendingSession(listenB, day, t0 + 30_000, 20), rows[1])
    }

    @Test
    fun `starting the same key again keeps counting`() {
        val a = acc()
        a.start(listenA, t0)
        a.start(listenA, t0 + 10_000)
        a.stop(t0 + 20_000)
        assertEquals(listOf(PendingSession(listenA, day, t0, 20)), a.drain())
    }

    @Test
    fun `a long gap is capped at maxGap`() {
        val a = acc()
        a.start(listenA, t0)
        a.tick(t0 + 2 * 60 * 60_000L)
        assertEquals(300, total(a.drain()))
    }

    @Test
    fun `clock going backwards counts nothing`() {
        val a = acc()
        a.start(listenA, t0)
        a.tick(t0 - 60_000)
        assertTrue(a.drain().isEmpty())
        a.stop(t0 - 60_000)
        assertTrue(a.drain().isEmpty())
    }

    @Test
    fun `stop with nothing active is a no-op`() {
        val a = acc()
        a.stop(t0)
        a.tick(t0 + 1_000)
        a.interaction(t0 + 2_000)
        assertNull(a.activeKey)
        assertTrue(a.drain().isEmpty())
    }

    @Test
    fun `no row has zero duration`() {
        val a = acc()
        a.start(listenA, t0)
        a.tick(t0 + 999)
        assertTrue(a.drain().isEmpty())
        a.start(listenB, t0 + 1_500)
        a.stop(t0 + 3_700)
        val rows = a.drain()
        assertTrue(rows.all { it.durationSec > 0 })
        assertEquals(listOf(1, 2), rows.map { it.durationSec })
    }
}
