package app.dinle.ui.reader.paging

import app.dinle.core.model.ChapterText

/*
 * Pure page decisions of the HORIZONTAL reader (spec §3.1, §3.3). Kept free of Compose so the anchor, follow and
 * long-press rules are unit-tested on the JVM; ReaderPager and ReaderViewModel only wire them.
 */

/**
 * The start offset of the first sentence that starts on [page], else the page start (one sentence runs through the
 * whole page). What a settled page writes as its MANUAL position and where Play starts without a tap anchor.
 */
fun firstSentenceStartOn(chapter: ChapterText, page: PageSlice): Int {
    val i = chapter.segmentIndexAt(page.startCharOffset)
    if (i < 0) return page.startCharOffset
    val segments = chapter.segments
    // segmentIndexAt gives the sentence containing the page start, or the first one after it.
    val first = if (segments[i].start >= page.startCharOffset) i else i + 1
    val seg = segments.getOrNull(first) ?: return page.startCharOffset
    return if (seg.start < page.endCharOffset) seg.start else page.startCharOffset
}

/** True when any text of sentence [segmentIndex] is on [page] (a split sentence is on both of its pages). */
fun segmentOnPage(chapter: ChapterText, segmentIndex: Int, page: PageSlice): Boolean {
    val seg = chapter.segments.getOrNull(segmentIndex) ?: return false
    return seg.start < page.endCharOffset && seg.end > page.startCharOffset
}

/** The blocks with text on [page], first to last; empty for a page without blocks. */
fun pageBlocks(chapter: ChapterText, page: PageSlice): IntRange {
    val fragments = pageFragments(chapter, page)
    if (fragments.isEmpty()) return IntRange.EMPTY
    return fragments.first().blockIndex..fragments.last().blockIndex
}

/**
 * §3.3: the anchor after the pager settles on [pageIndex]. An anchor already on that page is kept as it is, so a
 * landing (re-pagination, restore, mode switch) never moves the reading place by itself; a page the anchor is not
 * on (the user or the voice turned it) re-anchors on its first sentence.
 */
fun anchorAfterSettle(chapter: ChapterText, slices: List<PageSlice>, pageIndex: Int, anchor: Int): Int {
    val page = slices.getOrNull(pageIndex) ?: return anchor
    return if (slices.pageIndexFor(anchor) == pageIndex) anchor else firstSentenceStartOn(chapter, page)
}

/**
 * §3.1 TTS follow: the page to animate to so the audible sentence's start is shown, or null when it already is
 * (or nothing is audible here). [currentPage] is a slice index.
 */
fun followTargetPage(slices: List<PageSlice>, audibleStart: Int?, currentPage: Int): Int? {
    if (audibleStart == null || slices.isEmpty()) return null
    val target = slices.pageIndexFor(audibleStart)
    return target.takeIf { it != currentPage }
}

/**
 * The part of the chapter range [start, end) that [fragment] draws, in fragment-local offsets (what `ReaderBlock`
 * marks), or null when the range is not on this fragment. A sentence split across pages is marked on both.
 */
fun fragmentRange(start: Int, end: Int, fragment: PageFragment): IntRange? {
    val from = maxOf(start, fragment.start)
    val to = minOf(end, fragment.end)
    if (from >= to) return null
    return (from - fragment.start) until (to - fragment.start)
}

/**
 * A fragment-local offset (from the fragment's own `TextLayoutResult`) → the block-local offset the ViewModel's
 * tap and long-press take. A fragment that continues a block from the previous page starts mid-block.
 */
fun blockLocalOffset(chapter: ChapterText, fragment: PageFragment, offsetInFragment: Int): Int {
    val blockStart = chapter.blocks.getOrNull(fragment.blockIndex)?.start ?: fragment.start
    val inFragment = offsetInFragment.coerceIn(0, (fragment.end - fragment.start).coerceAtLeast(0))
    return fragment.start - blockStart + inFragment
}
