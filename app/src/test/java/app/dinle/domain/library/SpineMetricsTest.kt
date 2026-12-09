package app.dinle.domain.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpineMetricsTest {
    @Test
    fun `same inputs give the same spine`() {
        assertEquals(SpineMetrics.of("id-1", 123_456L, "Title"), SpineMetrics.of("id-1", 123_456L, "Title"))
        assertEquals(SpineMetrics.of("id-1", 0L, "Title"), SpineMetrics.of("id-1", 0L, "Title"))
    }

    @Test
    fun `sizes always stay in bounds`() {
        val lengths = listOf(0L, 1L, 999L, 20_000L, 300_000L, 2_000_000L, 50_000_000L, Long.MAX_VALUE, -7L)
        for (i in 0 until 500) {
            val s = SpineMetrics.of("book-$i", lengths[i % lengths.size], "T$i")
            assertTrue(s.widthDp in 36f..64f)
            assertTrue(s.heightFactor in 0.84f..1.0f)
        }
    }

    @Test
    fun `longer books are never thinner`() {
        val lengths = listOf(1L, 10_000L, 20_000L, 50_000L, 200_000L, 800_000L, 2_000_000L, 10_000_000L, Long.MAX_VALUE)
        val widths = lengths.map { SpineMetrics.of("x", it, "Book").widthDp }
        for (i in 1 until widths.size) assertTrue(widths[i] >= widths[i - 1])
    }

    @Test
    fun `very long is thickest and very short is thinnest`() {
        assertEquals(64f, SpineMetrics.of("x", 5_000_000L, "Big").widthDp, 1e-4f)
        assertEquals(36f, SpineMetrics.of("x", 1_000L, "Small").widthDp, 1e-4f)
    }

    @Test
    fun `unknown length gives a middling width`() {
        for (i in 0 until 50) {
            val w = SpineMetrics.of("n$i", 0L, "New $i").widthDp
            assertTrue(w in 44f..52f)
        }
    }

    @Test
    fun `touch target is at least 48dp`() {
        assertEquals(48f, SpineMetrics.MIN_TOUCH_DP, 0f)
        val w = SpineMetrics.of("x", 1_000L, "Small").widthDp
        assertTrue(maxOf(w, SpineMetrics.MIN_TOUCH_DP) >= 48f)
    }
}
