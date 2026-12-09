package app.dinle.core.text

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * v1.2 spec §2.2 seam: what synthesis gets for one segment. The rule matcher itself is covered exhaustively by
 * PronunciationReplacerTest; this pins the hand-off to SpeechNormalizer.
 */
class PronunciationSeamTest {
    private fun rule(source: String, replacement: String, book: Boolean = false) =
        PronunciationRule(source, replacement, caseSensitive = false, isBookScoped = book)

    @Test fun noRulesKeepsTheStoredSpeakTextInstance() {
        val stored = SpeechNormalizer.normalize("Hamlet'in babası.", BookLanguage.TR)
        assertSame(stored, PronunciationReplacer.NONE.speakText("Hamlet'in babası.", stored))
    }

    @Test fun noMatchKeepsTheStoredSpeakTextInstance() {
        val replacer = PronunciationReplacer(listOf(rule("Ophelia", "Ofelya")), BookLanguage.TR)
        val stored = SpeechNormalizer.normalize("Hamlet geldi.", BookLanguage.TR)
        assertSame(stored, replacer.speakText("Hamlet geldi.", stored))
    }

    @Test fun matchIsReplacedOnDisplayTextThenNormalized() {
        val replacer = PronunciationReplacer(listOf(rule("Hamlet", "Hemlit")), BookLanguage.TR)
        val display = "Hamlet’in 3. perdesi — 1923."
        val stored = SpeechNormalizer.normalize(display, BookLanguage.TR)
        assertEquals(SpeechNormalizer.normalize("Hemlit’in 3. perdesi — 1923.", BookLanguage.TR), replacer.speakText(display, stored))
    }

    @Test fun bookRuleBeatsGlobalAndPartialWordsAreLeftAlone() {
        val replacer = PronunciationReplacer(
            listOf(rule("Hamlet", "global"), rule("hamlet", "kitap", book = true), rule("art", "ART")),
            BookLanguage.EN,
        )
        assertEquals("kitap, start (kitap).", replacer.apply("HAMLET, start (Hamlet)."))
        assertEquals(true, replacer.matches("Hamlet").single().overridesGlobal)
    }

    @Test fun singlePassNeverRescansOutput() {
        val replacer = PronunciationReplacer(listOf(rule("a", "b"), rule("b", "a"), rule("foo", "foobar")), BookLanguage.EN)
        assertEquals("b a foobar", replacer.apply("a b foo"))
    }

    @Test fun turkishFoldingKeepsDottedAndDotlessIApart() {
        val tr = PronunciationReplacer(listOf(rule("Irmak", "X"), rule("İstanbul", "Y")), BookLanguage.TR)
        assertEquals("X irmak Y", tr.apply("ırmak irmak istanbul"))
    }
}
