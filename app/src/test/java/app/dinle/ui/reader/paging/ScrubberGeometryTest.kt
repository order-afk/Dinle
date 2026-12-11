package app.dinle.ui.reader.paging

import app.dinle.ui.reader.paging.ScrubberGeometry.activeSpan
import app.dinle.ui.reader.paging.ScrubberGeometry.centreY
import app.dinle.ui.reader.paging.ScrubberGeometry.fractionAt
import app.dinle.ui.reader.paging.ScrubberGeometry.thumbCentreX
import app.dinle.ui.reader.paging.ScrubberGeometry.trackSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.4.0 polish: the compact scrubber's track and thumb share one centre line and one horizontal travel. */
class ScrubberGeometryTest {
    // 48 dp touch height, a 300 dp scrubber and a 10 dp thumb at 2.75x: the real numbers on a 440 dpi phone.
    private val height = 132f
    private val width = 825f
    private val thumb = 27.5f
    private val eps = 0.001f

    @Test fun trackAndThumbShareTheBoxCentreLine() {
        // One canvas draws both at this y: the thumb's centre is on the track line, in any box height.
        assertEquals(66f, centreY(height), eps)
        assertEquals(24f, centreY(48f), eps)
        assertEquals(height - centreY(height), centreY(height), eps)
    }

    @Test fun thumbStaysInsideTheBoxAtBothEnds() {
        assertEquals(thumb / 2, thumbCentreX(0f, width, thumb, rtl = false), eps)
        assertEquals(width - thumb / 2, thumbCentreX(1f, width, thumb, rtl = false), eps)
        assertEquals(width / 2, thumbCentreX(0.5f, width, thumb, rtl = false), eps)
    }

    @Test fun trackEndsWhereTheThumbTravelEnds() {
        val (start, end) = trackSpan(width, thumb)
        assertEquals(thumbCentreX(0f, width, thumb, rtl = false), start, eps)
        assertEquals(thumbCentreX(1f, width, thumb, rtl = false), end, eps)
    }

    @Test fun rightToLeftMirrorsThumbAndReadPart() {
        assertEquals(width - thumb / 2, thumbCentreX(0f, width, thumb, rtl = true), eps)
        val (from, to) = activeSpan(0.25f, width, thumb, rtl = true)
        assertEquals(thumbCentreX(0.25f, width, thumb, rtl = true), from, eps)
        assertEquals(width - thumb / 2, to, eps)
        val (ltrFrom, ltrTo) = activeSpan(0.25f, width, thumb, rtl = false)
        assertEquals(thumb / 2, ltrFrom, eps)
        assertEquals(thumbCentreX(0.25f, width, thumb, rtl = false), ltrTo, eps)
    }

    @Test fun touchIsTheInverseOfTheThumbPosition() {
        for (rtl in listOf(false, true)) {
            for (f in listOf(0f, 0.1f, 0.5f, 0.77f, 1f)) {
                assertEquals(f, fractionAt(thumbCentreX(f, width, thumb, rtl), width, thumb, rtl), eps)
            }
            // Touches in the half-thumb margins clamp to the ends.
            assertEquals(if (rtl) 1f else 0f, fractionAt(0f, width, thumb, rtl), eps)
            assertEquals(if (rtl) 0f else 1f, fractionAt(width, width, thumb, rtl), eps)
        }
    }

    @Test fun dragBubbleCentresOverTheDrawnThumb() {
        // scrubberLabelX with a zero-width label gives the thumb centre the bubble is placed over.
        for (f in listOf(0f, 0.3f, 1f)) {
            val bubble = PagerOverlayLayout.scrubberLabelX(f, 0, width.toInt(), thumb.toInt(), 0, 10_000)
            assertEquals(thumbCentreX(f, width.toInt().toFloat(), thumb.toInt().toFloat(), rtl = false), bubble.toFloat(), 1f)
        }
    }

    @Test fun degenerateInputsStayOnTheTrack() {
        assertEquals(thumb / 2, thumbCentreX(Float.NaN, width, thumb, rtl = false), eps)
        assertEquals(width - thumb / 2, thumbCentreX(3f, width, thumb, rtl = false), eps)
        // A box narrower than the thumb: no travel, the thumb sits in the middle, every touch is the start.
        val (start, end) = trackSpan(10f, thumb)
        assertEquals(5f, start, eps)
        assertEquals(5f, end, eps)
        assertEquals(0f, fractionAt(7f, 10f, thumb, rtl = false), eps)
        assertTrue(thumbCentreX(1f, 10f, thumb, rtl = false) in 0f..10f)
    }
}
