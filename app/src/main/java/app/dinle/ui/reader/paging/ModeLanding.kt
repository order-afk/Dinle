package app.dinle.ui.reader.paging

import app.dinle.core.model.ChapterText
import app.dinle.core.model.SegmentRef

/*
 * v1.4 §3.1/§3.3: where a view lands when the page-flip mode changes, and how a press maps to a sentence. Pure, so
 * edge cases 1 and 6 of spec §10.2 are unit-tested.
 */

/**
 * The sentence at [localOffset] of block [blockIndex], or null when there is none in that block (a press in the
 * space after a block's last sentence). Shared by tap and long-press in both modes; in HORIZONTAL the offset comes
 * from `blockLocalOffset`, so a fragment that starts mid-block still names the right sentence.
 */
fun segmentAtBlockOffset(chapter: ChapterText, blockIndex: Int, localOffset: Int): Int? {
    val block = chapter.blocks.getOrNull(blockIndex) ?: return null
    val seg = chapter.segmentIndexAt(block.start + localOffset)
    if (seg < 0 || chapter.segments[seg].blockIndex != blockIndex) return null
    return seg
}

/**
 * Spec §3.1 "switching mode while playing": while listening, the new view lands on the audible sentence when it is
 * in the displayed chapter; otherwise (not playing, or the voice is in another chapter) on the reading [anchor].
 */
fun modeSwitchAnchor(chapter: ChapterText, anchor: Int, listening: Boolean, current: SegmentRef?): Int {
    if (!listening || current == null || current.chapterIndex != chapter.chapterIndex) return anchor
    return chapter.segments.getOrNull(current.segmentIndex)?.start ?: anchor
}

/**
 * The VERTICAL reading anchor for a line [lineStart, lineEnd) of the text: the first sentence that starts on the
 * line, else the sentence the line is in. It is the inverse of a restore (which puts a sentence's first line at the
 * restore gap), so switching VERTICAL → HORIZONTAL → VERTICAL does not creep upwards.
 */
fun lineAnchorOffset(chapter: ChapterText, lineStart: Int, lineEnd: Int): Int {
    val i = chapter.segmentIndexAt(lineStart)
    if (i < 0) return lineStart
    val seg = chapter.segments[i]
    if (seg.start >= lineStart) return seg.start
    val next = chapter.segments.getOrNull(i + 1)
    return if (next != null && next.start < lineEnd) next.start else seg.start
}
