package app.dinle.core.cast

/** A character or cue range inside one sentence, with the voice it is read in. Offsets are display offsets. */
data class VoicedRange(val start: Int, val end: Int, val voiceId: Int, val isSpeakerCue: Boolean = false)

/**
 * One piece of a sentence as it will be synthesized: [start, end) of the display text in voice [voiceId]. [cues] are
 * the spoken speaker cues inside it (display offsets), kept through merging so synthesis can say "KING." as a word.
 */
data class CastSlice(
    val start: Int,
    val end: Int,
    val voiceId: Int,
    val isSpeakerCue: Boolean = false,
    val cues: List<IntRange> = emptyList(),
)

/**
 * v1.5.0 spec §2.6: splits one sentence into the pieces the engine reads, in order. Text outside every range is
 * narration; a cue is read by the narrator or dropped when [skipCues]; pieces in the same voice join when only punctuation or space stands between them (so a
 * spoken cue merges with the narration around it); pieces with no letter or digit are dropped. Display text is only
 * read, never changed.
 */
object CastSlices {
    fun slice(
        text: CharSequence,
        segmentStart: Int,
        segmentEnd: Int,
        ranges: List<VoicedRange>,
        narratorVoice: Int,
        skipCues: Boolean,
    ): List<CastSlice> {
        val raw = ArrayList<CastSlice>()
        var cursor = segmentStart
        for (r in ranges.sortedBy { it.start }) {
            val s = r.start.coerceIn(cursor, segmentEnd)
            val e = r.end.coerceIn(s, segmentEnd)
            if (e <= s) continue
            if (s > cursor) raw += CastSlice(cursor, s, narratorVoice)
            if (r.isSpeakerCue) {
                if (!skipCues) raw += CastSlice(s, e, narratorVoice, isSpeakerCue = true, cues = listOf(s until e))
            } else {
                raw += CastSlice(s, e, r.voiceId)
            }
            cursor = e
        }
        if (cursor < segmentEnd) raw += CastSlice(cursor, segmentEnd, narratorVoice)
        // Pieces with no letter or digit are not read; same-voice pieces with only such text between them join, so
        // “Gel,” “hemen gel.” is one call, not two with a speaker gap.
        val merged = ArrayList<CastSlice>()
        for (slice in raw.filter { CastText.hasLetterOrDigit(text, it.start, it.end) }) {
            val last = merged.lastOrNull()
            if (last != null && last.voiceId == slice.voiceId && !CastText.hasLetterOrDigit(text, last.end, slice.start)) {
                merged[merged.lastIndex] =
                    CastSlice(last.start, slice.end, last.voiceId, last.isSpeakerCue && slice.isSpeakerCue, last.cues + slice.cues)
            } else {
                merged += slice
            }
        }
        return merged
    }
}
