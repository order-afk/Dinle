package app.dinle.ui.reader.paging

import app.dinle.core.model.BlockKind

/**
 * The page box the paginator fills, in px. Mirrors how `ReaderBlock` lays a block out, so a page measured here is the
 * page drawn: [textColumnWidthPx] is the page width inside the 24 dp side margins; QUOTE text sits after a 20 dp bar
 * padding and LIST_ITEM text after a 20 dp bullet column ([quoteInsetPx], [listItemInsetPx]); a HEADING carries a
 * quarter of its line height below it ([headingExtraBottomPx]); blocks on one page are [blockGapPx] apart (half a
 * line); page 1 starts [firstPageTopReservePx] down, below the compact chapter header.
 */
data class PageGeometry(
    val textColumnWidthPx: Int,
    val pageHeightPx: Float,
    val blockGapPx: Float,
    val quoteInsetPx: Int = 0,
    val listItemInsetPx: Int = 0,
    val headingExtraBottomPx: Float = 0f,
    val firstPageTopReservePx: Float = 0f,
) {
    /** Width the block's text wraps at; at least 1 px so a degenerate viewport still lays out (one glyph per line). */
    fun textWidthFor(kind: BlockKind): Int {
        val inset = when (kind) {
            BlockKind.QUOTE -> quoteInsetPx
            BlockKind.LIST_ITEM -> listItemInsetPx
            BlockKind.HEADING, BlockKind.PARAGRAPH, BlockKind.PREFORMATTED -> 0
        }
        return (textColumnWidthPx - inset).coerceAtLeast(1)
    }

    /** Space a block fragment of [kind] takes below its text; `ReaderBlock` adds it to every HEADING it draws. */
    fun extraBottomFor(kind: BlockKind): Float = if (kind == BlockKind.HEADING) headingExtraBottomPx else 0f

    /** Height available for blocks on page [pageIndex]. */
    fun capacityOf(pageIndex: Int): Float = if (pageIndex == 0) pageHeightPx - firstPageTopReservePx else pageHeightPx
}
