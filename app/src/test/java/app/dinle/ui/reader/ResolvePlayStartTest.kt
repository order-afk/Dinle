package app.dinle.ui.reader

import app.dinle.core.model.Block
import app.dinle.core.model.BlockKind
import app.dinle.core.model.ChapterText
import app.dinle.core.model.SegmentRef
import app.dinle.core.model.TextSegment
import org.junit.Assert.assertEquals
import org.junit.Test

class ResolvePlayStartTest {
    // Chapter 3: blocks 0..4, two segments per block (segment s lives in block s / 2).
    private val chapter = ChapterText(
        chapterIndex = 3,
        text = "x".repeat(100),
        blocks = List(5) { Block(it, BlockKind.PARAGRAPH, it * 20, it * 20 + 19) },
        segments = List(10) { TextSegment(it, it / 2, it * 10, it * 10 + 9, "s$it") },
    )
    private val viewportAnchor = SegmentRef(3, 4)
    private val visible = VisibleBlocks(chapter, 2..3) // segments 4..7

    @Test
    fun aTappedSegmentWinsOverEverything() {
        assertEquals(SegmentRef(3, 9), resolvePlayStart(SegmentRef(3, 9), SegmentRef(3, 5), visible, viewportAnchor))
    }

    @Test
    fun aVisibleLastSpokenSegmentRestarts() {
        assertEquals(SegmentRef(3, 7), resolvePlayStart(null, SegmentRef(3, 7), visible, viewportAnchor))
    }

    @Test
    fun aLastSpokenSegmentScrolledAwayLosesToTheViewport() {
        assertEquals(viewportAnchor, resolvePlayStart(null, SegmentRef(3, 1), visible, viewportAnchor))
        assertEquals(viewportAnchor, resolvePlayStart(null, SegmentRef(3, 8), visible, viewportAnchor))
    }

    @Test
    fun aLastSpokenSegmentInAnotherChapterIsNeverVisible() {
        assertEquals(viewportAnchor, resolvePlayStart(null, SegmentRef(2, 5), visible, viewportAnchor))
    }

    @Test
    fun withNothingSpokenOrUnknownViewportTheAnchorIsUsed() {
        assertEquals(viewportAnchor, resolvePlayStart(null, null, visible, viewportAnchor))
        assertEquals(viewportAnchor, resolvePlayStart(null, SegmentRef(3, 5), null, viewportAnchor))
    }

    @Test
    fun anOutOfRangeSegmentIsNotVisible() {
        assertEquals(viewportAnchor, resolvePlayStart(null, SegmentRef(3, 42), visible, viewportAnchor))
    }
}
