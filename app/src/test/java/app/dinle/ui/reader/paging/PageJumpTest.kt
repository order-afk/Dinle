package app.dinle.ui.reader.paging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageJumpTest {
    @Test
    fun scrubberRoundTripsEveryPage() {
        for (count in listOf(1, 2, 3, 158)) {
            for (page in 0 until count) {
                assertEquals("page $page of $count", page, scrubberPage(scrubberFraction(page, count), count))
            }
        }
    }

    @Test
    fun scrubberEndsMapToFirstAndLastPage() {
        assertEquals(0, scrubberPage(0f, 158))
        assertEquals(157, scrubberPage(1f, 158))
        assertEquals(0f, scrubberFraction(0, 158))
        assertEquals(1f, scrubberFraction(157, 158))
    }

    @Test
    fun scrubberRoundsToTheNearestPage() {
        // 3 pages: 0 → 0f, 1 → 0.5f, 2 → 1f.
        assertEquals(0, scrubberPage(0.24f, 3))
        assertEquals(1, scrubberPage(0.26f, 3))
        assertEquals(1, scrubberPage(0.74f, 3))
        assertEquals(2, scrubberPage(0.76f, 3))
    }

    @Test
    fun scrubberClampsOutOfRangeInput() {
        assertEquals(0, scrubberPage(-0.5f, 158))
        assertEquals(157, scrubberPage(1.5f, 158))
        assertEquals(0, scrubberPage(Float.NaN, 158))
        assertEquals(0f, scrubberFraction(-3, 158))
        assertEquals(1f, scrubberFraction(400, 158))
    }

    @Test
    fun singleOrNoPageSitsAtTheStart() {
        assertEquals(0, scrubberPage(0.8f, 1))
        assertEquals(0, scrubberPage(0.8f, 0))
        assertEquals(0f, scrubberFraction(0, 1))
        assertEquals(0f, scrubberFraction(5, 0))
    }

    @Test
    fun parseAcceptsOneBasedDigitsInRange() {
        assertEquals(11, parseGoToPage(" 12 ", 158))
        assertEquals(0, parseGoToPage("1", 158))
        assertEquals(157, parseGoToPage("158", 158))
        assertEquals(6, parseGoToPage("007", 158))
    }

    @Test
    fun parseRejectsEmptyAndOutOfRange() {
        assertNull(parseGoToPage("", 158))
        assertNull(parseGoToPage("   ", 158))
        assertNull(parseGoToPage("0", 158))
        assertNull(parseGoToPage("159", 158))
        assertNull(parseGoToPage("1", 0))
    }

    @Test
    fun parseRejectsAnythingButAsciiDigits() {
        assertNull(parseGoToPage("-3", 158))
        assertNull(parseGoToPage("+3", 158))
        assertNull(parseGoToPage("1e2", 158))
        assertNull(parseGoToPage("1 2", 158))
        assertNull(parseGoToPage("12.0", 158))
        assertNull(parseGoToPage("١٢", 158)) // Arabic-Indic 12
        assertNull(parseGoToPage("１２", 158)) // full-width 12
    }

    @Test
    fun parseRejectsOverflow() {
        assertNull(parseGoToPage("99999999999999999999", Int.MAX_VALUE))
        assertNull(parseGoToPage("2147483648", Int.MAX_VALUE))
        assertEquals(Int.MAX_VALUE - 1, parseGoToPage("2147483647", Int.MAX_VALUE))
    }

    @Test
    fun aOnePageJumpHasNoChip() {
        assertNull(PageJumpHistory.recordJump(from = 10, to = 11, nowMs = 0L))
        assertNull(PageJumpHistory.recordJump(from = 10, to = 9, nowMs = 0L))
        assertNull(PageJumpHistory.recordJump(from = 10, to = 10, nowMs = 0L))
    }

    @Test
    fun aJumpOfTwoPagesEitherWayHasAChip() {
        val forward = requireNotNull(PageJumpHistory.recordJump(from = 10, to = 12, nowMs = 100L))
        assertEquals(PageJumpHistory(10, 12, 100L), forward)
        assertEquals(10, forward.back())
        val backward = requireNotNull(PageJumpHistory.recordJump(from = 84, to = 3, nowMs = 0L))
        assertEquals(84, backward.back())
    }

    @Test
    fun chipShowsForFiveSecondsExactly() {
        val jump = PageJumpHistory(fromPage = 3, toPage = 84, atMs = 1_000L)
        assertTrue(jump.isVisible(1_000L))
        assertEquals(5_000L, jump.remainingMs(1_000L))
        assertTrue(jump.isVisible(5_999L)) // 4 999 ms old
        assertEquals(1L, jump.remainingMs(5_999L))
        assertFalse(jump.isVisible(6_000L)) // 5 000 ms old
        assertEquals(0L, jump.remainingMs(6_000L))
    }

    @Test
    fun aClockBeforeTheJumpHidesTheChip() {
        val jump = PageJumpHistory(fromPage = 3, toPage = 84, atMs = 1_000L)
        assertFalse(jump.isVisible(999L))
        assertEquals(0L, jump.remainingMs(999L))
    }

    @Test
    fun aShortJumpBuiltDirectlyIsNeverVisible() {
        val jump = PageJumpHistory(fromPage = 3, toPage = 4, atMs = 0L)
        assertFalse(jump.isVisible(0L))
        assertEquals(0L, jump.remainingMs(0L))
    }
}
