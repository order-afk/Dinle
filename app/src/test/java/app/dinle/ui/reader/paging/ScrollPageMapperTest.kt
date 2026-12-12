package app.dinle.ui.reader.paging

import app.dinle.core.model.BlockKind
import app.dinle.core.model.TextSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollPageMapperTest {
    private val slices = listOf(PageSlice(0, 100), PageSlice(100, 250), PageSlice(250, 300))

    @Test
    fun pageIsTheSliceHoldingTheAnchor() {
        assertEquals(0, ScrollPageMapper.pageAt(slices, 0, atEnd = false))
        assertEquals(0, ScrollPageMapper.pageAt(slices, 99, atEnd = false))
        assertEquals(1, ScrollPageMapper.pageAt(slices, 100, atEnd = false))
        assertEquals(1, ScrollPageMapper.pageAt(slices, 249, atEnd = false))
        assertEquals(2, ScrollPageMapper.pageAt(slices, 250, atEnd = false))
    }

    @Test
    fun headerWithoutAnAnchorIsTheFirstPage() {
        assertEquals(0, ScrollPageMapper.pageAt(slices, null, atEnd = false))
    }

    @Test
    fun endOfChapterLocksTheLastPageEvenWhenItIsShort() {
        // The short last page never reaches the top of the viewport; at the end of the list it is still y / y.
        assertEquals(2, ScrollPageMapper.pageAt(slices, 120, atEnd = true))
        assertEquals(2, ScrollPageMapper.pageAt(slices, null, atEnd = true))
    }

    @Test
    fun noPageMapMeansNoPage() {
        assertNull(ScrollPageMapper.pageAt(emptyList(), 10, atEnd = false))
        assertNull(ScrollPageMapper.pageAt(emptyList(), 10, atEnd = true))
    }

    @Test
    fun rowShowsOnlyWithAtLeastTwoPages() {
        assertFalse(ScrollPageMapper.rowShown(null))
        assertFalse(ScrollPageMapper.rowShown(emptyList()))
        assertFalse(ScrollPageMapper.rowShown(listOf(PageSlice(0, 10))))
        assertTrue(ScrollPageMapper.rowShown(slices))
    }

    @Test
    fun landingIsTheFirstSentenceStartingOnThePage() {
        // Block "aaaa. bbbb. cccc." with one sentence split across pages 0 and 1.
        val base = chapterOf(BlockKind.PARAGRAPH to "aaaa. bbbb. cccc.")
        val chapter = base.copy(
            segments = listOf(
                TextSegment(0, 0, 0, 5, "aaaa."),
                TextSegment(1, 0, 6, 11, "bbbb."),
                TextSegment(2, 0, 12, 17, "cccc."),
            ),
        )
        val pages = listOf(PageSlice(0, 8), PageSlice(8, 17))
        assertEquals(0, ScrollPageMapper.landingOffset(chapter, pages, 0))
        // Page 1 starts inside "bbbb."; the first sentence starting on it is "cccc.".
        assertEquals(12, ScrollPageMapper.landingOffset(chapter, pages, 1))
        assertNull(ScrollPageMapper.landingOffset(chapter, pages, 2))
    }

    @Test
    fun landingRoundTripsToTheSamePage() {
        val chapter = chapterOf(BlockKind.PARAGRAPH to words(30), BlockKind.PARAGRAPH to words(30))
        val geometry = PageGeometry(textColumnWidthPx = 100, pageHeightPx = 100f, blockGapPx = 0f)
        val pages = paginateChecked(chapter, geometry)
        assertTrue(pages.size >= 3)
        pages.indices.forEach { p ->
            val landing = ScrollPageMapper.landingOffset(chapter, pages, p)
            assertEquals("page $p", p, ScrollPageMapper.pageAt(pages, landing, atEnd = false))
        }
    }

    @Test
    fun offsetMapsToItsBlockAndLocalOffset() {
        // Blocks: [0,4) "abcd", separator at 4, [5,9) "efgh".
        val chapter = chapterOf(BlockKind.PARAGRAPH to "abcd", BlockKind.PARAGRAPH to "efgh")
        assertEquals(ScrollTarget.TOP, ScrollPageMapper.targetFor(chapter, 0))
        assertEquals(ScrollTarget(0, 2), ScrollPageMapper.targetFor(chapter, 2))
        // The separator belongs to the next block's start.
        assertEquals(ScrollTarget(1, 0), ScrollPageMapper.targetFor(chapter, 4))
        assertEquals(ScrollTarget(1, 0), ScrollPageMapper.targetFor(chapter, 5))
        assertEquals(ScrollTarget(1, 3), ScrollPageMapper.targetFor(chapter, 8))
        // Past the end clamps into the last block.
        assertEquals(ScrollTarget(1, 4), ScrollPageMapper.targetFor(chapter, 50))
    }

    @Test
    fun chapterWithoutBlocksTargetsTheTop() {
        val chapter = chapterOf()
        assertTrue(ScrollPageMapper.targetFor(chapter, 10).isTop)
    }

    @Test
    fun unmeasuredBlockOffsetFollowsTheScrolledShare() {
        assertEquals(100, ScrollPageMapper.approxOffsetInBlock(100, 200, 0f, 1000))
        assertEquals(150, ScrollPageMapper.approxOffsetInBlock(100, 200, 500f, 1000))
        assertEquals(200, ScrollPageMapper.approxOffsetInBlock(100, 200, 2000f, 1000))
        assertEquals(100, ScrollPageMapper.approxOffsetInBlock(100, 200, -50f, 1000))
        // No height yet: the block start.
        assertEquals(100, ScrollPageMapper.approxOffsetInBlock(100, 200, 500f, 0))
    }

    @Test
    fun pixelOffsetIsTheInverseShare() {
        assertEquals(0, ScrollPageMapper.approxPixelOffset(0, 100, 800))
        assertEquals(400, ScrollPageMapper.approxPixelOffset(50, 100, 800))
        assertEquals(800, ScrollPageMapper.approxPixelOffset(150, 100, 800))
        assertEquals(0, ScrollPageMapper.approxPixelOffset(50, 0, 800))
    }
}

class ScrollJumpBackStateTest {
    @Test
    fun startsWithoutAWayBack() {
        assertNull(ScrollJumpBackState().backPage)
    }

    @Test
    fun longJumpRemembersWhereItLeft() {
        val s = ScrollJumpBackState().afterJump(from = 3, to = 40)
        assertEquals(3, s.backPage)
    }

    @Test
    fun shortJumpClearsTheWayBack() {
        val s = ScrollJumpBackState().afterJump(3, 40).afterJump(40, 41)
        assertNull(s.backPage)
    }

    @Test
    fun newJumpReplacesTheWayBack() {
        val s = ScrollJumpBackState().afterJump(3, 40).afterJump(40, 10)
        assertEquals(40, s.backPage)
    }

    @Test
    fun usingTheWayBackClearsIt() {
        val s = ScrollJumpBackState().afterJump(3, 40).afterReturn()
        assertNull(s.backPage)
    }

    @Test
    fun jumpWithoutAKnownStartRemembersNothing() {
        assertNull(ScrollJumpBackState().afterJump(from = null, to = 40).backPage)
    }

    @Test
    fun sameRuleAsPagesMode() {
        for (from in 0..6) for (to in 0..6) {
            assertEquals(
                "$from → $to",
                PageReturn.after(from, to)?.fromPage,
                ScrollJumpBackState().afterJump(from, to).backPage,
            )
        }
    }
}
