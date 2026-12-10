package app.dinle.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchHighlightTest {
    @Test
    fun aValidSpanIsKept() {
        assertEquals(2 until 6, snippetMatchRange(snippetLength = 10, matchStart = 2, matchLength = 4))
        assertEquals(0 until 10, snippetMatchRange(10, 0, 10))
    }

    @Test
    fun aSpanRunningPastTheEndIsCut() {
        assertEquals(7 until 10, snippetMatchRange(10, 7, 8))
    }

    @Test
    fun aNegativeStartIsClampedToZero() {
        assertEquals(0 until 3, snippetMatchRange(10, -2, 5))
    }

    @Test
    fun nothingLeftGivesNoSpan() {
        assertNull(snippetMatchRange(10, 10, 3))
        assertNull(snippetMatchRange(10, 12, 3))
        assertNull(snippetMatchRange(10, 3, 0))
        assertNull(snippetMatchRange(0, 0, 3))
        assertNull(snippetMatchRange(10, -5, 2))
    }

    @Test
    fun aHugeLengthDoesNotOverflow() {
        assertEquals(5 until 10, snippetMatchRange(10, 5, Int.MAX_VALUE))
    }
}
