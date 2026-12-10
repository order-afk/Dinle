package app.dinle.ui.reader

import app.dinle.core.model.Chapter

/**
 * v1.4.0 polish: reader navigation steps over textless spine items (an image-only cover, a blank separator page), so
 * nobody lands on "This chapter has no text." unless the whole book has none. Spine indices are never renumbered:
 * positions, bookmarks, quotes, playback and backups keep pointing at the same `chapterIndex`; only the steps between
 * chapters, and where an open lands, change. "Textless" is `charCount == 0`, the rule §14.1's flat contents and first
 * open already use.
 */
internal object ReadableChapters {

    fun hasText(chapter: Chapter?): Boolean = chapter != null && chapter.charCount > 0

    /** The nearest chapter before [from] with text, or null when [from] is where the book's text starts. */
    fun previous(chapters: List<Chapter>, from: Int): Int? =
        (minOf(from, chapters.size) - 1 downTo 0).firstOrNull { hasText(chapters[it]) }

    /** The nearest chapter after [from] with text, or null when [from] is where the book's text ends. */
    fun next(chapters: List<Chapter>, from: Int): Int? =
        ((from + 1).coerceAtLeast(0) until chapters.size).firstOrNull { hasText(chapters[it]) }

    /**
     * Where a load of [index] should land: [index] itself when it has text, else the nearest readable chapter, forward
     * first (a blank cover opens chapter 1), then backward (a blank trailing page opens the last real chapter). A book
     * with no text at all keeps [index], the only case that shows "This chapter has no text."
     */
    fun landing(chapters: List<Chapter>, index: Int): Int =
        if (hasText(chapters.getOrNull(index))) index else next(chapters, index) ?: previous(chapters, index) ?: index

    /** [landing] for a position: a redirected load starts at the top of the chapter it lands in. */
    fun landing(chapters: List<Chapter>, index: Int, charOffset: Int): Pair<Int, Int> {
        val target = landing(chapters, index)
        return target to if (target == index) charOffset else 0
    }
}
