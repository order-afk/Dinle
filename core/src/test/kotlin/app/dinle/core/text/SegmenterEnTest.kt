package app.dinle.core.text

import app.dinle.core.model.BookLanguage
import app.dinle.core.model.MAX_SEGMENT_CHARS
import app.dinle.core.model.MIN_SEGMENT_CHARS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmenterEnTest {
    private val en = BookLanguage.EN

    private fun pieces(text: String): List<String> = Segmenter.split(text, en).map { text.substring(it.start, it.end) }

    @Test
    fun goldenCases() = assertGoldenSegments("segmenter_en.txt", en)

    @Test
    fun emptyTextHasNoSegments() = assertEquals(emptyList<Span>(), Segmenter.split("", en))

    @Test
    fun questionAndExclamationBreak() =
        assertEquals(listOf("Is it raining today?", "Yes, it is pouring!", "Take the umbrella."),
            pieces("Is it raining today? Yes, it is pouring! Take the umbrella."))

    @Test
    fun noBreakBeforeLowercase() = assertEquals(1, pieces("He bought apples, pears etc. and went home.").size)

    @Test
    fun shortPieceMergesIntoNext() =
        assertEquals(listOf("Yes. He went to the shop for milk."), pieces("Yes. He went to the shop for milk."))

    @Test
    fun longSentenceSplitsAtCommaWithinLimit() {
        val clause = "the quick brown fox jumps over the lazy dog"
        val text = List(10) { clause }.joinToString(", ") + "."
        val segs = pieces(text)
        assertTrue(segs.size > 1)
        segs.forEach { assertTrue("too long: ${it.length}", it.length <= MAX_SEGMENT_CHARS) }
        segs.dropLast(1).forEach { assertTrue(it.endsWith(",")) }
        assertEquals(text, segs.joinToString(" "))
    }

    @Test
    fun longSentenceWithoutPunctuationSplitsAtSpace() {
        val text = List(80) { "word" }.joinToString(" ")
        val segs = pieces(text)
        segs.forEach { assertTrue(it.length in MIN_SEGMENT_CHARS..MAX_SEGMENT_CHARS) }
        assertEquals(text, segs.joinToString(" "))
    }

    @Test
    fun unbreakableRunIsHardSplitAtMax() {
        val text = "x".repeat(MAX_SEGMENT_CHARS * 2 + 5)
        assertEquals(listOf(MAX_SEGMENT_CHARS, MAX_SEGMENT_CHARS, 5), pieces(text).map { it.length })
    }
}
