package app.dinle.ui.reader

import android.view.WindowManager
import app.dinle.data.Settings
import app.dinle.ui.theme.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.4 spec §5–§6: the floor, AUTO and the light/dark slots. */
class ReaderBrightnessTest {

    @Test
    fun autoIsTheFrameworkOverrideNone() {
        // A compile-time constant of android.jar, so the stub's value is the platform's.
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, ReaderBrightness.AUTO)
        assertEquals(-1f, ReaderBrightness.AUTO)
    }

    @Test
    fun clampKeepsTheFloorAboveZero() {
        assertEquals(0.01f, ReaderBrightness.MIN)
        assertEquals(1.0f, ReaderBrightness.MAX)
        assertEquals(0.01f, ReaderBrightness.clamp(0f, 0.5f))
        assertEquals(0.01f, ReaderBrightness.clamp(-1f, 0.5f))
        assertEquals(0.01f, ReaderBrightness.clamp(0.01f, 0.5f))
        assertEquals(0.42f, ReaderBrightness.clamp(0.42f, 0.5f))
        assertEquals(1.0f, ReaderBrightness.clamp(1.0f, 0.5f))
        assertEquals(1.0f, ReaderBrightness.clamp(Float.POSITIVE_INFINITY, 0.5f))
        assertEquals(0.01f, ReaderBrightness.clamp(Float.NEGATIVE_INFINITY, 0.5f))
    }

    @Test
    fun nanBecomesTheDefault() {
        assertEquals(0.5f, ReaderBrightness.clamp(Float.NaN, 0.5f))
        assertEquals(0.01f, ReaderBrightness.clamp(Float.NaN, 0f)) // the default itself is clamped
        assertEquals(1.0f, ReaderBrightness.clamp(Float.NaN, Float.NaN))
    }

    @Test
    fun paperAndSepiaAreLightNightAndBlackAreDark() {
        assertTrue(ReaderBrightness.isLight(Palette.PAPER))
        assertTrue(ReaderBrightness.isLight(Palette.SEPIA))
        assertFalse(ReaderBrightness.isLight(Palette.NIGHT))
        assertFalse(ReaderBrightness.isLight(Palette.BLACK))
    }

    @Test
    fun windowValueIsAutoWhenAuto() {
        Palette.entries.forEach { p -> assertEquals(-1f, ReaderBrightness.windowValue(true, p, 0.8f, 0.2f)) }
    }

    @Test
    fun windowValuePicksThePalettesSlot() {
        assertEquals(0.8f, ReaderBrightness.windowValue(false, Palette.PAPER, 0.8f, 0.2f))
        assertEquals(0.8f, ReaderBrightness.windowValue(false, Palette.SEPIA, 0.8f, 0.2f))
        assertEquals(0.2f, ReaderBrightness.windowValue(false, Palette.NIGHT, 0.8f, 0.2f))
        assertEquals(0.2f, ReaderBrightness.windowValue(false, Palette.BLACK, 0.8f, 0.2f))
        assertEquals(0.01f, ReaderBrightness.windowValue(false, Palette.BLACK, 0.8f, 0f))
        assertEquals(0.6f, ReaderBrightness.windowValue(false, Palette.PAPER, Float.NaN, 0.2f))
    }

    @Test
    fun withManualTurnsAutoOffAndWritesOnlyThePalettesSlot() {
        val base = Settings(brightnessAuto = true, lightBrightness = 0.6f, darkBrightness = 0.3f)
        for (p in listOf(Palette.PAPER, Palette.SEPIA)) {
            val s = ReaderBrightness.withManual(base, p, 0.9f)
            assertFalse(s.brightnessAuto)
            assertEquals(0.9f, s.lightBrightness)
            assertEquals(0.3f, s.darkBrightness)
        }
        for (p in listOf(Palette.NIGHT, Palette.BLACK)) {
            val s = ReaderBrightness.withManual(base, p, 0f)
            assertFalse(s.brightnessAuto)
            assertEquals(0.6f, s.lightBrightness)
            assertEquals(0.01f, s.darkBrightness) // never 0
        }
        assertEquals(base.copy(brightnessAuto = false), ReaderBrightness.withManual(base, Palette.PAPER, Float.NaN))
    }
}
