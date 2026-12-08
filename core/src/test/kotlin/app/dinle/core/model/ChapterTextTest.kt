package app.dinle.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterTextTest {

    private fun seg(index: Int, start: Int, end: Int): TextSegment =
        TextSegment(index = index, blockIndex = 0, start = start, end = end, speakText = "")

    // Segments [0,10) [10,20) then a gap (the block separator) and [25,40).
    private val chapter = ChapterText(
        chapterIndex = 0,
        text = "x".repeat(40),
        blocks = emptyList(),
        segments = listOf(seg(0, 0, 10), seg(1, 10, 20), seg(2, 25, 40)),
    )

    @Test
    fun emptySegmentsReturnMinusOne() {
        val empty = ChapterText(0, "", emptyList(), emptyList())
        assertEquals(-1, empty.segmentIndexAt(0))
        assertEquals(-1, empty.segmentIndexAt(5))
    }

    @Test
    fun offsetInsideSegmentReturnsThatSegment() {
        assertEquals(0, chapter.segmentIndexAt(0))
        assertEquals(0, chapter.segmentIndexAt(9))
        assertEquals(1, chapter.segmentIndexAt(10))
        assertEquals(1, chapter.segmentIndexAt(19))
        assertEquals(2, chapter.segmentIndexAt(39))
    }

    @Test
    fun offsetInGapReturnsNextSegment() {
        assertEquals(2, chapter.segmentIndexAt(20))
        assertEquals(2, chapter.segmentIndexAt(24))
    }

    @Test
    fun offsetBeyondEndReturnsLastSegment() {
        assertEquals(2, chapter.segmentIndexAt(40))
        assertEquals(2, chapter.segmentIndexAt(10_000))
    }

    @Test
    fun negativeOffsetReturnsFirstSegment() {
        assertEquals(0, chapter.segmentIndexAt(-1))
    }
}
