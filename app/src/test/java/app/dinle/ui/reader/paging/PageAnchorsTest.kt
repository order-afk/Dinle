package app.dinle.ui.reader.paging

import app.dinle.core.epub.BookIndexer
import app.dinle.core.epub.RawBlock
import app.dinle.core.model.BlockKind
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.ChapterText
import app.dinle.core.model.TextSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageAnchorsTest {
    private val chapter = BookIndexer.assemble(
        chapterIndex = 0,
        raw = listOf(
            RawBlock(BlockKind.HEADING, "Title"),
            RawBlock(BlockKind.PARAGRAPH, "Alpha beta gamma. Delta epsilon zeta. Eta theta iota."),
            RawBlock(BlockKind.PARAGRAPH, "Kappa lambda mu. Nu xi omicron."),
        ),
        language = BookLanguage.EN,
    )

    private fun seg(prefix: String): TextSegment = chapter.segments.first { chapter.text.substring(it.start, it.end).startsWith(prefix) }

    private val alpha = seg("Alpha")
    private val delta = seg("Delta")
    private val eta = seg("Eta")
    private val kappa = seg("Kappa")

    @Test
    fun firstSentenceStartingOnThePage() {
        // The page starts inside "Delta …": the first sentence that starts on it is "Eta …".
        assertEquals(eta.start, firstSentenceStartOn(chapter, PageSlice(delta.start + 3, chapter.text.length)))
        // A page starting exactly on a sentence anchors on it.
        assertEquals(delta.start, firstSentenceStartOn(chapter, PageSlice(delta.start, chapter.text.length)))
    }

    @Test
    fun pageInsideOneSentenceAnchorsOnThePageStart() {
        val page = PageSlice(delta.start + 1, delta.end - 1)
        assertEquals(page.startCharOffset, firstSentenceStartOn(chapter, page))
    }

    @Test
    fun pageAfterTheLastSentenceAnchorsOnThePageStart() {
        val page = PageSlice(chapter.text.length - 1, chapter.text.length)
        assertEquals(page.startCharOffset, firstSentenceStartOn(chapter, page))
    }

    @Test
    fun splitSentenceIsOnBothPages() {
        val cut = delta.start + 4
        assertTrue(segmentOnPage(chapter, delta.index, PageSlice(0, cut)))
        assertTrue(segmentOnPage(chapter, delta.index, PageSlice(cut, chapter.text.length)))
        assertFalse(segmentOnPage(chapter, alpha.index, PageSlice(cut, chapter.text.length)))
        assertFalse(segmentOnPage(chapter, 99, PageSlice(0, chapter.text.length)))
    }

    @Test
    fun pageBlocksSpanTheFragments() {
        assertEquals(1..2, pageBlocks(chapter, PageSlice(delta.start, kappa.end)))
        assertTrue(pageBlocks(chapter, PageSlice(0, 0)).isEmpty())
    }

    @Test
    fun settleKeepsAnAnchorThatIsOnThePage() {
        val slices = listOf(PageSlice(0, delta.start + 4), PageSlice(delta.start + 4, chapter.text.length))
        // Landing on page 1 for an anchor inside it keeps the exact anchor (no creep on re-pagination).
        assertEquals(eta.start, anchorAfterSettle(chapter, slices, 1, eta.start))
        // The chapter end (openChapterAtEnd) stays the chapter end on the last page.
        assertEquals(chapter.text.length, anchorAfterSettle(chapter, slices, 1, chapter.text.length))
    }

    @Test
    fun settleOnAnotherPageReanchorsOnItsFirstSentence() {
        val slices = listOf(PageSlice(0, delta.start + 4), PageSlice(delta.start + 4, chapter.text.length))
        assertEquals(eta.start, anchorAfterSettle(chapter, slices, 1, alpha.start))
        assertEquals(0, anchorAfterSettle(chapter, slices, 0, kappa.start))
        assertEquals(kappa.start, anchorAfterSettle(chapter, slices, 7, kappa.start)) // no such page: unchanged
    }

    @Test
    fun followTargetsTheAudibleSentencesPage() {
        val slices = listOf(PageSlice(0, delta.start), PageSlice(delta.start, kappa.start), PageSlice(kappa.start, chapter.text.length))
        assertEquals(2, followTargetPage(slices, kappa.start, currentPage = 0))
        assertNull("same page: no scroll", followTargetPage(slices, eta.start, currentPage = 1))
        assertNull("nothing audible here", followTargetPage(slices, null, currentPage = 1))
        // On a sentinel (no slice index) the audible page is always a target.
        assertEquals(1, followTargetPage(slices, delta.start, currentPage = -1))
    }

    @Test
    fun fragmentRangeClipsToTheFragment() {
        val block = chapter.blocks[1]
        val cut = delta.start + 4
        val first = PageFragment(1, block.start, cut, isBlockStart = true, isBlockEnd = false)
        val second = PageFragment(1, cut, block.end, isBlockStart = false, isBlockEnd = true)
        assertEquals((delta.start - block.start) until (cut - block.start), fragmentRange(delta.start, delta.end, first))
        assertEquals(0 until (delta.end - cut), fragmentRange(delta.start, delta.end, second))
        assertNull(fragmentRange(alpha.start, alpha.end, second))
    }

    @Test
    fun blockLocalOffsetOfAFragmentThatStartsMidBlock() {
        val block = chapter.blocks[1]
        val cut = eta.start
        val fragment = PageFragment(1, cut, block.end, isBlockStart = false, isBlockEnd = true)
        assertEquals(cut - block.start + 2, blockLocalOffset(chapter, fragment, 2))
        // A layout offset past the fragment's text (press after its last glyph) is clamped to it.
        assertEquals(block.end - block.start, blockLocalOffset(chapter, fragment, 999))
    }

    @Test
    fun reflowLandsOnThePageHoldingTheAnchor() {
        val long = longChapter()
        val narrow = paginateChecked(long, PageGeometry(textColumnWidthPx = 200, pageHeightPx = 100f, blockGapPx = 10f))
        val wide = paginateChecked(long, PageGeometry(textColumnWidthPx = 400, pageHeightPx = 160f, blockGapPx = 10f))
        assertTrue("several pages each way", narrow.size > 3 && wide.size > 3)
        for (from in listOf(narrow, wide)) {
            val to = if (from === narrow) wide else narrow
            for (page in from.indices) {
                // The anchor a settled page gives, re-paginated (font, size, rotation): its page holds it, and
                // settling there keeps it, so the reading place never moves.
                val anchor = firstSentenceStartOn(long, from[page])
                val landed = to.pageIndexFor(anchor)
                assertTrue("$anchor on landed page ${to[landed]}", anchor >= to[landed].startCharOffset && anchor < to[landed].endCharOffset)
                assertEquals(anchor, anchorAfterSettle(long, to, landed, anchor))
            }
        }
    }

    private fun longChapter(): ChapterText = BookIndexer.assemble(
        chapterIndex = 0,
        raw = List(6) { p ->
            RawBlock(BlockKind.PARAGRAPH, List(5) { s -> "Sentence $s of paragraph $p goes on for a while here." }.joinToString(" "))
        },
        language = BookLanguage.EN,
    )
}
