package app.dinle.ui.reader.paging

import app.dinle.core.epub.BookIndexer
import app.dinle.core.epub.RawBlock
import app.dinle.core.model.BlockKind
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.SegmentRef
import app.dinle.ui.reader.restoreTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModeLandingTest {
    private val chapter = BookIndexer.assemble(
        chapterIndex = 2,
        raw = List(5) { p ->
            RawBlock(BlockKind.PARAGRAPH, List(6) { s -> "Sentence $s of paragraph $p runs on for quite a few words." }.joinToString(" "))
        },
        language = BookLanguage.EN,
    )

    // 20 chars a line, 5 lines a page: every paragraph is split over several pages.
    private val slices = ChapterPaginator(FakeMeasurer()).paginate(chapter, PageGeometry(200, 100f, 10f))

    // ---- spec §10.2 edge case 1: switching VERTICAL ↔ HORIZONTAL while TTS plays ----

    @Test
    fun listeningSwitchLandsOnTheAudibleSentence() {
        val audible = chapter.segments[17]
        val anchor = chapter.segments[3].start
        val landing = modeSwitchAnchor(chapter, anchor, listening = true, current = SegmentRef(2, audible.index))
        assertEquals(audible.start, landing)
        // HORIZONTAL: the pager lands on the page showing the audible sentence's start.
        val page = slices[slices.pageIndexFor(landing)]
        assertTrue(audible.start >= page.startCharOffset && audible.start < page.endCharOffset)
        // VERTICAL: the restore target is that sentence (its block, its block-local start).
        val target = restoreTarget(chapter, landing)
        assertEquals(audible.blockIndex, target.blockIndex)
        assertEquals(audible.start - chapter.blocks[audible.blockIndex].start, target.localOffset)
    }

    @Test
    fun notListeningSwitchLandsOnTheAnchor() {
        val anchor = chapter.segments[3].start
        assertEquals(anchor, modeSwitchAnchor(chapter, anchor, listening = false, current = SegmentRef(2, 17)))
    }

    @Test
    fun voiceInAnotherChapterOrNowhereKeepsTheAnchor() {
        val anchor = chapter.segments[3].start
        assertEquals(anchor, modeSwitchAnchor(chapter, anchor, listening = true, current = SegmentRef(5, 17)))
        assertEquals(anchor, modeSwitchAnchor(chapter, anchor, listening = true, current = null))
        assertEquals(anchor, modeSwitchAnchor(chapter, anchor, listening = true, current = SegmentRef(2, 999)))
    }

    // ---- spec §10.2 edge case 6: a HORIZONTAL long-press names the sentence by its chapter offset ----

    @Test
    fun longPressOnAFragmentThatStartsMidBlockMapsToTheRightSentence() {
        val (page, fragment) = slices.asSequence()
            .flatMap { s -> pageFragments(chapter, s).asSequence().map { s to it } }
            .first { (_, f) -> !f.isBlockStart && chapter.segments.any { it.start < f.start && it.end > f.start } }
        assertTrue(page.startCharOffset == fragment.start)
        val block = chapter.blocks[fragment.blockIndex]

        // A press on the fragment's first glyph: the sentence that began on the previous page.
        val carried = chapter.segments.first { it.start < fragment.start && it.end > fragment.start }
        val seg = segmentAtBlockOffset(chapter, fragment.blockIndex, blockLocalOffset(chapter, fragment, 0))
        assertEquals(carried.index, seg)
        // Bookmarks and quotes save seg.start: the chapter offset where that sentence starts, on the previous page.
        assertEquals(carried.start, chapter.segments[seg!!].start)
        assertTrue(carried.start < page.startCharOffset)

        // A press further down the fragment, inside a sentence that starts on this page.
        val onPage = chapter.segments.first { it.blockIndex == fragment.blockIndex && it.start >= fragment.start && it.start < fragment.end }
        val offsetInFragment = onPage.start - fragment.start + 2
        val hit = segmentAtBlockOffset(chapter, fragment.blockIndex, blockLocalOffset(chapter, fragment, offsetInFragment))
        assertEquals(onPage.index, hit)
        assertEquals(onPage.start, chapter.segments[hit!!].start)

        // Without the fragment's start the same layout offset would name an earlier sentence of the block.
        assertNotEquals(onPage.index, segmentAtBlockOffset(chapter, fragment.blockIndex, offsetInFragment))
        assertTrue(fragment.start > block.start)
    }

    @Test
    fun segmentAtBlockOffsetStaysInItsBlock() {
        assertEquals(0, segmentAtBlockOffset(chapter, 0, 0))
        assertNull(segmentAtBlockOffset(chapter, 99, 0))
        // Past the block's end the next sentence belongs to the next block: no sentence here.
        val block0 = chapter.blocks[0]
        assertNull(segmentAtBlockOffset(chapter, 0, block0.end - block0.start + 1))
    }

    // ---- the VERTICAL anchor read on a mode switch ----

    @Test
    fun lineAnchorPrefersTheFirstSentenceStartingOnTheLine() {
        val s1 = chapter.segments[1]
        // A line from inside sentence 0 to past the start of sentence 1.
        assertEquals(s1.start, lineAnchorOffset(chapter, s1.start - 5, s1.start + 10))
        // A line starting exactly on a sentence.
        assertEquals(s1.start, lineAnchorOffset(chapter, s1.start, s1.start + 20))
    }

    @Test
    fun lineInsideOneSentenceAnchorsOnThatSentence() {
        val s1 = chapter.segments[1]
        assertEquals(s1.start, lineAnchorOffset(chapter, s1.start + 3, s1.start + 10))
    }

    @Test
    fun restoreThenReadIsStable() {
        // A restore puts a sentence's first line at the gap; reading that line gives the sentence back.
        for (seg in chapter.segments) {
            val lineStart = (seg.start - 7).coerceAtLeast(chapter.blocks[seg.blockIndex].start)
            assertEquals(seg.start, lineAnchorOffset(chapter, lineStart, seg.start + 1))
        }
    }
}
