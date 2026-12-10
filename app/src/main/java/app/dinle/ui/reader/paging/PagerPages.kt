package app.dinle.ui.reader.paging

/**
 * The HORIZONTAL pager's pages for one chapter (spec §3.1): an optional sentinel before the first page (when a
 * previous chapter exists), the chapter's [sliceCount] pages, and always one sentinel after the last page (the next
 * chapter, or "The end"). Settling on a sentinel opens the neighbouring chapter; maps pager pages ↔ slice indices.
 */
data class PagerPages(val hasPrevious: Boolean, val sliceCount: Int) {
    private val firstSlicePage: Int get() = if (hasPrevious) 1 else 0

    val pageCount: Int get() = firstSlicePage + sliceCount + 1

    /** The pager page that shows slice [sliceIndex] (clamped to the chapter's pages). */
    fun pagerPageOf(sliceIndex: Int): Int = firstSlicePage + sliceIndex.coerceIn(0, (sliceCount - 1).coerceAtLeast(0))

    /** The slice shown on pager page [page], or null on a sentinel. */
    fun sliceIndexOf(page: Int): Int? = (page - firstSlicePage).takeIf { it in 0 until sliceCount }

    fun isPreviousSentinel(page: Int): Boolean = hasPrevious && page == 0

    fun isNextSentinel(page: Int): Boolean = page == pageCount - 1
}
