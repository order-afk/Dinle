package app.dinle.ui.reader

import app.dinle.core.model.ChapterText
import app.dinle.core.model.SegmentRef

/** The blocks of the displayed chapter that are on screen now. */
data class VisibleBlocks(val chapter: ChapterText, val blocks: IntRange) {
    operator fun contains(ref: SegmentRef): Boolean {
        if (ref.chapterIndex != chapter.chapterIndex) return false
        val block = chapter.segments.getOrNull(ref.segmentIndex)?.blockIndex ?: return false
        return block in blocks
    }
}

/**
 * §3.1 Play-button resolution, first match wins:
 * 1. [anchor], a segment the user tapped;
 * 2. [lastSpoken] (the audible or last audible segment, else a saved TTS position) if its block is visible,
 *    restarting that segment from its start;
 * 3. otherwise the [viewportAnchor].
 */
fun resolvePlayStart(
    anchor: SegmentRef?,
    lastSpoken: SegmentRef?,
    visibleBlocks: VisibleBlocks?,
    viewportAnchor: SegmentRef,
): SegmentRef = when {
    anchor != null -> anchor
    lastSpoken != null && visibleBlocks != null && lastSpoken in visibleBlocks -> lastSpoken
    else -> viewportAnchor
}
