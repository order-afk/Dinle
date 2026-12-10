package app.dinle.ui.reader

import app.dinle.core.model.Chapter
import app.dinle.ui.reader.paging.PagerPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * v1.4.0 polish: reader navigation steps over textless spine items without renumbering them. Pages mode asks
 * [ReadableChapters.previous] / [ReadableChapters.next] for its sentinels, Scroll mode for its "Previous chapter" link
 * and next-chapter card, and every load goes through [ReadableChapters.landing].
 */
class ReadableChaptersTest {
    private fun book(vararg chars: Int): List<Chapter> {
        var start = 0
        return chars.mapIndexed { i, n -> Chapter(i, "c$i.xhtml", "Chapter ${i + 1}", n, start).also { start += n } }
    }

    // spine 0 a blank cover, 1 and 2 text, 3 a blank separator, 4 text, 5 a blank back cover.
    private val coverFirst = book(0, 1200, 800, 0, 950, 0)

    @Test fun blankCoverBlocksBackwardFromTheFirstRealChapter() {
        assertNull(ReadableChapters.previous(coverFirst, 1))
        // Pages mode: no previous sentinel, so page 1 cannot be swiped back past.
        val pages = PagerPages(hasPrevious = ReadableChapters.previous(coverFirst, 1) != null, sliceCount = 5)
        assertFalse(pages.isPreviousSentinel(0))
        assertEquals(0, pages.pagerPageOf(0))
        // Scroll mode: the same null hides the "Previous chapter" link.
    }

    @Test fun backwardSkipsAnIntermediateBlankChapter() {
        assertEquals(2, ReadableChapters.previous(coverFirst, 4))
        assertEquals(1, ReadableChapters.previous(coverFirst, 2))
    }

    @Test fun forwardSkipsAnIntermediateBlankChapter() {
        assertEquals(4, ReadableChapters.next(coverFirst, 2))
        assertEquals(2, ReadableChapters.next(coverFirst, 1))
        assertEquals(1, ReadableChapters.next(coverFirst, 0))
    }

    @Test fun trailingBlankChaptersEndTheBook() {
        // Pages mode shows "The end" instead of a next sentinel; Scroll mode its end card.
        assertNull(ReadableChapters.next(coverFirst, 4))
        assertNull(ReadableChapters.next(coverFirst, 5))
    }

    @Test fun indicesAreNeverRenumbered() {
        // Each step returns a spine index, not a position among readable chapters.
        assertEquals(listOf(1, 2, 4), coverFirst.indices.filter { ReadableChapters.hasText(coverFirst[it]) })
        assertEquals(4, ReadableChapters.next(coverFirst, 3))
        assertEquals(2, ReadableChapters.previous(coverFirst, 3))
    }

    @Test fun openingOnABlankCoverLandsOnTheNextText() {
        assertEquals(1, ReadableChapters.landing(coverFirst, 0))
        assertEquals(4, ReadableChapters.landing(coverFirst, 3))
        // A saved offset belongs to the blank item: the redirected load starts at the top.
        assertEquals(1 to 0, ReadableChapters.landing(coverFirst, 0, 37))
    }

    @Test fun openingOnATrailingBlankFallsBackToTheLastText() {
        assertEquals(4, ReadableChapters.landing(coverFirst, 5))
        assertEquals(4 to 0, ReadableChapters.landing(coverFirst, 5, 12))
    }

    @Test fun readableChaptersOpenWhereAsked() {
        assertEquals(2, ReadableChapters.landing(coverFirst, 2))
        assertEquals(2 to 640, ReadableChapters.landing(coverFirst, 2, 640))
        assertEquals(2 to Int.MAX_VALUE, ReadableChapters.landing(coverFirst, 2, Int.MAX_VALUE))
    }

    @Test fun aBookWithNoTextAtAllKeepsItsIndex() {
        val blank = book(0, 0, 0)
        for (i in blank.indices) {
            assertEquals(i, ReadableChapters.landing(blank, i))
            assertNull(ReadableChapters.previous(blank, i))
            assertNull(ReadableChapters.next(blank, i))
        }
        assertEquals(1 to 5, ReadableChapters.landing(blank, 1, 5))
    }

    @Test fun ordinaryBooksAreUnchanged() {
        val plain = book(100, 200, 300)
        assertNull(ReadableChapters.previous(plain, 0))
        assertEquals(0, ReadableChapters.previous(plain, 1))
        assertEquals(2, ReadableChapters.next(plain, 1))
        assertNull(ReadableChapters.next(plain, 2))
        assertEquals(0, ReadableChapters.landing(plain, 0))
    }

    @Test fun outOfRangeIndicesAreSafe() {
        assertNull(ReadableChapters.previous(emptyList(), 0))
        assertNull(ReadableChapters.next(emptyList(), 0))
        assertEquals(0, ReadableChapters.landing(emptyList(), 0))
        assertEquals(4, ReadableChapters.previous(coverFirst, 99))
        assertEquals(1, ReadableChapters.next(coverFirst, -5))
    }
}
