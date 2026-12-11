package app.dinle.ui.reader.paging

import app.dinle.core.model.ChapterText
import app.dinle.core.model.TextSegment
import app.dinle.ui.reader.BlockMarks

/**
 * The marks of one page fragment, as the VERTICAL list computes them for a whole block (audible or paused sentence,
 * tap anchor, saved sentences), clipped to the fragment and in fragment-local offsets. A sentence split across two
 * pages is marked on both.
 */
fun fragmentMarks(
    chapter: ChapterText,
    fragment: PageFragment,
    spoken: TextSegment?,
    listening: Boolean,
    selected: TextSegment?,
    savedStarts: Set<Int>,
): BlockMarks {
    val spokenRange = spoken?.let { fragmentRange(it.start, it.end, fragment) }
    val selectedRange = selected?.let { fragmentRange(it.start, it.end, fragment) }
    val saved = if (savedStarts.isEmpty()) {
        emptyList()
    } else {
        chapter.segments.asSequence()
            .filter { it.blockIndex == fragment.blockIndex && it.start in savedStarts }
            .mapNotNull { fragmentRange(it.start, it.end, fragment) }
            .toList()
    }
    if (spokenRange == null && selectedRange == null && saved.isEmpty()) return BlockMarks.NONE
    return BlockMarks(
        playing = spokenRange.takeIf { listening },
        spoken = spokenRange.takeIf { !listening },
        selected = selectedRange,
        saved = saved,
    )
}
