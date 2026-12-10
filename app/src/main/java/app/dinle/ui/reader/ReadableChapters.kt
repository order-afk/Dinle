package app.dinle.ui.reader

import app.dinle.core.model.Chapter
import app.dinle.core.model.SegmentRef

/**
 * v1.4.0 polish: reader navigation steps over textless spine items (an image-only cover, a blank separator page), so
 * nobody lands on "This chapter has no text." unless the whole book has none. Spine indices are never renumbered:
 * positions, bookmarks, quotes, search, playback and backups keep pointing at the same `chapterIndex`; only the
 * steps between chapters, where an open lands, and the numbers the reader *displays* change. "Textless" is
 * `charCount == 0`, the rule §14.1's flat contents and first open already use.
 *
 * The one textless item the reader does show is a leading cover page ([coverCandidate], confirmed by the ViewModel
 * once its picture decodes): like the front cover of a printed book it is reached by stepping back from the first
 * real chapter, never landed on by an open.
 */
internal object ReadableChapters {

    fun hasText(chapter: Chapter?): Boolean = chapter != null && chapter.charCount > 0

    /**
     * Spine 0 when it is textless and precedes the book's first text: the only place a cover page can be. Whether it
     * is one also needs a picture, which the ViewModel checks (EPUB image, else the extracted thumbnail).
     */
    fun coverCandidate(chapters: List<Chapter>): Int? =
        0.takeIf { chapters.isNotEmpty() && !hasText(chapters[0]) && chapters.any(::hasText) }

    /** Whether the reader may show [index]: a chapter with text, or the confirmed [cover]. */
    fun canShow(chapters: List<Chapter>, index: Int, cover: Int?): Boolean =
        hasText(chapters.getOrNull(index)) || (cover != null && index == cover && index in chapters.indices)

    /**
     * The nearest chapter before [from] with text; before the first one, the [cover] page if there is one. Null when
     * [from] is where the book starts (the cover itself, or the first text of a book without one).
     */
    fun previous(chapters: List<Chapter>, from: Int, cover: Int? = null): Int? =
        (minOf(from, chapters.size) - 1 downTo 0).firstOrNull { hasText(chapters[it]) }
            ?: cover?.takeIf { it < from && it in chapters.indices }

    /** The nearest chapter after [from] with text, or null when [from] is where the book's text ends. */
    fun next(chapters: List<Chapter>, from: Int): Int? =
        ((from + 1).coerceAtLeast(0) until chapters.size).firstOrNull { hasText(chapters[it]) }

    /**
     * Where an open of [index] should land: [index] itself when it has text, else the nearest readable chapter,
     * forward first (a blank cover opens chapter 1), then backward (a blank trailing page opens the last real chapter).
     * A book with no text at all keeps [index], the only case that shows "This chapter has no text."
     */
    fun landing(chapters: List<Chapter>, index: Int): Int =
        if (hasText(chapters.getOrNull(index))) index else next(chapters, index) ?: previous(chapters, index) ?: index

    /** [landing] for a position: a redirected load starts at the top of the chapter it lands in. */
    fun landing(chapters: List<Chapter>, index: Int, charOffset: Int): Pair<Int, Int> {
        val target = landing(chapters, index)
        return target to if (target == index) charOffset else 0
    }

    /** Where Play starts while the [cover] page is shown: the first sentence of the first real chapter after it. */
    fun playStartFromCover(chapters: List<Chapter>, shown: Int, cover: Int?): SegmentRef? =
        if (cover == null || shown != cover) null else next(chapters, cover)?.let { SegmentRef(it, 0) }

    /**
     * The 1-based number the reader shows for [index]: its place among the chapters with text, so a cover-first book
     * reads "Chapter 1 of 12" on spine 1. A textless index (only ever shown in a book with no text at all) keeps its
     * spine number there; elsewhere it takes the number of the last text before it.
     */
    fun displayNumber(chapters: List<Chapter>, index: Int): Int {
        if (chapters.none(::hasText)) return index + 1
        val upTo = minOf(index, chapters.lastIndex)
        return (0..upTo).count { hasText(chapters[it]) }.coerceAtLeast(1)
    }

    /** How many chapters the reader counts: those with text, or every spine item in a book with none. */
    fun displayTotal(chapters: List<Chapter>): Int = chapters.count(::hasText).takeIf { it > 0 } ?: chapters.size
}
