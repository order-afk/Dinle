package app.dinle.core.cast

import org.junit.Assert.assertEquals
import org.junit.Test

class CastSlicesTest {
    private val narrator = 1

    private fun pieces(text: String, ranges: List<VoicedRange>, skipCues: Boolean = false): List<Pair<String, Int>> =
        CastSlices.slice(text, 0, text.length, ranges, narrator, skipCues).map { text.substring(it.start, it.end) to it.voiceId }

    private fun range(text: String, part: String, voice: Int, cue: Boolean = false): VoicedRange {
        val s = text.indexOf(part)
        return VoicedRange(s, s + part.length, voice, cue)
    }

    @Test
    fun aSentenceWithNoRangesIsOneNarratorSlice() {
        val text = "The rain went on."
        assertEquals(listOf(text to narrator), pieces(text, emptyList()))
    }

    @Test
    fun narrationAroundAQuoteIsReadByTheNarrator() {
        val text = "“I cannot stay,” said Elizabeth, rising."
        assertEquals(
            listOf("“I cannot stay,”" to 4, " said Elizabeth, rising." to narrator),
            pieces(text, listOf(range(text, "“I cannot stay,”", 4))),
        )
    }

    @Test
    fun aSpokenCueIsReadByTheNarrator() {
        val text = "HAMLET. To be, or not to be."
        val slices = pieces(text, listOf(range(text, "HAMLET.", 7, cue = true), range(text, "To be, or not to be.", 7)))
        assertEquals(listOf("HAMLET." to narrator, "To be, or not to be." to 7), slices)
    }

    @Test
    fun aSkippedCueIsDropped() {
        val text = "HAMLET. To be, or not to be."
        val slices = pieces(text, listOf(range(text, "HAMLET.", 7, cue = true), range(text, "To be, or not to be.", 7)), skipCues = true)
        assertEquals(listOf("To be, or not to be." to 7), slices)
    }

    @Test
    fun sameVoiceRangesSeparatedOnlyBySpaceJoin() {
        val text = "“Gel,” “hemen gel.”"
        val slices = CastSlices.slice(text, 0, text.length, listOf(range(text, "“Gel,”", 8), range(text, "“hemen gel.”", 8)), narrator, false)
        assertEquals(listOf(CastSlice(0, text.length, 8)), slices)
        val touching = CastSlices.slice(text, 0, text.length, listOf(VoicedRange(0, 7, 8), VoicedRange(7, text.length, 8)), narrator, false)
        assertEquals(listOf(CastSlice(0, text.length, 8)), touching)
    }

    @Test
    fun punctuationOnlyPiecesAreDropped() {
        val text = "“Go!” — “Now!”"
        assertEquals(listOf("“Go!”" to 5, "“Now!”" to 6), pieces(text, listOf(range(text, "“Go!”", 5), range(text, "“Now!”", 6))))
    }

    @Test
    fun sameVoiceRangesSeparatedByWordsStayApart() {
        val text = "“A,” he said. “B.”"
        val slices = pieces(text, listOf(range(text, "“A,”", 1), range(text, "“B.”", 1)))
        assertEquals(listOf(text to narrator), slices) // a narrator-voiced quote is simply narration
        val skipped = "MARCUS. Go. LUCIA. Stay."
        val cueSlices = pieces(
            skipped,
            listOf(range(skipped, "MARCUS.", 6, true), range(skipped, "Go.", 6), range(skipped, "LUCIA.", 6, true), range(skipped, "Stay.", 6)),
            skipCues = true,
        )
        assertEquals(listOf("Go." to 6, "Stay." to 6), cueSlices)
    }

    @Test
    fun rangesAreClippedToTheSentence() {
        val text = "One. “Two,” he said. Three."
        val start = text.indexOf("“Two")
        val end = text.indexOf(" Three")
        val slices = CastSlices.slice(text, start, end, listOf(VoicedRange(0, start + 6, 6)), narrator, false)
        assertEquals(listOf(CastSlice(start, start + 6, 6), CastSlice(start + 6, end, narrator)), slices)
    }

    @Test
    fun outOfOrderRangesAreSorted() {
        val text = "“A,” he said. “B.”"
        val slices = pieces(text, listOf(range(text, "“B.”", 6), range(text, "“A,”", 6)))
        assertEquals(listOf("“A,”" to 6, " he said. " to narrator, "“B.”" to 6), slices)
    }

    @Test
    fun spokenCueRangesAreKeptThroughMerging() {
        val text = "HAMLET. [Aside.] A little more than kin."
        val cue = range(text, "HAMLET.", 7, cue = true)
        val speech = range(text, "A little more than kin.", 7)
        val slices = CastSlices.slice(text, 0, text.length, listOf(cue, speech), narrator, skipCues = false)
        assertEquals(listOf(cue.start until cue.end), slices.first().cues) // merged with the narrator's aside
        assertEquals(emptyList<IntRange>(), slices.last().cues)
        assertEquals(emptyList<IntRange>(), CastSlices.slice(text, 0, text.length, listOf(cue, speech), narrator, skipCues = true).flatMap { it.cues })
    }
}
