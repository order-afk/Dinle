package app.dinle.ui.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.dinle.data.Settings
import app.dinle.ui.theme.Palette
import app.dinle.ui.theme.colorSchemeFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class SunThumbTest {
    private val eps = 1e-4f

    @Test
    fun autoShowsTheAutoFaceOnlyWithoutATouch() {
        assertEquals(SunFace.AUTO, SunThumb.face(auto = true, touching = false))
        // §2.4: the touch flips the face on the same frame, before the stored auto = false comes back.
        assertEquals(SunFace.MANUAL, SunThumb.face(auto = true, touching = true))
        assertEquals(SunFace.MANUAL, SunThumb.face(auto = false, touching = false))
        assertEquals(SunFace.MANUAL, SunThumb.face(auto = false, touching = true))
    }

    @Test
    fun touchTurnsAutoOffAndStoresTheActiveSlotOnly() {
        val start = Settings(brightnessAuto = true, lightBrightness = 0.7f, darkBrightness = 0.2f)
        val light = SunThumb.onTouch(start, Palette.SEPIA, 0.4f)
        assertFalse(light.brightnessAuto)
        assertEquals(0.4f, light.lightBrightness, eps)
        assertEquals(0.2f, light.darkBrightness, eps)
        val dark = SunThumb.onTouch(start, Palette.BLACK, 0.05f)
        assertFalse(dark.brightnessAuto)
        assertEquals(0.7f, dark.lightBrightness, eps)
        assertEquals(0.05f, dark.darkBrightness, eps)
    }

    @Test
    fun touchNeverStoresBelowTheFloor() {
        val s = SunThumb.onTouch(Settings(brightnessAuto = true), Palette.NIGHT, 0f)
        assertEquals(ReaderBrightness.MIN, s.darkBrightness, eps)
        assertEquals(ReaderBrightness.MIN, SunThumb.valueAt(0f), eps)
        assertEquals(ReaderBrightness.MIN, SunThumb.valueAt(-3f), eps)
        assertEquals(ReaderBrightness.MIN, SunThumb.valueAt(Float.NaN), eps)
        assertEquals(ReaderBrightness.MAX, SunThumb.valueAt(2f), eps)
    }

    @Test
    fun autoToggleAfterATouchRestoresAutoAndKeepsBothSlots() {
        val manual = SunThumb.onTouch(Settings(brightnessAuto = true, darkBrightness = 0.3f), Palette.PAPER, 0.6f)
        val back = BrightnessControls.withAutoToggled(manual)
        assertTrue(back.brightnessAuto)
        assertEquals(0.6f, back.lightBrightness, eps)
        assertEquals(0.3f, back.darkBrightness, eps)
        assertEquals(ReaderBrightness.AUTO, BrightnessControls.windowTarget(true, back, Palette.PAPER), eps)
    }

    @Test
    fun accessibilityStepFollowsTheTouchRule() {
        val s = SunThumb.onAccessibilityStep(Settings(brightnessAuto = true), Palette.PAPER, 0.55f)
        assertFalse(s.brightnessAuto)
        assertEquals(0.55f, s.lightBrightness, eps)
    }

    @Test
    fun valueAndFractionRoundTrip() {
        listOf(ReaderBrightness.MIN, 0.1f, 0.5f, 0.99f, ReaderBrightness.MAX).forEach { v ->
            assertEquals("value $v", v, SunThumb.valueAt(SunThumb.fractionOf(v)), eps)
        }
        assertEquals(0f, SunThumb.fractionOf(ReaderBrightness.MIN), eps)
        assertEquals(1f, SunThumb.fractionOf(ReaderBrightness.MAX), eps)
    }

    @Test
    fun eightRaysEvery45DegreesStartingOutsideTheCore() {
        assertEquals(8, SunThumb.RAY_COUNT)
        repeat(SunThumb.RAY_COUNT) { i ->
            val r = SunThumb.ray(i)
            val start = hypot(r.x0, r.y0)
            val end = hypot(r.x1, r.y1)
            assertEquals("ray $i start", 6.5f + 1.5f, start, eps)
            assertEquals("ray $i length", 2.5f, end - start, eps)
            val angle = (Math.toDegrees(atan2(r.y0.toDouble(), r.x0.toDouble())) + 360.0) % 360.0
            assertEquals("ray $i angle", i * 45.0, angle, 1e-3)
        }
    }

    @Test
    fun sunIsAbout22DpAcrossAndFitsTheEndInset() {
        val diameter = SunThumb.visualRadiusDp * 2f
        assertTrue("diameter $diameter", diameter in 21.5f..23f)
        // §2.2: at 1 % and 100 % the thumb's centre is the inset away from the side: the rays must fit in it.
        assertTrue(SunThumb.END_INSET_DP >= 12f)
        assertTrue(SunThumb.END_INSET_DP >= SunThumb.visualRadiusDp)
        // And the touch box is tall enough for the whole sun.
        assertTrue(SunThumb.TOUCH_HEIGHT_DP >= 48f)
        assertTrue(SunThumb.TOUCH_HEIGHT_DP / 2f >= SunThumb.visualRadiusDp)
    }

    @Test
    fun specSizes() {
        assertEquals(6.5f, SunThumb.CORE_RADIUS_DP, eps)
        assertEquals(1.25f, SunThumb.RING_STROKE_DP, eps)
        assertEquals(1.25f, SunThumb.DIVIDER_DP, eps)
        assertEquals(1.5f, SunThumb.RAY_STROKE_DP, eps)
        assertEquals(1.35f, SunThumb.GLYPH_STROKE_DP, eps)
        assertEquals(2f, SunThumb.TRACK_DP, eps)
    }

    @Test
    fun glyphIsAnAWithTwoLegsAndACrossbar() {
        val (left, right, bar) = SunThumb.glyph()
        // Both legs start at one apex on the centre line.
        assertEquals(left.x0, right.x0, eps)
        assertEquals(left.y0, right.y0, eps)
        assertEquals(0f, left.x0, eps)
        assertTrue(left.x1 < 0f && right.x1 > 0f)
        // About 6.5 dp tall and 5 dp wide, centred on the core.
        assertEquals(6.5f, left.y1 - left.y0, eps)
        assertEquals(5f, right.x1 - left.x1, eps)
        assertEquals(0f, (left.y0 + left.y1) / 2f, eps)
        // The bar is horizontal, below the middle, and its ends lie on the legs.
        assertEquals(bar.y0, bar.y1, eps)
        assertTrue(bar.y0 > 0f && bar.y0 < left.y1)
        assertTrue(onSegment(bar.x0, bar.y0, left))
        assertTrue(onSegment(bar.x1, bar.y1, right))
    }

    @Test
    fun glyphStaysInsideTheCoreRing() {
        // Every stroke end, with its round cap, stays inside the ring's inner edge: nothing of the A is ever clipped.
        val inner = SunThumb.CORE_RADIUS_DP - SunThumb.RING_STROKE_DP / 2f
        SunThumb.glyph().forEach { s ->
            listOf(s.x0 to s.y0, s.x1 to s.y1).forEach { (x, y) ->
                assertTrue("($x, $y)", hypot(x, y) + SunThumb.GLYPH_STROKE_DP / 2f <= inner)
            }
        }
    }

    private fun onSegment(x: Float, y: Float, s: SunThumb.Segment): Boolean {
        val cross = (s.x1 - s.x0) * (y - s.y0) - (s.y1 - s.y0) * (x - s.x0)
        return abs(cross) < 1e-3f && x in min(s.x0, s.x1)..max(s.x0, s.x1)
    }
}

/**
 * v1.5.1 §2.3: the sun stays legible on every reader palette (Auto resolves to Paper or Night). WCAG formula as in
 * BrightnessStripContrastTest; the `A` is text-like (4.5:1), the ring and the halves are non-text graphics (3:1).
 */
class SunThumbContrastTest {
    private fun ratio(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun check(name: String, fg: Color, bg: Color, floor: Double) {
        val r = ratio(fg, bg)
        assertTrue("$name: %.2f < %.1f".format(Locale.ROOT, r, floor), r >= floor)
    }

    @Test
    fun autoGlyphOnTheCharcoalCore() {
        check("A on core", SunColors.AUTO_GLYPH, SunColors.AUTO_CORE, 4.5)
    }

    @Test
    fun manualHalvesAreDistinct() {
        check("black half vs white half", SunColors.MANUAL_DARK, SunColors.MANUAL_LIGHT, 4.5)
    }

    @Test
    fun ringAndRaysShowOnEveryPalette() {
        Palette.entries.forEach { p ->
            val c = colorSchemeFor(p)
            check("$p ring and rays on surface", c.onSurface, c.surface, 3.0)
            // The ink ring outlines the core where the core itself is close to the background.
            if (p.isLight) {
                check("$p ring around the white half", c.onSurface, SunColors.MANUAL_LIGHT, 3.0)
            } else {
                check("$p ring around the black half", c.onSurface, SunColors.MANUAL_DARK, 3.0)
                check("$p ring around the charcoal core", c.onSurface, SunColors.AUTO_CORE, 3.0)
            }
        }
    }
}
