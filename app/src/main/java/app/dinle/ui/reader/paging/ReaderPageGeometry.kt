package app.dinle.ui.reader.paging

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.dinle.core.model.BlockKind
import app.dinle.ui.reader.readerBlockStyle

/** The reader's fixed side margin (VERTICAL's `contentPadding`), on each side of the page. */
private val PAGE_SIDE_MARGIN = 24.dp

/** QUOTE bar padding and LIST_ITEM bullet column in `ReaderBlock`. */
private val BLOCK_INSET = 20.dp

/**
 * [PageGeometry] for a page of [pageWidthPx] × [pageHeightPx] (the page area, side margins included) set in
 * [bookStyle]. Every value is rounded to px the way Compose lays it out (`padding`, `Arrangement.spacedBy` and
 * `Modifier.width` round dp to px), so the paginator stacks exactly what `ReaderBlock`s in a `Column` occupy:
 * a half-line `spacedBy` gap, 20 dp insets, and the heading's quarter-line bottom padding.
 */
fun readerPageGeometry(
    pageWidthPx: Int,
    pageHeightPx: Int,
    bookStyle: TextStyle,
    density: Density,
    firstPageTopReservePx: Int = 0,
): PageGeometry = with(density) {
    val inset = BLOCK_INSET.roundToPx()
    PageGeometry(
        textColumnWidthPx = (pageWidthPx - 2 * PAGE_SIDE_MARGIN.roundToPx()).coerceAtLeast(1),
        pageHeightPx = pageHeightPx.toFloat(),
        blockGapPx = (bookStyle.lineHeightOrSize() * 0.5f).toDp().roundToPx().toFloat(),
        quoteInsetPx = inset,
        listItemInsetPx = inset,
        headingExtraBottomPx = (readerBlockStyle(BlockKind.HEADING, bookStyle).lineHeightOrSize() * 0.25f)
            .toDp().roundToPx().toFloat(),
        firstPageTopReservePx = firstPageTopReservePx.toFloat(),
    )
}

/** bookTextStyle always sets an sp line height; fall back to the font size rather than throw on an unset one. */
private fun TextStyle.lineHeightOrSize(): TextUnit = if (lineHeight.isSp) lineHeight else fontSize
