package app.dinle.ui.reader

import app.dinle.core.epub.TocNavigation
import app.dinle.core.model.Chapter
import app.dinle.core.model.SegmentRef
import app.dinle.ui.reader.paging.PagerPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    // --- Cover page (spine 0 textless, with a picture: cover = 0) -------------------------------------------------

    private val cover = 0

    @Test fun onlyALeadingTextlessItemCanBeTheCover() {
        assertEquals(0, ReadableChapters.coverCandidate(coverFirst))
        assertNull(ReadableChapters.coverCandidate(book(100, 0, 200)))
        assertNull(ReadableChapters.coverCandidate(book(0, 0)))
        assertNull(ReadableChapters.coverCandidate(emptyList()))
    }

    @Test fun backwardFromTheFirstRealChapterReachesTheCover() {
        assertEquals(cover, ReadableChapters.previous(coverFirst, 1, cover))
        // Pages mode: page 1 of spine 1 gets a previous page again; Scroll mode: "Previous chapter" shows.
        val pages = PagerPages(hasPrevious = ReadableChapters.previous(coverFirst, 1, cover) != null, sliceCount = 5)
        assertTrue(pages.isPreviousSentinel(0))
        assertEquals(1, pages.pagerPageOf(0))
    }

    @Test fun backwardFromTheCoverIsBlocked() {
        assertNull(ReadableChapters.previous(coverFirst, cover, cover))
        assertFalse(PagerPages(hasPrevious = false, sliceCount = 1).isPreviousSentinel(0))
    }

    @Test fun forwardFromTheCoverReturnsToTheFirstRealChapter() {
        assertEquals(1, ReadableChapters.next(coverFirst, cover))
    }

    @Test fun withACoverTextlessItemsAfterItAreStillSkipped() {
        assertEquals(2, ReadableChapters.previous(coverFirst, 4, cover))
        assertEquals(4, ReadableChapters.next(coverFirst, 2))
        assertNull(ReadableChapters.next(coverFirst, 4))
        // The cover is reached only from the first real chapter, never jumped to from further on.
        assertEquals(1, ReadableChapters.previous(coverFirst, 2, cover))
    }

    @Test fun onlyTheConfirmedCoverIsShowable() {
        assertTrue(ReadableChapters.canShow(coverFirst, 0, cover))
        assertFalse(ReadableChapters.canShow(coverFirst, 0, null))
        assertFalse(ReadableChapters.canShow(coverFirst, 3, cover))
        assertTrue(ReadableChapters.canShow(coverFirst, 2, null))
    }

    @Test fun firstOpenStillLandsOnTheFirstRealChapter() {
        val tree = TocNavigation.contentsTree(coverFirst, emptyList())
        assertEquals(1 to 0, TocNavigation.firstOpenPosition(coverFirst, tree))
        // An open never lands on the cover, even a saved position on spine 0.
        assertEquals(1 to 0, ReadableChapters.landing(coverFirst, 0, 0))
    }

    @Test fun playOnTheCoverStartsAtTheFirstRealChapter() {
        assertEquals(SegmentRef(1, 0), ReadableChapters.playStartFromCover(coverFirst, shown = 0, cover = cover))
        // Anywhere else the §3.1 resolution decides, as before.
        assertNull(ReadableChapters.playStartFromCover(coverFirst, shown = 1, cover = cover))
        assertNull(ReadableChapters.playStartFromCover(coverFirst, shown = 0, cover = null))
    }

    // --- Displayed chapter numbers --------------------------------------------------------------------------------

    @Test fun aLeadingCoverIsNotCounted() {
        val mobyDick = book(0, *IntArray(12) { 1000 + it })
        assertEquals(1, ReadableChapters.displayNumber(mobyDick, 1))
        assertEquals(12, ReadableChapters.displayNumber(mobyDick, 12))
        assertEquals(12, ReadableChapters.displayTotal(mobyDick))
        // The spine indices behind the numbers are untouched.
        assertEquals(listOf(0, 1, 12), listOf(mobyDick[0].index, mobyDick[1].index, mobyDick[12].index))
    }

    @Test fun textlessItemsInTheMiddleAreNotCounted() {
        // spine 0 cover, 1, 2 text, 3 blank, 4 text, 5 blank: three chapters, numbered 1, 2, 3.
        assertEquals(listOf(1, 2, 3), listOf(1, 2, 4).map { ReadableChapters.displayNumber(coverFirst, it) })
        assertEquals(3, ReadableChapters.displayTotal(coverFirst))
    }

    @Test fun ordinaryBooksKeepTheirSpineNumbers() {
        val plain = book(100, 200, 300)
        assertEquals(listOf(1, 2, 3), plain.indices.map { ReadableChapters.displayNumber(plain, it) })
        assertEquals(3, ReadableChapters.displayTotal(plain))
    }

    @Test fun aBookWithNoTextCountsEverySpineItem() {
        val blank = book(0, 0, 0)
        assertEquals(listOf(1, 2, 3), blank.indices.map { ReadableChapters.displayNumber(blank, it) })
        assertEquals(3, ReadableChapters.displayTotal(blank))
    }
}
