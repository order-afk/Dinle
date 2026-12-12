package app.dinle.ui.reader

import app.dinle.data.Settings
import app.dinle.ui.reader.paging.ScrubberGeometry
import app.dinle.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.5.1 §2.2 / §2.4: the plain-thumb brightness slider's geometry and what its touches store. */
class BrightnessSliderTest {
    private val eps = 1e-4f

    @Test
    fun specSizes() {
        assertEquals(2f, BrightnessControls.SLIDER_TRACK_DP, eps)
        assertTrue(BrightnessControls.SLIDER_TOUCH_HEIGHT_DP >= 48f)
        // The plain thumb fits the touch box.
        assertTrue(BrightnessControls.SLIDER_THUMB_DP <= BrightnessControls.SLIDER_TOUCH_HEIGHT_DP)
    }

    @Test
    fun thumbStaysInsideTheSliderAtBothEnds() {
        val width = 300f
        val thumb = BrightnessControls.SLIDER_THUMB_DP
        listOf(false, true).forEach { rtl ->
            listOf(ReaderBrightness.MIN, ReaderBrightness.MAX).forEach { v ->
                val x = ScrubberGeometry.thumbCentreX(BrightnessControls.fractionOf(v), width, thumb, rtl)
                assertTrue("rtl=$rtl v=$v x=$x", x - thumb / 2f >= -eps && x + thumb / 2f <= width + eps)
            }
        }
    }

    @Test
    fun touchInAutoTurnsAutoOffAndStoresTheActiveSlotOnly() {
        val start = Settings(brightnessAuto = true, lightBrightness = 0.7f, darkBrightness = 0.2f)
        val light = BrightnessControls.onSliderTouch(start, Palette.SEPIA, 0.4f)
        assertFalse(light.brightnessAuto)
        assertEquals(0.4f, light.lightBrightness, eps)
        assertEquals(0.2f, light.darkBrightness, eps)
        val dark = BrightnessControls.onSliderTouch(start, Palette.BLACK, 0.05f)
        assertFalse(dark.brightnessAuto)
        assertEquals(0.7f, dark.lightBrightness, eps)
        assertEquals(0.05f, dark.darkBrightness, eps)
        // The sun button shows the manual face once it lands (and, through the hold, before that).
        assertEquals(SunFace.MANUAL, SunIcon.face(dark.brightnessAuto, holdManual = false))
        assertEquals(SunFace.MANUAL, SunIcon.face(start.brightnessAuto, holdManual = true))
    }

    @Test
    fun touchNeverStoresBelowTheFloor() {
        val s = BrightnessControls.onSliderTouch(Settings(brightnessAuto = true), Palette.NIGHT, 0f)
        assertEquals(ReaderBrightness.MIN, s.darkBrightness, eps)
        assertEquals(ReaderBrightness.MIN, BrightnessControls.valueAt(0f), eps)
        assertEquals(ReaderBrightness.MIN, BrightnessControls.valueAt(-3f), eps)
        assertEquals(ReaderBrightness.MIN, BrightnessControls.valueAt(Float.NaN), eps)
        assertEquals(ReaderBrightness.MAX, BrightnessControls.valueAt(2f), eps)
    }

    @Test
    fun sunTapAfterASlideRestoresAutoAndKeepsBothSlots() {
        val manual = BrightnessControls.onSliderTouch(Settings(brightnessAuto = true, darkBrightness = 0.3f), Palette.PAPER, 0.6f)
        val back = SunIcon.onTap(manual)
        assertTrue(back.brightnessAuto)
        assertEquals(0.6f, back.lightBrightness, eps)
        assertEquals(0.3f, back.darkBrightness, eps)
        assertEquals(ReaderBrightness.AUTO, BrightnessControls.windowTarget(true, back, Palette.PAPER), eps)
    }

    @Test
    fun valueAndFractionRoundTrip() {
        listOf(ReaderBrightness.MIN, 0.1f, 0.5f, 0.99f, ReaderBrightness.MAX).forEach { v ->
            assertEquals("value $v", v, BrightnessControls.valueAt(BrightnessControls.fractionOf(v)), eps)
        }
        assertEquals(0f, BrightnessControls.fractionOf(ReaderBrightness.MIN), eps)
        assertEquals(1f, BrightnessControls.fractionOf(ReaderBrightness.MAX), eps)
    }
}
