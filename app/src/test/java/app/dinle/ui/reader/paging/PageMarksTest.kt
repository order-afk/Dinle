package app.dinle.ui.reader.paging

import app.dinle.core.epub.BookIndexer
import app.dinle.core.epub.RawBlock
import app.dinle.core.model.BlockKind
import app.dinle.core.model.BookLanguage
import app.dinle.ui.reader.BlockMarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PageMarksTest {
    private val chapter = BookIndexer.assemble(
        chapterIndex = 0,
        raw = listOf(RawBlock(BlockKind.PARAGRAPH, "Alpha beta gamma. Delta epsilon zeta. Eta theta iota.")),
        language = BookLanguage.EN,
    )
    private val delta = chapter.segments[1]
    private val cut = delta.start + 4
    private val first = PageFragment(0, 0, cut, isBlockStart = true, isBlockEnd = false)
    private val second = PageFragment(0, cut, chapter.blocks[0].end, isBlockStart = false, isBlockEnd = true)

    @Test
    fun playingSentenceSplitAcrossPagesIsMarkedOnBoth() {
        val a = fragmentMarks(chapter, first, delta, listening = true, selected = null, savedStarts = emptySet())
        val b = fragmentMarks(chapter, second, delta, listening = true, selected = null, savedStarts = emptySet())
        assertEquals(delta.start until cut, a.playing)
        assertEquals(0 until (delta.end - cut), b.playing)
        assertNull(a.spoken)
    }

    @Test
    fun pausedSentenceIsAnUnderlineAndSelectionIsClipped() {
        val eta = chapter.segments[2]
        val m = fragmentMarks(chapter, second, delta, listening = false, selected = eta, savedStarts = emptySet())
        assertNull(m.playing)
        assertEquals(0 until (delta.end - cut), m.spoken)
        assertEquals((eta.start - cut) until (eta.end - cut), m.selected)
    }

    @Test
    fun savedSentenceFoundByItsStartEvenWhenItStartedOnThePreviousPage() {
        val m = fragmentMarks(chapter, second, null, listening = false, selected = null, savedStarts = setOf(delta.start))
        assertEquals(listOf(0 until (delta.end - cut)), m.saved)
    }

    @Test
    fun nothingToMarkIsNone() {
        val alpha = chapter.segments[0]
        assertSame(BlockMarks.NONE, fragmentMarks(chapter, second, alpha, listening = true, selected = alpha, savedStarts = setOf(alpha.start)))
    }
}
