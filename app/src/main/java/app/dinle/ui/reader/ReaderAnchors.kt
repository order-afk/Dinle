package app.dinle.ui.reader

import app.dinle.core.model.ChapterText

/** Where to put the viewport when a chapter opens: this block's line holding [localOffset] goes 48 dp below the top. */
data class RestoreTarget(val blockIndex: Int, val localOffset: Int)

/**
 * §3.1 viewport anchor as a pure function: [lineStartInBlock] is `getLineStart(getLineForVerticalPosition(scrollOffset))`
 * of the first visible block's cached layout, or null if none is cached yet (then: the block's first segment).
 * Returns the start offset of the anchored segment, which is what a ReadingPosition stores.
 */
fun viewportAnchorOffset(chapter: ChapterText, firstBlock: Int, lineStartInBlock: Int?): Int {
    val block = chapter.blocks.getOrNull(firstBlock) ?: return 0
    val offset = block.start + (lineStartInBlock ?: 0).coerceIn(0, block.end - block.start)
    return chapter.segments.getOrNull(chapter.segmentIndexAt(offset))?.start ?: block.start
}

/** Index of the block containing [charOffset] (or the last block starting before it); 0 for an empty chapter. */
fun blockIndexAt(chapter: ChapterText, charOffset: Int): Int {
    val blocks = chapter.blocks
    if (blocks.isEmpty()) return 0
    var lo = 0
    var hi = blocks.lastIndex
    while (lo < hi) {
        val mid = (lo + hi + 1) ushr 1
        if (blocks[mid].start <= charOffset) lo = mid else hi = mid - 1
    }
    return lo
}

/** A saved offset → the start of its segment (offsets are persisted, segment indices derived). */
fun restoreTarget(chapter: ChapterText, charOffset: Int): RestoreTarget {
    if (chapter.blocks.isEmpty()) return RestoreTarget(0, 0)
    val start = chapter.segments.getOrNull(chapter.segmentIndexAt(charOffset))?.start ?: charOffset
    val block = blockIndexAt(chapter, start)
    return RestoreTarget(block, (start - chapter.blocks[block].start).coerceAtLeast(0))
}
