package app.dinle.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.ui.reader.paging.PagerOverlayLayout
import app.dinle.ui.reader.paging.scrubberFraction
import app.dinle.ui.reader.paging.scrubberPage
import app.dinle.ui.theme.TABULAR_NUMS

private val THUMB_SIZE = 12.dp
private val RAIL_HEIGHT = 3.dp
private val SIDE_PADDING = 16.dp
private val LABEL_GAP = 4.dp

/**
 * v1.4 rc2 §13.3: the HORIZONTAL page scrubber, an overlay directly above the `Page X of Y` band. The caller composes
 * it only while the chrome shows, so hidden means no touches and no TalkBack node. A material3 [Slider] (custom rail
 * and thumb) so TalkBack announces a slider; continuous, because `steps` would draw a tick per page. [currentPage] and
 * the value passed to [onJump] are 0-based slice indices.
 *
 * The thumb follows the finger with a label, but the pager stays put until release: scrolling the pager per drag
 * step would re-render pages the reader only passes through.
 */
@Composable
fun PageScrubber(currentPage: Int, pageCount: Int, onJump: (Int) -> Unit, railMaxWidth: Dp, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val state = remember(pageCount) { SliderState(scrubberFraction(currentPage, pageCount)) }
    // A page turned elsewhere (swipe, voice, dialog) moves the thumb, unless the finger holds it.
    LaunchedEffect(state, currentPage) {
        if (!state.isDragging) state.value = scrubberFraction(currentPage, pageCount)
    }
    val target = scrubberPage(state.value, pageCount)
    val pageOf = stringResource(R.string.reader_page_of, target + 1, pageCount)
    val description = stringResource(R.string.cd_page_scrubber)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(PagerOverlayLayout.SCRUBBER_DP.dp)
            // The strip's surface and hairline (BrightnessStrip): the text under it stays out of the way.
            .background(colors.surface)
            .drawBehind { drawLine(colors.outlineVariant, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx()) },
        contentAlignment = Alignment.Center,
    ) {
        val sliderWidth = minOf(maxWidth, railMaxWidth) - SIDE_PADDING * 2
        Slider(
            state = state,
            onValueChange = { state.value = it },
            onValueChangeFinished = {
                val page = scrubberPage(state.value, pageCount)
                // Snap the thumb onto the page, also when the release lands on the page already shown.
                state.value = scrubberFraction(page, pageCount)
                if (page != currentPage) onJump(page)
            },
            thumb = { ScrubberThumb() },
            track = { ScrubberRail(it.coercedValueAsFraction) },
            modifier = Modifier
                .width(sliderWidth)
                .semantics {
                    contentDescription = description
                    stateDescription = pageOf
                },
        )
        if (state.isDragging) {
            DragLabel(pageOf, state.coercedValueAsFraction, sliderWidth, maxWidth)
        }
    }
}

/** 12 dp ember dot. Its size is the slider's thumb width, so the track inset matches the label maths. */
@Composable
private fun ScrubberThumb() {
    Box(Modifier.size(THUMB_SIZE).background(MaterialTheme.colorScheme.primary, CircleShape))
}

/** A 3 dp `outlineVariant` rail with the read part in ember, mirrored for right-to-left layouts. */
@Composable
private fun ScrubberRail(fraction: Float) {
    val colors = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.fillMaxWidth().height(RAIL_HEIGHT)) {
        val y = size.height / 2
        val stroke = size.height
        drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
        val activeEnd = size.width * fraction
        val (from, to) = if (rtl) size.width - activeEnd to size.width else 0f to activeEnd
        if (to > from) drawLine(colors.primary, Offset(from, y), Offset(to, y), stroke, StrokeCap.Round)
    }
}

/**
 * `Page 84 of 158` above the thumb while dragging, kept inside the strip's width. Drawn above the strip (over the
 * page text, like a tooltip) without taking layout space, so the strip keeps its 48 dp. TalkBack hears the same text
 * through the slider's state description, so the label itself is not a node.
 */
@Composable
private fun DragLabel(text: String, fraction: Float, sliderWidth: Dp, boxWidth: Dp) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val position = if (rtl) 1f - fraction else fraction
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = Modifier
            .clearAndSetSemantics { }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val box = with(density) { boxWidth.roundToPx() }
                val slider = with(density) { sliderWidth.roundToPx() }
                val x = PagerOverlayLayout.scrubberLabelX(
                    position, (box - slider) / 2, slider, with(density) { THUMB_SIZE.roundToPx() }, placeable.width, box,
                )
                val gap = with(density) { LABEL_GAP.roundToPx() }
                // Reports no size, so the strip centres a 0 × 0 box: place from the strip's centre. `x` is already
                // absolute (mirrored above for right-to-left), hence place, not placeRelative.
                layout(0, 0) {
                    val stripHalf = with(density) { (PagerOverlayLayout.SCRUBBER_DP.dp / 2).roundToPx() }
                    placeable.place(x - box / 2, -stripHalf - gap - placeable.height)
                }
            },
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_NUMS),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
