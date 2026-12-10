package app.dinle.ui.reader.paging

import app.dinle.core.model.ChapterText

/** A chapter-local half-open char range [startCharOffset, endCharOffset) shown on one page (spec §3.2). */
data class PageSlice(val startCharOffset: Int, val endCharOffset: Int)

/**
 * The page whose slice contains [charOffset]. Slices are contiguous, so an offset in the text between two blocks maps
 * to the page that absorbed it. An offset at or beyond the end maps to the last page, a negative one to page 0.
 */
fun List<PageSlice>.pageIndexFor(charOffset: Int): Int {
    if (isEmpty() || charOffset <= 0) return 0
    if (charOffset >= last().endCharOffset) return lastIndex
    // The last slice that starts at or before the offset.
    var lo = 0
    var hi = lastIndex
    while (lo < hi) {
        val mid = (lo + hi + 1) ushr 1
        if (this[mid].startCharOffset <= charOffset) lo = mid else hi = mid - 1
    }
    return lo
}

/**
 * One block's portion of a page, in chapter offsets [start, end). The page renders
 * `chapter.text.substring(start, end)` with `ReaderBlock`; a block-local mark maps by `chapterOffset - start`.
 * [isBlockStart] / [isBlockEnd] say whether the fragment begins / finishes its block (a split block continues on the
 * previous / next page).
 */
data class PageFragment(
    val blockIndex: Int,
    val start: Int,
    val end: Int,
    val isBlockStart: Boolean,
    val isBlockEnd: Boolean,
)

/**
 * The blocks' portions shown on [slice], in order. Text between blocks (absorbed by the slice) is not rendered.
 * Empty blocks are skipped, as the paginator gives them no space.
 */
fun pageFragments(chapter: ChapterText, slice: PageSlice): List<PageFragment> {
    val blocks = chapter.blocks
    if (blocks.isEmpty() || slice.endCharOffset <= slice.startCharOffset) return emptyList()
    // First block that ends after the slice start (blocks are in text order).
    var lo = 0
    var hi = blocks.size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (blocks[mid].end <= slice.startCharOffset) lo = mid + 1 else hi = mid
    }
    val out = ArrayList<PageFragment>()
    for (i in lo until blocks.size) {
        val b = blocks[i]
        if (b.start >= slice.endCharOffset) break
        val start = maxOf(b.start, slice.startCharOffset)
        val end = minOf(b.end, slice.endCharOffset)
        if (start < end) out += PageFragment(i, start, end, isBlockStart = start == b.start, isBlockEnd = end == b.end)
    }
    return out
}
