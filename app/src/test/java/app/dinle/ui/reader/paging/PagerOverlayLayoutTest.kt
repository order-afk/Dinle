package app.dinle.ui.reader.paging

import app.dinle.ui.reader.paging.PagerOverlayLayout.scrubberLabelX
import app.dinle.ui.reader.paging.PagerOverlayLayout.scrubberShown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** §14.3: the HORIZONTAL reader's bottom band, its compact row and the chips never overlap. */
class PagerOverlayLayoutTest {
    @Test fun scrubberOnlyWithTheChromeAndSomewhereToGo() {
        assertTrue(scrubberShown(chromeVisible = true, pageCount = 158))
        assertTrue(scrubberShown(chromeVisible = true, pageCount = 2))
        // Chrome hidden: not composed at all (no touches, no TalkBack focus; §14.6 case 5).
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

    @Test fun rowTouchHeightIs48dpAndOverhangsTheBandBy8dpAtMost() {
        // §14.3: the 48 dp touch height may overhang the 40 dp band upward by up to 8 dp.
        assertEquals(48, PagerOverlayLayout.ROW_TOUCH_DP)
        assertEquals(PagerOverlayLayout.ROW_TOUCH_DP - PagerOverlayLayout.BAND_DP, PagerOverlayLayout.ROW_OVERHANG_DP)
        assertTrue(PagerOverlayLayout.ROW_OVERHANG_DP in 0..8)
    }

    @Test fun rowNeverReachesTheChipsRow() {
        // The row is bottom-aligned in the band: its top is ROW_TOUCH_DP above the page area's bottom, at or below
        // the chips row's bottom edge, so the two never overlap.
        assertTrue(PagerOverlayLayout.ROW_TOUCH_DP <= PagerOverlayLayout.CHIPS_BOTTOM_DP)
        assertTrue(PagerOverlayLayout.BAND_DP + PagerOverlayLayout.ROW_OVERHANG_DP <= PagerOverlayLayout.CHIPS_BOTTOM_DP)
    }

    @Test fun noStackingAboveTheBand() {
        // rc2 stacked a 48 dp scrubber over a 32 dp indicator and moved the chips to 88 dp with the chrome. Now the
        // scrubber lives in the band's row, so the whole stack is the band, its overhang and the chips right above.
        assertTrue(PagerOverlayLayout.CHIPS_BOTTOM_DP < 88)
        assertEquals(PagerOverlayLayout.ROW_TOUCH_DP, PagerOverlayLayout.CHIPS_BOTTOM_DP)
    }

    @Test fun dragLabelIsCentredOverTheThumb() {
        // Slider 300 px wide at x = 50 in a 400 px window, 10 px thumb: the thumb's centre runs 55..345.
        assertEquals(200 - 30, scrubberLabelX(0.5f, 50, 300, 10, 60, 400))
        assertEquals(55 - 30, scrubberLabelX(0f, 50, 300, 10, 60, 400))
        assertEquals(345 - 30, scrubberLabelX(1f, 50, 300, 10, 60, 400))
    }

    @Test fun dragLabelStaysOnScreenWhenTheSliderIsInsetInTheRow() {
        // A 1080 px window and a 26 px thumb. After a `‹ X` link the slider starts at 180 px: a 200 px bubble at the
        // start is centred on the thumb. Near the window's edges it is pushed back on screen.
        assertEquals(180 + 13 - 100, scrubberLabelX(0f, 180, 680, 26, 200, 1080))
        assertEquals(0, scrubberLabelX(0f, 20, 680, 26, 200, 1080))
        assertEquals(1080 - 200, scrubberLabelX(1f, 380, 680, 26, 200, 1080))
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
