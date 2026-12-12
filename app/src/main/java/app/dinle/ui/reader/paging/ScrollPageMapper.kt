package app.dinle.ui.reader.paging

import app.dinle.core.model.ChapterText
import kotlin.math.roundToInt

/**
 * v1.5.1 §1.2: Scroll mode's `x / y`, read from the same pagination as Pages mode ([ChapterPaginator]'s slices for
 * the same page box). It never counts paragraphs, so a Pages ↔ Scroll switch at one place shows the same page and the
 * thumb does not jump between short and long paragraphs. Pure, so the mapping is JVM-tested; the list only wires it.
 */
object ScrollPageMapper {
    /**
     * The 0-based page Scroll mode shows: the page holding [anchorOffset], the reading anchor at the restore gap
     * (the same offset a switch to Pages lands on), or the last page once the list can scroll no further, even when
     * that page is only partly filled. Null without a page map.
     */
    fun pageAt(slices: List<PageSlice>, anchorOffset: Int?, atEnd: Boolean): Int? {
        if (slices.isEmpty()) return null
        if (atEnd) return slices.lastIndex
        return slices.pageIndexFor(anchorOffset ?: 0)
    }

    /**
     * Where the list lands for [page]: the first sentence starting on it, else the page start. It is the offset
     * Pages mode anchors a settled page on, so the anchor read back after the scroll maps to [page] again.
     */
    fun landingOffset(chapter: ChapterText, slices: List<PageSlice>, page: Int): Int? =
        slices.getOrNull(page)?.let { firstSentenceStartOn(chapter, it) }

    /**
     * A chapter offset in block terms for the list ([ScrollTarget.blockIndex] is a block, not a list item). An
     * offset in the text between two blocks belongs to the next block's start; the chapter start is the top.
     */
    fun targetFor(chapter: ChapterText, offset: Int): ScrollTarget {
        val blocks = chapter.blocks
        if (blocks.isEmpty() || offset <= 0) return ScrollTarget.TOP
        // The first block that ends after the offset (blocks are in text order).
        val b = blocks.indexOfFirst { it.end > offset }.takeIf { it >= 0 } ?: blocks.lastIndex
        val block = blocks[b]
        return ScrollTarget(b, (offset - block.start).coerceIn(0, block.end - block.start))
    }

    /**
     * §1.2: an offset inside a block whose layout is not measured yet, from how far the list has scrolled into it
     * ([scrolledPx] of [itemHeightPx]). A long paragraph then still maps to the right page while it is first laid out.
     */
    fun approxOffsetInBlock(blockStart: Int, blockEnd: Int, scrolledPx: Float, itemHeightPx: Int): Int {
        if (itemHeightPx <= 0 || blockEnd <= blockStart) return blockStart
        val ratio = (scrolledPx / itemHeightPx).coerceIn(0f, 1f)
        return blockStart + ((blockEnd - blockStart) * ratio).roundToInt().coerceIn(0, blockEnd - blockStart)
    }

    /** The inverse for a jump into a block not laid out yet: the pixel offset inside it from the character ratio. */
    fun approxPixelOffset(localOffset: Int, blockLength: Int, itemHeightPx: Int): Int {
        if (blockLength <= 0 || itemHeightPx <= 0) return 0
        return (itemHeightPx * localOffset.coerceIn(0, blockLength).toFloat() / blockLength).roundToInt()
    }

    /** §1.3: the row shows only with a page map of at least two pages: no dead `1 / 1`, nothing before it is ready. */
    fun rowShown(slices: List<PageSlice>?): Boolean = slices != null && slices.size >= 2
}

/** A place in the list: [blockIndex] and the offset inside it; [TOP] is the chapter header. */
data class ScrollTarget(val blockIndex: Int, val localOffset: Int) {
    val isTop: Boolean get() = blockIndex < 0

    companion object {
        val TOP: ScrollTarget = ScrollTarget(-1, 0)
    }
}

/**
 * v1.5.1 §1.2–1.3: Scroll mode's `‹ x` way back, on Pages mode's rules ([PageReturn]): an explicit jump of at least
 * two pages remembers where it left, a shorter one clears it, a new one replaces it, and using it clears it. Passive
 * movement (the reader's own scrolling, the voice following) never touches it. The list keys it on the page map, so a
 * re-pagination or a chapter change drops it. Pages are 0-based.
 */
data class ScrollJumpBackState(val pageReturn: PageReturn? = null) {
    /** The `‹ x` link's 0-based page, or null for no link. */
    val backPage: Int? get() = pageReturn?.fromPage

    /**
     * After an explicit jump from [from] to [to]: the scrubber, "Go to page", or a Contents, search or bookmark jump
     * in this chapter. No known page before the jump (the list was still landing) remembers nothing.
     */
    fun afterJump(from: Int?, to: Int): ScrollJumpBackState = ScrollJumpBackState(from?.let { PageReturn.after(it, to) })

    /** `‹ x` was tapped: going back records nothing, so the link goes. */
    fun afterReturn(): ScrollJumpBackState = ScrollJumpBackState(null)
}
