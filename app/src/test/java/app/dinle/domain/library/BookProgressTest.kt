package app.dinle.domain.library

import org.junit.Assert.assertEquals
import org.junit.Test

class BookProgressTest {
    @Test
    fun `finished book short of the end shows complete`() {
        for (raw in listOf(99, 92, 0)) {
            val percent = BookProgress.displayPercent(raw, ShelfStatus.FINISHED)
            assertEquals(100, percent)
            assertEquals(1.0f, BookProgress.fraction(percent), 0f)
        }
    }

    @Test
    fun `reading book keeps its real progress`() {
        val percent = BookProgress.displayPercent(99, ShelfStatus.READING)
        assertEquals(99, percent)
        assertEquals(0.99f, BookProgress.fraction(percent), 1e-6f)
    }

    @Test
    fun `moving a finished book back to reading falls back to the saved progress`() {
        assertEquals(100, BookProgress.displayPercent(92, ShelfStatus.FINISHED))
        assertEquals(92, BookProgress.displayPercent(92, ShelfStatus.READING))
    }

    @Test
    fun `unread and out of range values are clamped`() {
        assertEquals(0, BookProgress.displayPercent(0, ShelfStatus.UNREAD))
        assertEquals(100, BookProgress.displayPercent(140, ShelfStatus.READING))
        assertEquals(0, BookProgress.displayPercent(-5, ShelfStatus.READING))
        assertEquals(0f, BookProgress.fraction(-5), 0f)
    }
}
