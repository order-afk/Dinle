package app.dinle.ui.reader

import app.dinle.data.Settings
import app.dinle.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.4 spec §5 and edge case 3: what the strip shows, what the window gets, and the floor that is never 0. */
class BrightnessControlsTest {
    private val manual = Settings(brightnessAuto = false, lightBrightness = 0.7f, darkBrightness = 0.2f)

    @Test
    fun sliderRangeStartsAtTheFloorNotZero() {
        assertEquals(ReaderBrightness.MIN, BrightnessControls.SLIDER_RANGE.start)
        assertEquals(ReaderBrightness.MAX, BrightnessControls.SLIDER_RANGE.endInclusive)
        assertTrue(BrightnessControls.SLIDER_RANGE.start > 0f)
    }

    @Test
    fun sliderShowsThePaletteSlot() {
        assertEquals(0.7f, BrightnessControls.sliderValue(manual, Palette.PAPER))
        assertEquals(0.7f, BrightnessControls.sliderValue(manual, Palette.SEPIA))
        assertEquals(0.2f, BrightnessControls.sliderValue(manual, Palette.NIGHT))
        assertEquals(0.2f, BrightnessControls.sliderValue(manual, Palette.BLACK))
    }

    @Test
    fun sliderShowsTheSlotWhileAutoIsOn() {
        val auto = manual.copy(brightnessAuto = true)
        assertEquals(0.7f, BrightnessControls.sliderValue(auto, Palette.PAPER))
        assertEquals(0.2f, BrightnessControls.sliderValue(auto, Palette.NIGHT))
    }

    @Test
    fun sliderValueIsClampedAndNanFallsBack() {
        val broken = Settings(lightBrightness = Float.NaN, darkBrightness = 0f)
        assertEquals(Settings.DEFAULT_LIGHT_BRIGHTNESS, BrightnessControls.sliderValue(broken, Palette.PAPER))
        assertEquals(ReaderBrightness.MIN, BrightnessControls.sliderValue(broken, Palette.NIGHT))
    }

    @Test
    fun stoppedScreenAlwaysFollowsTheSystem() {
        Palette.entries.forEach { p ->
            assertEquals(ReaderBrightness.AUTO, BrightnessControls.windowTarget(false, manual, p))
        }
    }

    @Test
    fun startedScreenUsesTheSetting() {
        assertEquals(0.7f, BrightnessControls.windowTarget(true, manual, Palette.PAPER))
        assertEquals(0.2f, BrightnessControls.windowTarget(true, manual, Palette.BLACK))
        assertEquals(ReaderBrightness.AUTO, BrightnessControls.windowTarget(true, manual.copy(brightnessAuto = true), Palette.PAPER))
    }

    @Test
    fun switchingThemeKindSwapsTheWindowValue() {
        val light = BrightnessControls.windowTarget(true, manual, Palette.SEPIA)
        val dark = BrightnessControls.windowTarget(true, manual, Palette.NIGHT)
        assertEquals(0.7f, light)
        assertEquals(0.2f, dark)
    }

    @Test
    fun autoToggleFlipsOnlyTheFlag() {
        val off = BrightnessControls.withAutoToggled(Settings())
        assertFalse(off.brightnessAuto)
        assertEquals(Settings().copy(brightnessAuto = false), off)
        assertTrue(BrightnessControls.withAutoToggled(off).brightnessAuto)
    }

    @Test
    fun aDragToZeroStoresTheFloorAndTurnsAutoOff() {
        val dragged = ReaderBrightness.withManual(Settings(), Palette.PAPER, 0f)
        assertFalse(dragged.brightnessAuto)
        assertEquals(ReaderBrightness.MIN, dragged.lightBrightness)
        assertEquals(ReaderBrightness.MIN, BrightnessControls.windowTarget(true, dragged, Palette.PAPER))
        assertTrue(BrightnessControls.windowTarget(true, dragged, Palette.PAPER) > 0f)
    }

    @Test
    fun percentNeverReadsZero() {
        assertEquals(1, BrightnessControls.percent(0f))
        assertEquals(1, BrightnessControls.percent(ReaderBrightness.MIN))
        assertEquals(60, BrightnessControls.percent(0.6f))
        assertEquals(100, BrightnessControls.percent(1f))
        assertEquals(100, BrightnessControls.percent(Float.NaN))
    }
}
