package app.dinle.ui.reader

import app.dinle.core.epub.BookIndexer
import app.dinle.core.epub.RawBlock
import app.dinle.core.model.BlockKind
import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderAnchorsTest {
    // Block 0: "Title" [0,5). Block 1 starts at 6: two segments. Block 2 starts after.
    private val chapter = BookIndexer.assemble(
        chapterIndex = 0,
        raw = listOf(
            RawBlock(BlockKind.HEADING, "Title"),
            RawBlock(BlockKind.PARAGRAPH, "Mr. Smith arrived at 5 p.m. on Friday. He left the house."),
            RawBlock(BlockKind.PARAGRAPH, "Another paragraph here."),
        ),
        language = BookLanguage.EN,
    )
    private val secondSentence = chapter.segments.first { chapter.text.substring(it.start, it.end) == "He left the house." }

    @Test
    fun noCachedLayoutAnchorsToFirstSegmentOfBlock() =
        assertEquals(chapter.blocks[1].start, viewportAnchorOffset(chapter, firstBlock = 1, lineStartInBlock = null))

    @Test
    fun lineStartInsideSegmentAnchorsToSegmentStart() {
        val midSentence = secondSentence.start + 3 - chapter.blocks[1].start
        assertEquals(secondSentence.start, viewportAnchorOffset(chapter, 1, midSentence))
    }

    @Test
    fun outOfRangeBlockFallsBackToZero() = assertEquals(0, viewportAnchorOffset(chapter, 9, null))

    @Test
    fun blockIndexAtFindsContainingBlock() {
        assertEquals(0, blockIndexAt(chapter, 0))
        assertEquals(0, blockIndexAt(chapter, 5)) // the '\n' separator belongs to the previous block
        assertEquals(1, blockIndexAt(chapter, 6))
        assertEquals(2, blockIndexAt(chapter, chapter.text.length))
    }

    @Test
    fun restoreSnapsToSegmentStartInsideItsBlock() {
        val target = restoreTarget(chapter, secondSentence.start + 4)
        assertEquals(RestoreTarget(1, secondSentence.start - chapter.blocks[1].start), target)
    }

    @Test
    fun anchorThenRestoreRoundTrips() {
        val anchor = viewportAnchorOffset(chapter, 1, secondSentence.start + 2 - chapter.blocks[1].start)
        val target = restoreTarget(chapter, anchor)
        assertEquals(anchor, chapter.blocks[target.blockIndex].start + target.localOffset)
    }
}
