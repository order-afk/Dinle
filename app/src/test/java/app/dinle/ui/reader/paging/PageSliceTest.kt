package app.dinle.ui.reader.paging

import app.dinle.core.model.BlockKind.HEADING
import app.dinle.core.model.BlockKind.PARAGRAPH
import org.junit.Assert.assertEquals
import org.junit.Test

class PageSliceTest {
    private val slices = listOf(PageSlice(0, 10), PageSlice(10, 25), PageSlice(25, 40))

    @Test fun pageIndexForBoundaries() {
        assertEquals(0, slices.pageIndexFor(-5))
        assertEquals(0, slices.pageIndexFor(0))
        assertEquals(0, slices.pageIndexFor(9))
        assertEquals(1, slices.pageIndexFor(10))
        assertEquals(1, slices.pageIndexFor(24))
        assertEquals(2, slices.pageIndexFor(25))
        assertEquals(2, slices.pageIndexFor(39))
        assertEquals(2, slices.pageIndexFor(40)) // the text end
        assertEquals(2, slices.pageIndexFor(1_000))
    }

    @Test fun pageIndexForDegenerateLists() {
        assertEquals(0, emptyList<PageSlice>().pageIndexFor(3))
        assertEquals(0, listOf(PageSlice(0, 0)).pageIndexFor(0))
        assertEquals(0, listOf(PageSlice(0, 0)).pageIndexFor(5))
        assertEquals(0, listOf(PageSlice(0, 7)).pageIndexFor(-1))
    }

    @Test fun pageIndexForEveryOffsetMatchesALinearScan() {
        val many = (0 until 50).map { PageSlice(it * 3, it * 3 + 3) }
        for (x in 0 until 150) assertEquals(x / 3, many.pageIndexFor(x))
    }

    @Test fun fragmentsOfASplitBlockCarryTheirFlags() {
        // Block 0: a one-line heading; block 1: 25 lines; block 2: one line.
        val chapter = chapterOf(HEADING to "Title.", PARAGRAPH to words(50), PARAGRAPH to "End.")
        val p = chapter.blocks[1].start
        val q = chapter.blocks[2].start
        val slices = paginateChecked(chapter, PageGeometry(textColumnWidthPx = 100, pageHeightPx = 200f, blockGapPx = 10f))
        assertEquals(listOf(0, p + 80, p + 180), slices.map { it.startCharOffset })

        assertEquals(
            listOf(PageFragment(0, 0, 6, isBlockStart = true, isBlockEnd = true), PageFragment(1, p, p + 80, isBlockStart = true, isBlockEnd = false)),
            pageFragments(chapter, slices[0]),
        )
        assertEquals(listOf(PageFragment(1, p + 80, p + 180, isBlockStart = false, isBlockEnd = false)), pageFragments(chapter, slices[1]))
        assertEquals(
            listOf(PageFragment(1, p + 180, p + 249, isBlockStart = false, isBlockEnd = true), PageFragment(2, q, q + 4, isBlockStart = true, isBlockEnd = true)),
            pageFragments(chapter, slices[2]),
        )
    }

    @Test fun fragmentsSkipAbsorbedSeparatorsAndEmptySlices() {
        val chapter = chapterOf(PARAGRAPH to "One.", PARAGRAPH to "Two.", prefix = "  ", separator = "\n\n")
        // A slice holding only the separator after block 0 has nothing to draw.
        assertEquals(emptyList<PageFragment>(), pageFragments(chapter, PageSlice(6, 8)))
        assertEquals(emptyList<PageFragment>(), pageFragments(chapter, PageSlice(0, 0)))
        assertEquals(
            listOf(PageFragment(0, 2, 6, isBlockStart = true, isBlockEnd = true), PageFragment(1, 8, 12, isBlockStart = true, isBlockEnd = true)),
            pageFragments(chapter, PageSlice(0, chapter.text.length)),
        )
        // Fragment text is exactly the block text the page draws.
        val f = pageFragments(chapter, PageSlice(7, 10)).single()
        assertEquals(PageFragment(1, 8, 10, isBlockStart = true, isBlockEnd = false), f)
        assertEquals("Tw", chapter.text.substring(f.start, f.end))
    }
}
