package app.dinle.ui.reader.paging

import app.dinle.ui.reader.paging.PagerOverlayLayout.scrubberLabelX
import app.dinle.ui.reader.paging.PagerOverlayLayout.scrubberShown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** §14.3: the HORIZONTAL reader's bottom band and overlays never overlap. */
class PagerOverlayLayoutTest {
    @Test fun scrubberOnlyWithTheChromeAndSomewhereToGo() {
        assertTrue(scrubberShown(chromeVisible = true, pageCount = 158))
        assertTrue(scrubberShown(chromeVisible = true, pageCount = 2))
        // Chrome hidden: not composed at all (no touches, no TalkBack focus; §13.8 case 3).
        assertFalse(scrubberShown(chromeVisible = false, pageCount = 158))
        assertFalse(scrubberShown(chromeVisible = true, pageCount = 1))
    }

    @Test fun theBandIs40dp() {
        // §14.3: up from rc2's 32 dp indicator band.
        assertEquals(40, PagerOverlayLayout.BAND_DP)
    }

    @Test fun chipsRowSits8dpAboveTheBandInBothChromeStates() {
        // §14.3: 48 dp from the bottom of the page area; one constant, so a chrome toggle never moves the chip.
        assertEquals(48, PagerOverlayLayout.CHIPS_BOTTOM_DP)
        assertEquals(PagerOverlayLayout.BAND_DP + PagerOverlayLayout.GAP_DP, PagerOverlayLayout.CHIPS_BOTTOM_DP)
    }

    @Test fun scrubberOverhangStaysBelowTheChipsRow() {
        // The 48 dp touch height overhangs the 40 dp band by at most 8 dp, so it never reaches the chips row.
        val overhang = PagerOverlayLayout.SCRUBBER_DP - PagerOverlayLayout.BAND_DP
        assertTrue(overhang in 0..8)
        assertTrue(PagerOverlayLayout.BAND_DP + overhang <= PagerOverlayLayout.CHIPS_BOTTOM_DP)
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
