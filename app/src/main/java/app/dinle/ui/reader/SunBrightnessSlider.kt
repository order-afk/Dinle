package app.dinle.ui.reader

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.data.Settings
import app.dinle.ui.reader.paging.ScrubberGeometry
import app.dinle.ui.theme.LocalPalette

/** v1.5.1 §2.3: the sun's fixed colours. Ring, rays and divider are the theme ink, so they are not here. */
internal object SunColors {
    /** The auto face's core: dark charcoal. */
    val AUTO_CORE: Color = Color(0xFF262320)

    /** The auto face's `A`: light paper. */
    val AUTO_GLYPH: Color = Color(0xFFF7F3EC)

    /** The manual face's halves: deep black on the left, pure white on the right. */
    val MANUAL_DARK: Color = Color(0xFF121110)
    val MANUAL_LIGHT: Color = Color(0xFFFFFFFF)
}

/** One arrow key press moves the brightness by 5 percentage points. */
private const val KEY_STEP: Float = 0.05f

/**
 * v1.5.1 §2: the brightness slider: a 2 dp ember track and a vector sun thumb drawn in one [Canvas], both on the
 * 48 dp box's centre line. The thumb shows the dark-core `A` sun while auto is on and the black/white split sun once
 * the reader sets a level ([SunThumb.face]).
 *
 * The value is a local draft written straight to the reader window, so the screen follows the finger frame by frame.
 * Settings get a write on the first touch while auto is on (auto off and the value in the palette's slot at once,
 * §2.4) and one on release; writing per drag step would mean a file write per frame for a value only the release
 * needs. The semantics stay a slider's: description, `N %`, and TalkBack's adjust and arrow keys move it.
 */
@Composable
internal fun SunBrightnessSlider(settings: Settings, onUpdate: ((Settings) -> Settings) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val palette = LocalPalette.current
    val window = LocalActivity.current?.window
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val stored = BrightnessControls.sliderValue(settings, palette)
    var draft by remember { mutableFloatStateOf(stored) }
    var touching by remember { mutableStateOf(false) }
    // Set when a touch turned auto off; the write is asynchronous (DataStore), so the manual face holds until the
    // next settings value arrives instead of flashing the auto face for a frame after a quick tap.
    var awaitingManual by remember { mutableStateOf(false) }
    LaunchedEffect(settings) { awaitingManual = false }
    // An outside change (a commit landing, a theme switch to the other slot, a restore) moves the thumb, unless the
    // finger holds it.
    LaunchedEffect(stored) { if (!touching) draft = stored }
    val auto by rememberUpdatedState(settings.brightnessAuto)
    val update by rememberUpdatedState(onUpdate)
    val currentPalette by rememberUpdatedState(palette)
    val face = SunThumb.face(settings.brightnessAuto, touching || awaitingManual)

    // Moves the draft and the window together; the value never goes below the floor.
    val preview = { value: Float ->
        draft = ReaderBrightness.clamp(value, draft)
        window?.applyReaderBrightness(draft)
    }
    val commit = { value: Float -> update { SunThumb.onTouch(it, currentPalette, value) } }

    val description = stringResource(R.string.cd_brightness_slider)
    val percent = stringResource(R.string.percent_value, BrightnessControls.percent(draft))
    val ink = colors.onSurface
    val activeTrack = colors.primary
    val inactiveTrack = colors.surfaceContainerHighest

    Canvas(
        modifier
            .fillMaxWidth()
            .height(SunThumb.TOUCH_HEIGHT_DP.dp)
            .pointerInput(rtl) {
                val insetPx = SunThumb.END_INSET_DP.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val width = size.width.toFloat()
                    val at = { x: Float -> SunThumb.valueAt(ScrubberGeometry.fractionAt(x, width, insetPx * 2f, rtl)) }
                    touching = true
                    // Like a slider, the press itself moves the thumb under the finger.
                    preview(at(down.position.x))
                    // §2.4: a touch while auto is on turns auto off now and stores the level, not only at release.
                    if (auto) {
                        awaitingManual = true
                        commit(draft)
                    }
                    drag(down.id) { change ->
                        preview(at(change.position.x))
                        change.consume()
                    }
                    commit(draft)
                    touching = false
                }
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val step = when (event.key) {
                    Key.DirectionRight -> if (rtl) -KEY_STEP else KEY_STEP
                    Key.DirectionLeft -> if (rtl) KEY_STEP else -KEY_STEP
                    else -> return@onKeyEvent false
                }
                preview(draft + step)
                commit(draft)
                true
            }
            .focusable()
            .semantics {
                contentDescription = description
                stateDescription = percent
                progressBarRangeInfo = ProgressBarRangeInfo(draft, BrightnessControls.SLIDER_RANGE)
                setProgress { value ->
                    preview(value)
                    update { SunThumb.onAccessibilityStep(it, currentPalette, draft) }
                    true
                }
            },
    ) {
        val y = ScrubberGeometry.centreY(size.height)
        val insetPx = SunThumb.END_INSET_DP.dp.toPx()
        val trackPx = SunThumb.TRACK_DP.dp.toPx()
        val fraction = SunThumb.fractionOf(draft)
        val (start, end) = ScrubberGeometry.trackSpan(size.width, insetPx * 2f)
        drawLine(inactiveTrack, Offset(start, y), Offset(end, y), trackPx, StrokeCap.Round)
        val (from, to) = ScrubberGeometry.activeSpan(fraction, size.width, insetPx * 2f, rtl)
        if (to > from) drawLine(activeTrack, Offset(from, y), Offset(to, y), trackPx, StrokeCap.Round)
        drawSun(Offset(ScrubberGeometry.thumbCentreX(fraction, size.width, insetPx * 2f, rtl), y), face, ink)
    }
}

/** The sun at [centre]: a filled core over the track, its face, the ink ring and the eight ink rays. */
private fun DrawScope.drawSun(centre: Offset, face: SunFace, ink: Color) {
    val r = SunThumb.CORE_RADIUS_DP.dp.toPx()
    when (face) {
        SunFace.AUTO -> {
            drawCircle(SunColors.AUTO_CORE, radius = r, center = centre)
            val glyph = Path()
            SunThumb.glyph().forEach { s ->
                glyph.moveTo(centre.x + s.x0.dp.toPx(), centre.y + s.y0.dp.toPx())
                glyph.lineTo(centre.x + s.x1.dp.toPx(), centre.y + s.y1.dp.toPx())
            }
            drawPath(
                glyph,
                SunColors.AUTO_GLYPH,
                style = Stroke(width = SunThumb.GLYPH_STROKE_DP.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        SunFace.MANUAL -> {
            val topLeft = Offset(centre.x - r, centre.y - r)
            val box = Size(r * 2f, r * 2f)
            // Angles run clockwise from 3 o'clock: 90°..270° is the left half, 270°..450° the right one.
            drawArc(SunColors.MANUAL_DARK, startAngle = 90f, sweepAngle = 180f, useCenter = true, topLeft = topLeft, size = box)
            drawArc(SunColors.MANUAL_LIGHT, startAngle = 270f, sweepAngle = 180f, useCenter = true, topLeft = topLeft, size = box)
            drawLine(ink, Offset(centre.x, centre.y - r), Offset(centre.x, centre.y + r), SunThumb.DIVIDER_DP.dp.toPx())
        }
    }
    drawCircle(ink, radius = r, center = centre, style = Stroke(width = SunThumb.RING_STROKE_DP.dp.toPx()))
    val rayPx = SunThumb.RAY_STROKE_DP.dp.toPx()
    repeat(SunThumb.RAY_COUNT) { i ->
        val s = SunThumb.ray(i)
        drawLine(
            ink,
            Offset(centre.x + s.x0.dp.toPx(), centre.y + s.y0.dp.toPx()),
            Offset(centre.x + s.x1.dp.toPx(), centre.y + s.y1.dp.toPx()),
            rayPx,
            StrokeCap.Round,
        )
    }
}
