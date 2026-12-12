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

/** v1.5.1 §2: the strip's leftmost sun button: its face, the single-tap Auto ↔ Manual switch, and its geometry. */
class SunIconTest {
    private val eps = 1e-4f

    @Test
    fun faceFollowsTheSettingUnlessASliderTouchHoldsManual() {
        assertEquals(SunFace.AUTO, SunIcon.face(auto = true, holdManual = false))
        // §2.4: a slider touch flips the button on the same frame, before the stored auto = false comes back.
        assertEquals(SunFace.MANUAL, SunIcon.face(auto = true, holdManual = true))
        assertEquals(SunFace.MANUAL, SunIcon.face(auto = false, holdManual = false))
        assertEquals(SunFace.MANUAL, SunIcon.face(auto = false, holdManual = true))
    }

    @Test
    fun tapInAutoGoesManualWithTheActiveSlotsLevel() {
        val start = Settings(brightnessAuto = true, lightBrightness = 0.7f, darkBrightness = 0.2f)
        val manual = SunIcon.onTap(start)
        assertFalse(manual.brightnessAuto)
        // Only the flag flips: the window takes the stored level of the palette's slot.
        assertEquals(0.7f, manual.lightBrightness, eps)
        assertEquals(0.2f, manual.darkBrightness, eps)
        assertEquals(0.7f, BrightnessControls.windowTarget(true, manual, Palette.PAPER), eps)
        assertEquals(0.7f, BrightnessControls.windowTarget(true, manual, Palette.SEPIA), eps)
        assertEquals(0.2f, BrightnessControls.windowTarget(true, manual, Palette.NIGHT), eps)
        assertEquals(0.2f, BrightnessControls.windowTarget(true, manual, Palette.BLACK), eps)
        assertEquals(SunFace.MANUAL, SunIcon.face(manual.brightnessAuto, holdManual = false))
    }

    @Test
    fun tapInManualGoesBackToAuto() {
        val manual = Settings(brightnessAuto = false, lightBrightness = 0.4f, darkBrightness = 0.1f)
        val auto = SunIcon.onTap(manual)
        assertTrue(auto.brightnessAuto)
        assertEquals(0.4f, auto.lightBrightness, eps)
        assertEquals(0.1f, auto.darkBrightness, eps)
        // BRIGHTNESS_OVERRIDE_NONE: the window follows the system again, on every palette.
        Palette.entries.forEach { p ->
            assertEquals("$p", ReaderBrightness.AUTO, BrightnessControls.windowTarget(true, auto, p), eps)
        }
        assertEquals(SunFace.AUTO, SunIcon.face(auto.brightnessAuto, holdManual = false))
    }

    @Test
    fun twoTapsRestoreTheSettings() {
        val start = Settings(brightnessAuto = true, lightBrightness = 0.33f, darkBrightness = 0.05f)
        assertEquals(start, SunIcon.onTap(SunIcon.onTap(start)))
    }

    @Test
    fun manualLevelStillNeverGoesBelowTheFloor() {
        // A corrupt slot of 0 must not black the panel out when a tap goes manual.
        val manual = SunIcon.onTap(Settings(brightnessAuto = true, darkBrightness = 0f))
        assertEquals(ReaderBrightness.MIN, BrightnessControls.windowTarget(true, manual, Palette.BLACK), eps)
    }

    @Test
    fun eightRaysEvery45DegreesStartingOutsideTheCore() {
        assertEquals(8, SunIcon.RAY_COUNT)
        repeat(SunIcon.RAY_COUNT) { i ->
            val r = SunIcon.ray(i)
            val start = hypot(r.x0, r.y0)
            val end = hypot(r.x1, r.y1)
            assertEquals("ray $i start", 6.5f + 1.5f, start, eps)
            assertEquals("ray $i length", 2.5f, end - start, eps)
            val angle = (Math.toDegrees(atan2(r.y0.toDouble(), r.x0.toDouble())) + 360.0) % 360.0
            assertEquals("ray $i angle", i * 45.0, angle, 1e-3)
        }
    }

    @Test
    fun sunIsAbout22DpAcrossInsideA48DpTarget() {
        val diameter = SunIcon.visualRadiusDp * 2f
        assertTrue("diameter $diameter", diameter in 21.5f..23f)
        assertTrue(SunIcon.TOUCH_DP >= 48f)
        // The whole sun, rays and caps included, fits the button: nothing is clipped by its circle.
        assertTrue(SunIcon.TOUCH_DP / 2f >= SunIcon.visualRadiusDp)
    }

    @Test
    fun specSizes() {
        assertEquals(13f, SunIcon.CORE_RADIUS_DP * 2f, eps)
        assertEquals(1.25f, SunIcon.RING_STROKE_DP, eps)
        assertEquals(1.25f, SunIcon.DIVIDER_DP, eps)
        assertEquals(1.5f, SunIcon.RAY_STROKE_DP, eps)
        assertEquals(1.35f, SunIcon.GLYPH_STROKE_DP, eps)
    }

    @Test
    fun glyphIsAnAWithTwoLegsAndACrossbar() {
        val (left, right, bar) = SunIcon.glyph()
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
        val inner = SunIcon.CORE_RADIUS_DP - SunIcon.RING_STROKE_DP / 2f
        SunIcon.glyph().forEach { s ->
            listOf(s.x0 to s.y0, s.x1 to s.y1).forEach { (x, y) ->
                assertTrue("($x, $y)", hypot(x, y) + SunIcon.GLYPH_STROKE_DP / 2f <= inner)
            }
        }
    }

    private fun onSegment(x: Float, y: Float, s: SunIcon.Segment): Boolean {
        val cross = (s.x1 - s.x0) * (y - s.y0) - (s.y1 - s.y0) * (x - s.x0)
        return abs(cross) < 1e-3f && x in min(s.x0, s.x1)..max(s.x0, s.x1)
    }
}

/**
 * v1.5.1 §2.3: the sun button stays legible on every reader palette (Auto resolves to Paper or Night). WCAG formula
 * as in BrightnessStripContrastTest; the `A` is text-like (4.5:1), the ring and the halves are non-text graphics (3:1).
 */
class SunIconContrastTest {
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
    fun specColours() {
        assertEquals(Color(0xFF262320), SunColors.AUTO_CORE)
        assertEquals(Color(0xFFF7F3EC), SunColors.AUTO_GLYPH)
        assertEquals(Color(0xFF121110), SunColors.MANUAL_DARK)
        assertEquals(Color(0xFFFFFFFF), SunColors.MANUAL_LIGHT)
    }

    @Test
    fun ringAndRaysShowOnEveryPalette() {
        Palette.entries.forEach { p ->
            val c = colorSchemeFor(p)
            check("$p ring and rays on surface", c.onSurface, c.surface, 3.0)
            // The ink ring and divider outline the half that is close to the background.
            if (p.isLight) {
                check("$p ring around the white half", c.onSurface, SunColors.MANUAL_LIGHT, 3.0)
            } else {
                check("$p ring around the black half", c.onSurface, SunColors.MANUAL_DARK, 3.0)
                check("$p ring around the charcoal core", c.onSurface, SunColors.AUTO_CORE, 3.0)
            }
        }
    }
}
