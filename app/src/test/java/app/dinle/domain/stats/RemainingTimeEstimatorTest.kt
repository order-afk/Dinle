package app.dinle.domain.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemainingTimeEstimatorTest {
    private val e = RemainingTimeEstimator

    @Test
    fun `unknown book length gives null`() {
        assertNull(e.estimate(0L, 0L, 100L, 1f))
    }

    @Test
    fun `900 chars at 1x is one minute`() {
        assertEquals(1, e.minutes(900L, 1f))
    }

    @Test
    fun `rounds up`() {
        assertEquals(2, e.minutes(901L, 1f))
        assertEquals(1, e.minutes(1L, 1f))
    }

    @Test
    fun `nothing left is zero`() {
        assertEquals(0, e.minutes(0L, 1f))
        assertEquals(0, e.minutes(-5L, 1f))
    }

    @Test
    fun `speed 2 halves the time`() {
        assertEquals(1, e.minutes(1800L, 2f))
        assertEquals(2, e.minutes(1800L, 1f))
    }

    @Test
    fun `speed is clamped`() {
        assertEquals(e.minutes(9000L, 2.5f), e.minutes(9000L, 5f))
        assertEquals(4, e.minutes(9000L, 5f))
        assertEquals(e.minutes(9000L, 0.5f), e.minutes(9000L, 0.1f))
        assertEquals(20, e.minutes(9000L, 0.1f))
    }

    @Test
    fun `estimate with unknown chapter`() {
        assertEquals(RemainingTime(null, 2), e.estimate(2700L, 900L, null, 1f))
    }

    @Test
    fun `estimate with chapter`() {
        assertEquals(RemainingTime(1, 2), e.estimate(2700L, 900L, 450L, 1f))
    }

    @Test
    fun `chapter left is clamped to book left`() {
        assertEquals(RemainingTime(2, 2), e.estimate(2700L, 900L, 99_999L, 1f))
    }

    @Test
    fun `chars read beyond the book gives zero`() {
        assertEquals(RemainingTime(0, 0), e.estimate(1000L, 5000L, 100L, 1f))
    }
}
