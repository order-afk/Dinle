package app.dinle.core.cast

import app.dinle.core.cast.CastFixtures.analyze
import app.dinle.core.cast.CastFixtures.chapter
import app.dinle.core.cast.CastFixtures.hamletLines
import app.dinle.core.cast.CastFixtures.lines
import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DramaAnalysisTest {
    private val hamlet = chapter(0, BookLanguage.EN, *hamletLines)
    private val result = analyze(BookLanguage.EN, hamlet)
    private val spoken = lines(result, hamlet)

    @Test
    fun aPlayWithManyCuesIsDrama() {
        assertEquals(CastStyle.DRAMA, result.style)
    }

    @Test
    fun everyCuedSpeakerIsACharacterWithATitleCasedName() {
        assertEquals(listOf("Francisco", "Barnardo", "Marcellus", "Horatio"), result.characters.map { it.canonicalName })
        assertEquals(listOf(6, 4, 3, 2), result.characters.map { it.utteranceCount })
    }

    @Test
    fun cueLinesAreMarkedAsSpeakerCues() {
        val cues = result.spans.filter { it.isSpeakerCue }
        assertEquals(15, cues.size)
        assertTrue(cues.all { hamlet.text.substring(it.start, it.end).matches(Regex("[A-Z]+\\.")) })
        assertEquals("[cue] Barnardo: BARNARDO.", spoken.first())
    }

    @Test
    fun speechAfterACueBelongsToThatSpeaker() {
        assertTrue("Barnardo: Who’s there?" in spoken)
        assertTrue("Francisco: For this relief much thanks. ’Tis bitter cold, And I am sick at heart." in spoken)
        assertTrue("Marcellus: Look where it comes again." in spoken)
    }

    @Test
    fun stageDirectionsAndHeadingsAreNarration() {
        val covered = result.spans.joinToString("|") { hamlet.text.substring(it.start, it.end) }
        assertFalse("Enter" in covered)
        assertFalse("Elsinore" in covered)
        assertFalse("ACT I" in covered)
        assertFalse("Ghost" in result.characters.map { it.canonicalName })
    }

    @Test
    fun bracketedAsidesInsideASpeechAreLeftToTheNarrator() {
        assertTrue("Francisco: Give you good night." in spoken.takeLast(6))
        assertFalse(spoken.any { "[Exit.]" in it || "[Aside.]" in it })
    }

    @Test
    fun aCueOnTheSameLineAsItsSpeechIsSplit() {
        val i = spoken.indexOf("Horatio: A piece of him.")
        assertTrue(i > 0)
        assertEquals("[cue] Horatio: HORATIO.", spoken[i - 1])
    }

    @Test
    fun spansStayInsideTheirSentences() {
        for (span in result.spans) {
            val segment = hamlet.segments[span.sentenceIndex]
            assertTrue(span.start >= segment.start && span.end <= segment.end)
            assertEquals(0, span.chapterIndex)
        }
    }

    @Test
    fun analysisIsDeterministic() {
        assertEquals(result, analyze(BookLanguage.EN, chapter(0, BookLanguage.EN, *hamletLines)))
    }

    @Test
    fun aFewCuesAreNotEnoughForDrama() {
        val short = chapter(0, BookLanguage.EN, *hamletLines.take(10).toTypedArray())
        assertEquals(BookCastAnalysis.EMPTY, analyze(BookLanguage.EN, short))
    }

    @Test
    fun cuesScatteredThroughALongNovelAreNotDrama() {
        val filler = Array(400) { "The road ran on past the mill and into the hills, and nobody spoke of it again." }
        val book = chapter(0, BookLanguage.EN, *(hamletLines + filler))
        assertEquals(BookCastAnalysis.EMPTY, analyze(BookLanguage.EN, book))
    }

    @Test
    fun aSpeechRunsOnAcrossParagraphsUntilTheNextCue() {
        val lines = hamletLines.toMutableList()
        lines.add("And then I saw it once more.")
        val play = chapter(0, BookLanguage.EN, *lines.toTypedArray())
        assertTrue("Marcellus: And then I saw it once more." in lines(analyze(BookLanguage.EN, play), play))
    }

    @Test
    fun anActHeaderInsideTheTextEndsTheSpeech() {
        val lines = hamletLines.toMutableList()
        lines.add("ACT II.")
        lines.add("SCENE I. A room in Polonius’s house.")
        val play = chapter(0, BookLanguage.EN, *lines.toTypedArray())
        val spoken = lines(analyze(BookLanguage.EN, play), play)
        assertFalse(spoken.any { "ACT II" in it || "Polonius" in it })
    }

    @Test
    fun theEndIsNotASpeaker() {
        val play = chapter(0, BookLanguage.EN, *(hamletLines + "THE END"))
        val result = analyze(BookLanguage.EN, play)
        assertFalse(result.characters.any { it.key == "the end" || it.key == "the" })
        assertFalse(lines(result, play).any { "THE END" in it })
    }

    @Test
    fun cuesSpanEveryChapter() {
        val half = hamletLines.size / 2
        val one = chapter(0, BookLanguage.EN, *hamletLines.copyOfRange(0, half))
        val two = chapter(1, BookLanguage.EN, *hamletLines.copyOfRange(half, hamletLines.size))
        val result = analyze(BookLanguage.EN, one, two)
        assertEquals(CastStyle.DRAMA, result.style)
        assertEquals(setOf(0, 1), result.spans.map { it.chapterIndex }.toSet())
    }

    @Test
    fun turkishPlayCuesWithColonsAndDottedCapitals() {
        val speeches = listOf(
            "İSMAİL: Nereye gidiyorsun?", "AYŞE: Çarşıya gidiyorum.", "İSMAİL: Ben de geleyim mi?", "AYŞE: Gel, yalnız kalmayalım.",
            "(İkisi birlikte çıkarlar.)", "İSMAİL: Hava çok soğuk.", "AYŞE: Paltonu giy öyleyse.", "İSMAİL: Giydim zaten.",
            "AYŞE: Ellerin buz gibi.", "İSMAİL: Eldivenlerimi unuttum.", "AYŞE: Benimkini al.", "İSMAİL: Sağ ol.",
            "AYŞE: Haydi, geç kalıyoruz.", "İSMAİL: Geldim, geldim.",
        )
        val play = chapter(0, BookLanguage.TR, "# BİRİNCİ PERDE", *speeches.toTypedArray())
        val result = analyze(BookLanguage.TR, play)
        assertEquals(CastStyle.DRAMA, result.style)
        val ismail = result.characters.first { it.key == "ismail" }
        assertEquals("İsmail", ismail.canonicalName)
        assertEquals(VoiceGender.MALE, ismail.gender)
        assertEquals(VoiceGender.FEMALE, result.characters.first { it.key == "ayşe" }.gender)
        val spoken = lines(result, play)
        assertTrue("İsmail: Nereye gidiyorsun?" in spoken)
        assertFalse(spoken.any { "İkisi" in it })
    }

    @Test
    fun romanNumeralsAreNotCues() {
        val play = chapter(0, BookLanguage.EN, *(hamletLines + arrayOf("II.", "The castle again.")))
        assertFalse(analyze(BookLanguage.EN, play).characters.any { it.key == "ii" || it.key == "ii." })
    }
}
