package app.dinle.ui.reader

import app.dinle.data.Settings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** v1.5.1 §2.3: what the strip's sun button shows: the dark core with a light `A`, or the black/white split. */
enum class SunFace { AUTO, MANUAL }

/**
 * v1.5.1 §2: the brightness strip's leftmost button, a vector sun that is both the Auto ↔ Manual switch and its
 * state. Geometry in dp and the rules, kept pure so the drawing (nothing clipped, the `A` inside the core), the
 * same-frame face and the tap are JVM-tested; [SunToggle] only scales by density and draws. Angles are degrees,
 * 0° pointing right (screen y grows downwards).
 */
object SunIcon {
    /** The button's touch target; the sun is drawn centred in it. */
    const val TOUCH_DP: Float = 48f

    const val CORE_RADIUS_DP: Float = 6.5f
    const val RING_STROKE_DP: Float = 1.25f
    const val DIVIDER_DP: Float = 1.25f

    const val RAY_COUNT: Int = 8
    const val RAY_GAP_DP: Float = 1.5f
    const val RAY_LENGTH_DP: Float = 2.5f
    const val RAY_STROKE_DP: Float = 1.5f

    const val GLYPH_STROKE_DP: Float = 1.35f
    const val GLYPH_HEIGHT_DP: Float = 6.5f
    const val GLYPH_WIDTH_DP: Float = 5f

    /** Where the crossbar sits, as a share of the glyph height from its apex. */
    const val GLYPH_BAR_AT: Float = 0.62f

    /** The sun's outer reach from its centre: the tip of a ray plus its round cap (22.5 dp across, the spec's 22). */
    val visualRadiusDp: Float get() = CORE_RADIUS_DP + RAY_GAP_DP + RAY_LENGTH_DP + RAY_STROKE_DP / 2f

    /**
     * §2.4: the face the button shows. A slider touch while auto is on shows the manual face at once, on the same
     * frame, before the stored `brightnessAuto = false` comes back through settings ([holdManual]); otherwise the face
     * follows the setting.
     */
    fun face(auto: Boolean, holdManual: Boolean): SunFace = if (auto && !holdManual) SunFace.AUTO else SunFace.MANUAL

    /**
     * §2.4: one tap flips Auto ↔ Manual. Only the flag changes: going manual, the window takes the level stored in
     * the slot of the palette in force; going auto, it follows the system again. Both slots keep their values.
     */
    fun onTap(settings: Settings): Settings = BrightnessControls.withAutoToggled(settings)

    /** Ray [i] (0 until [RAY_COUNT]) as a line from (x0, y0) to (x1, y1), relative to the sun's centre, in dp. */
    fun ray(i: Int): Segment {
        val angle = i * (360.0 / RAY_COUNT) * PI / 180.0
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        val r0 = CORE_RADIUS_DP + RAY_GAP_DP
        val r1 = r0 + RAY_LENGTH_DP
        return Segment(r0 * c, r0 * s, r1 * c, r1 * s)
    }

    /**
     * The `A` as three strokes relative to the core's centre, in dp: left leg and right leg (both from the apex
     * down) and the crossbar between them. Drawn as one vector path, never text, so font scale cannot touch it.
     */
    fun glyph(): List<Segment> {
        val top = -GLYPH_HEIGHT_DP / 2f
        val bottom = GLYPH_HEIGHT_DP / 2f
        val half = GLYPH_WIDTH_DP / 2f
        val barY = top + GLYPH_HEIGHT_DP * GLYPH_BAR_AT
        // On a leg from (0, top) to (±half, bottom), x grows with the share of the way down.
        val barHalf = half * GLYPH_BAR_AT
        return listOf(
            Segment(0f, top, -half, bottom),
            Segment(0f, top, half, bottom),
            Segment(-barHalf, barY, barHalf, barY),
        )
    }

    /** A line from (x0, y0) to (x1, y1) in dp. */
    data class Segment(val x0: Float, val y0: Float, val x1: Float, val y1: Float)
}
