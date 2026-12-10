package app.dinle.ui.reader.paging

import app.dinle.ui.reader.paging.PagerOverlayLayout.chipsBottomDp
import app.dinle.ui.reader.paging.PagerOverlayLayout.chipsGapDp
import app.dinle.ui.reader.paging.PagerOverlayLayout.scrubberLabelX
import app.dinle.ui.reader.paging.PagerOverlayLayout.scrubberShown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** §13.3: the HORIZONTAL reader's bottom overlays stack without overlapping. */
class PagerOverlayLayoutTest {
    @Test fun scrubberOnlyWithTheChromeAndSomewhereToGo() {
        assertTrue(scrubberShown(chromeVisible = true, pageCount = 158))
        assertTrue(scrubberShown(chromeVisible = true, pageCount = 2))
        // Chrome hidden: not composed at all (no touches, no TalkBack focus; §13.8 case 3).
        assertFalse(scrubberShown(chromeVisible = false, pageCount = 158))
        assertFalse(scrubberShown(chromeVisible = true, pageCount = 1))
    }

    @Test fun chipsRowSitsAboveTheScrubberOrTheIndicator() {
        // Indicator 32 + scrubber 48 + 8 dp of air.
        assertEquals(88, chipsBottomDp(scrubberShown = true))
        assertEquals(40, chipsBottomDp(scrubberShown = false))
        // Above the scrubber's top edge, never on it.
        assertTrue(chipsBottomDp(true) > PagerOverlayLayout.INDICATOR_DP + PagerOverlayLayout.SCRUBBER_DP)
        // Without the scrubber, above the indicator band.
        assertTrue(chipsBottomDp(false) > PagerOverlayLayout.INDICATOR_DP)
    }

    @Test fun chipsAre8dpApartOnlyWhenBothShow() {
        assertEquals(8, chipsGapDp(backShown = true, returnShown = true))
        assertEquals(0, chipsGapDp(backShown = true, returnShown = false))
        assertEquals(0, chipsGapDp(backShown = false, returnShown = true))
        assertEquals(0, chipsGapDp(backShown = false, returnShown = false))
    }

    @Test fun dragLabelIsCentredOverTheThumb() {
        // Slider 300 px wide at x = 50 in a 400 px box, 12 px thumb: the thumb's centre runs 56..344.
        assertEquals(200 - 30, scrubberLabelX(0.5f, 50, 300, 12, 60, 400))
        assertEquals(56 - 30, scrubberLabelX(0f, 50, 300, 12, 60, 400))
        assertEquals(344 - 30, scrubberLabelX(1f, 50, 300, 12, 60, 400))
    }

    @Test fun dragLabelStaysInsideTheBox() {
        // A 120 px label at either end would stick out of the box: it is pushed back in.
        assertEquals(0, scrubberLabelX(0f, 16, 368, 12, 120, 400))
        assertEquals(280, scrubberLabelX(1f, 16, 368, 12, 120, 400))
        // A label wider than the box starts at its edge.
        assertEquals(0, scrubberLabelX(0.5f, 0, 100, 12, 200, 100))
        // NaN and out-of-range fractions are clamped.
        assertEquals(scrubberLabelX(0f, 50, 300, 12, 60, 400), scrubberLabelX(Float.NaN, 50, 300, 12, 60, 400))
        assertEquals(scrubberLabelX(1f, 50, 300, 12, 60, 400), scrubberLabelX(3f, 50, 300, 12, 60, 400))
    }
}
