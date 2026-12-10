package app.dinle.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.dinle.R
import app.dinle.ui.reader.paging.PageRowPart
import app.dinle.ui.reader.paging.PagerOverlayLayout
import app.dinle.ui.reader.paging.scrubberFraction
import app.dinle.ui.reader.paging.scrubberPage
import app.dinle.ui.theme.TABULAR_NUMS
import kotlin.math.roundToInt

private val THUMB_SIZE = 10.dp
private val TRACK_HEIGHT = 2.dp
private val BUBBLE_GAP = 8.dp

/** Where the scrubber's box sits in the window, so the drag bubble can be kept on screen. */
private data class ScrubberPlacement(val leftInRootPx: Int = 0, val widthPx: Int = 0, val rootWidthPx: Int = 0)

/**
 * v1.4 rc3 §14.3: the HORIZONTAL page scrubber, the flexible centre of the compact page row. The caller composes it
 * only while the chrome shows, so hidden means no touches and no TalkBack node. A material3 [Slider] (custom slim
 * track and thumb, neutral ink only) so TalkBack announces a slider; continuous, because `steps` would draw a tick per
 * page. [currentPage] and the value passed to [onJump] are 0-based slice indices.
 *
 * The thumb follows the finger with a `Page X of Y` bubble, but the pager stays put until release: scrolling the
 * pager per drag step would re-render pages the reader only passes through.
 */
@Composable
fun PageScrubber(currentPage: Int, pageCount: Int, onJump: (Int) -> Unit, modifier: Modifier = Modifier) {
    val state = remember(pageCount) { SliderState(scrubberFraction(currentPage, pageCount)) }
    // A page turned elsewhere (swipe, voice, dialog, the way back) moves the thumb, unless the finger holds it.
    LaunchedEffect(state, currentPage) {
        if (!state.isDragging) state.value = scrubberFraction(currentPage, pageCount)
    }
    val target = scrubberPage(state.value, pageCount)
    val pageOf = stringResource(R.string.reader_page_of, target + 1, pageCount)
    val description = stringResource(R.string.cd_page_scrubber)
    var placement by remember { mutableStateOf(ScrubberPlacement()) }
    // TopCenter: the bubble reports no size, so its origin is the box's top centre in both layout directions.
    Box(
        modifier
            .height(PagerOverlayLayout.ROW_TOUCH_DP.dp)
            .onGloballyPositioned {
                placement = ScrubberPlacement(
                    leftInRootPx = it.positionInRoot().x.roundToInt(),
                    widthPx = it.size.width,
                    rootWidthPx = it.findRootCoordinates().size.width,
                )
            },
        contentAlignment = Alignment.TopCenter,
    ) {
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
            track = { ScrubberTrack(it.coercedValueAsFraction) },
            // The full 48 dp row height is the touch height; the slim track and thumb are centred in it.
            modifier = Modifier
                .fillMaxWidth()
                .height(PagerOverlayLayout.ROW_TOUCH_DP.dp)
                .semantics {
                    contentDescription = description
                    stateDescription = pageOf
                },
        )
        if (state.isDragging) {
            DragBubble(pageOf, state.coercedValueAsFraction, placement)
        }
    }
}

/** A 10 dp neutral dot. Its size is the slider's thumb width, so the track inset matches the bubble maths. */
@Composable
private fun ScrubberThumb() {
    Box(Modifier.size(THUMB_SIZE).background(PageRowPart.THUMB.color(), CircleShape))
}

/** A 2 dp `outlineVariant` track with the read part in `onSurfaceVariant`, mirrored for right-to-left layouts. */
@Composable
private fun ScrubberTrack(fraction: Float) {
    val inactive = PageRowPart.TRACK_INACTIVE.color()
    val active = PageRowPart.TRACK_ACTIVE.color()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.fillMaxWidth().height(TRACK_HEIGHT)) {
        val y = size.height / 2
        val stroke = size.height
        drawLine(inactive, Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
        val activeEnd = size.width * fraction
        val (from, to) = if (rtl) size.width - activeEnd to size.width else 0f to activeEnd
        if (to > from) drawLine(active, Offset(from, y), Offset(to, y), stroke, StrokeCap.Round)
    }
}

/**
 * `Page 84 of 158` above the thumb while dragging, kept inside the window. Drawn over the page text like a tooltip,
 * without taking layout space, so the row keeps its height. TalkBack hears the same text through the slider's state
 * description, so the bubble itself is not a node.
 */
@Composable
private fun DragBubble(text: String, fraction: Float, placement: ScrubberPlacement) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val position = if (rtl) 1f - fraction else fraction
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = PageRowPart.DRAG_BUBBLE.color(),
        contentColor = PageRowPart.DRAG_BUBBLE_TEXT.color(),
        modifier = Modifier
            .clearAndSetSemantics { }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val thumb = with(density) { THUMB_SIZE.roundToPx() }
                // Absolute window x (mirrored above for right-to-left), clamped to the window, then made box-local.
                val xInRoot = PagerOverlayLayout.scrubberLabelX(
                    position, placement.leftInRootPx, placement.widthPx, thumb, placeable.width, placement.rootWidthPx,
                )
                val boxHeight = with(density) { PagerOverlayLayout.ROW_TOUCH_DP.dp.roundToPx() }
                val bottom = boxHeight / 2 - thumb / 2 - with(density) { BUBBLE_GAP.roundToPx() }
                // The origin is the box's top centre (no size reported); `place`, not placeRelative: x is absolute.
                layout(0, 0) {
                    placeable.place(xInRoot - placement.leftInRootPx - placement.widthPx / 2, bottom - placeable.height)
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
