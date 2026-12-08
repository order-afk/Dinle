package app.dinle.playback

import app.dinle.core.model.SegmentRef
import org.junit.Assert.assertEquals
import org.junit.Test

class BoundaryTrackerTest {
    private fun b(frame: Long, seg: Int) = BoundaryTracker.Boundary(frame, 1, SegmentRef(0, seg), seg * 10)

    @Test
    fun reportsEachBoundaryOnceWhenItsFirstFrameIsPlayed() {
        val t = BoundaryTracker()
        t.add(b(0, 0))
        t.add(b(1000, 1))
        t.add(b(2000, 2))
        assertEquals(listOf(0), t.reached(0).map { it.ref.segmentIndex })
        assertEquals(emptyList<Int>(), t.reached(999).map { it.ref.segmentIndex })
        assertEquals(listOf(1, 2), t.reached(2500).map { it.ref.segmentIndex })
        assertEquals(emptyList<Int>(), t.reached(5000).map { it.ref.segmentIndex })
    }

    @Test
    fun timestampIsExtrapolatedWhilePlayingButNeverPastTheHead() {
        val played = BoundaryTracker.playedFrames(
            headFrames = 10_000, baseFrame = 0, timestampFrame = 4_000, timestampNanos = 1_000_000_000L,
            flushNanos = 0, nowNanos = 1_100_000_000L, sampleRate = 10_000, playing = true,
        )
        assertEquals(5_000, played) // 4000 + 100 ms × 10 kHz

        val clamped = BoundaryTracker.playedFrames(
            headFrames = 4_500, baseFrame = 0, timestampFrame = 4_000, timestampNanos = 1_000_000_000L,
            flushNanos = 0, nowNanos = 1_100_000_000L, sampleRate = 10_000, playing = true,
        )
        assertEquals(4_500, clamped)
    }

    @Test
    fun pausedTimestampIsNotExtrapolated() {
        val played = BoundaryTracker.playedFrames(
            headFrames = 10_000, baseFrame = 0, timestampFrame = 4_000, timestampNanos = 1_000_000_000L,
            flushNanos = 0, nowNanos = 2_000_000_000L, sampleRate = 10_000, playing = false,
        )
        assertEquals(4_000, played)
    }

    @Test
    fun aTimestampFromBeforeTheFlushIsIgnoredAndCountsAreRebased() {
        val played = BoundaryTracker.playedFrames(
            headFrames = 52_000, baseFrame = 50_000, timestampFrame = 49_000, timestampNanos = 5L,
            flushNanos = 10L, nowNanos = 20L, sampleRate = 10_000, playing = true,
        )
        assertEquals(2_000, played) // head minus the base taken at the flush
    }

    @Test
    fun gapsFollowThePolicyAndThePauseScale() {
        assertEquals(180, GapPolicy.gapMs(endsBlock = false, isHeading = false, pauseScale = 1f))
        assertEquals(450, GapPolicy.gapMs(endsBlock = true, isHeading = false, pauseScale = 1f))
        assertEquals(700, GapPolicy.gapMs(endsBlock = true, isHeading = true, pauseScale = 1f))
        assertEquals(900, GapPolicy.gapMs(endsBlock = true, isHeading = false, pauseScale = 2f))
        assertEquals(90, GapPolicy.gapMs(endsBlock = false, isHeading = false, pauseScale = 0.1f))
    }
}
