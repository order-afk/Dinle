package app.dinle.domain.stats

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreakCalculatorTest {
    private val today: LocalDate = LocalDate.of(2026, 6, 15)

    private fun compute(data: Map<LocalDate, Long>, goal: Int = 20, on: LocalDate = today): StreakSummary =
        StreakCalculator.compute(data, on, goal)

    @Test
    fun `no data gives an empty summary`() {
        val s = compute(emptyMap())
        assertEquals(0, s.currentStreakDays)
        assertEquals(0, s.longestStreakDays)
        assertEquals(0L, s.todaySeconds)
        assertFalse(s.todayStreakQualified)
        assertFalse(s.todayGoalMet)
        assertEquals(0f, s.goalProgress, 0f)
    }

    @Test
    fun `59 seconds today does not qualify`() {
        val s = compute(mapOf(today to 59L))
        assertFalse(s.todayStreakQualified)
        assertEquals(0, s.currentStreakDays)
        assertEquals(59L, s.todaySeconds)
    }

    @Test
    fun `60 seconds today qualifies even though the goal is not met`() {
        val s = compute(mapOf(today to 60L), goal = 20)
        assertTrue(s.todayStreakQualified)
        assertEquals(1, s.currentStreakDays)
        assertFalse(s.todayGoalMet)
        assertEquals(60f / 1200f, s.goalProgress, 1e-6f)
    }

    @Test
    fun `goal is met at exactly goal minutes`() {
        val s = compute(mapOf(today to 20 * 60L), goal = 20)
        assertTrue(s.todayGoalMet)
        assertEquals(1f, s.goalProgress, 0f)
        assertFalse(compute(mapOf(today to 20 * 60L - 1), goal = 20).todayGoalMet)
    }

    @Test
    fun `goal progress clamps to one above the goal`() {
        val s = compute(mapOf(today to 10_000L), goal = 20)
        assertEquals(1f, s.goalProgress, 0f)
        assertTrue(s.todayGoalMet)
    }

    @Test
    fun `streak stays alive until today ends`() {
        val s = compute(mapOf(today.minusDays(1) to 120L, today.minusDays(2) to 60L, today to 10L))
        assertFalse(s.todayStreakQualified)
        assertEquals(2, s.currentStreakDays)
    }

    @Test
    fun `a missed day breaks the current streak`() {
        val s = compute(mapOf(today.minusDays(2) to 600L))
        assertEquals(0, s.currentStreakDays)
        assertEquals(1, s.longestStreakDays)
    }

    @Test
    fun `a 59 second day inside a run breaks it`() {
        val s = compute(
            mapOf(
                today to 60L,
                today.minusDays(1) to 60L,
                today.minusDays(2) to 59L,
                today.minusDays(3) to 60L,
                today.minusDays(4) to 60L,
                today.minusDays(5) to 60L,
            ),
        )
        assertEquals(2, s.currentStreakDays)
        assertEquals(3, s.longestStreakDays)
    }

    @Test
    fun `longest picks the longest historical run`() {
        val data = HashMap<LocalDate, Long>()
        val oldStart = LocalDate.of(2026, 3, 1)
        for (i in 0L until 7L) data[oldStart.plusDays(i)] = 300L
        data[today] = 300L
        val s = compute(data)
        assertEquals(1, s.currentStreakDays)
        assertEquals(7, s.longestStreakDays)
    }

    @Test
    fun `longest is never below current`() {
        val cases = listOf(
            emptyMap(),
            mapOf(today to 60L),
            mapOf(today.minusDays(1) to 60L, today.minusDays(2) to 60L),
            mapOf(today to 60L, today.minusDays(1) to 60L, today.minusDays(5) to 60L),
        )
        for (c in cases) {
            val s = compute(c)
            assertTrue(s.longestStreakDays >= s.currentStreakDays)
        }
    }

    @Test
    fun `run across a year boundary is consecutive`() {
        val newYear = LocalDate.of(2027, 1, 1)
        val s = compute(
            mapOf(LocalDate.of(2026, 12, 30) to 60L, LocalDate.of(2026, 12, 31) to 60L, newYear to 60L),
            on = newYear,
        )
        assertEquals(3, s.currentStreakDays)
        assertEquals(3, s.longestStreakDays)
    }

    @Test
    fun `goal is clamped`() {
        assertEquals(5, StreakCalculator.clampGoal(1))
        assertEquals(180, StreakCalculator.clampGoal(999))
        assertEquals(20, StreakCalculator.clampGoal(20))
    }

    @Test
    fun `a goal of one minute behaves like five`() {
        assertFalse(compute(mapOf(today to 299L), goal = 1).todayGoalMet)
        assertTrue(compute(mapOf(today to 300L), goal = 1).todayGoalMet)
        assertEquals(0.5f, compute(mapOf(today to 150L), goal = 1).goalProgress, 1e-6f)
    }
}
