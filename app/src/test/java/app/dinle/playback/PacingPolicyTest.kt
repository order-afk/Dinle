package app.dinle.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PacingPolicyTest {
    private val high = 60_000L

    @Test
    fun inactiveNeverRests() = assertEquals(0, PacingPolicy.restMs(false, 1_900, 40_000, high))

    @Test
    fun noRestBelowThirtySecondsBuffered() = assertEquals(0, PacingPolicy.restMs(true, 1_900, 29_999, high))

    @Test
    fun noRestAtOrAboveTheHighWatermark() = assertEquals(0, PacingPolicy.restMs(true, 1_900, high, high))

    @Test
    fun halfDutyRestsAsLongAsTheSegmentTook() = assertEquals(1_900, PacingPolicy.restMs(true, 1_900, 30_000, high))

    @Test
    fun aRestIsCappedAtFiveSeconds() = assertEquals(5_000, PacingPolicy.restMs(true, 8_000, 40_000, high))

    @Test
    fun noSynthesisTimeNoRest() = assertEquals(0, PacingPolicy.restMs(true, 0, 40_000, high))
}
