package app.dinle.core.text

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.2 spec §2.2: the whole-word, single-pass rule matcher. */
class PronunciationReplacerTest {
    private fun rule(source: String, replacement: String, caseSensitive: Boolean = false, book: Boolean = false) =
        PronunciationRule(source, replacement, caseSensitive, book)

    private fun tr(vararg rules: PronunciationRule) = PronunciationReplacer(rules.toList(), BookLanguage.TR)
    private fun en(vararg rules: PronunciationRule) = PronunciationReplacer(rules.toList(), BookLanguage.EN)

    @Test fun turkishWordsMatchBetweenPunctuation() {
        val r = tr(rule("Çiçek", "Çiçekk"), rule("ağaç", "AĞAÇ"), rule("Şule", "ŞULE"), rule("Ünal", "ÜNAL"), rule("Ödev", "ÖDEV"))
        assertEquals(
            "Bahçede (Çiçekk), AĞAÇ; ŞULE'nin «ÜNAL» — ÖDEV: güzel.",
            r.apply("Bahçede (Çiçek), ağaç; Şule'nin «Ünal» — Ödev: güzel."),
        )
    }

    @Test fun turkishWordGluedToTurkishLetterDoesNotMatch() {
        val r = tr(rule("ağaç", "X"), rule("Şule", "Y"), rule("Ödev", "Z"))
        val text = "ağaçlar Şuleğ çÖdev"
        assertSame(text, r.apply(text))
    }

    @Test fun apostrophesBothStylesAreBoundaries() {
        val r = tr(rule("Hamlet", "Hemlit"))
        assertEquals("Hemlit'in", r.apply("Hamlet'in"))
        assertEquals("Hemlit’in", r.apply("Hamlet’in"))
    }

    @Test fun surroundingPunctuationIsKept() {
        val r = en(rule("Polonius", "Po"), rule("Ophelia", "Oh"))
        assertEquals("Po, then (Oh).", r.apply("Polonius, then (Ophelia)."))
    }

    @Test fun bookRuleOverridesGlobalForSameTermCaseInsensitive() {
        val r = en(rule("hamlet", "Global"), rule("Hamlet", "Book", book = true), rule("Ophelia", "Oh"))
        assertEquals("Book and Oh", r.apply("HAMLET and Ophelia"))
        val m = r.matches("HAMLET and Ophelia")
        assertEquals(2, m.size)
        assertTrue(m[0].overridesGlobal)
        assertFalse(m[1].overridesGlobal)
    }

    @Test fun caseSensitiveBookRuleOverridesInsensitiveGlobal() {
        val r = en(rule("hamlet", "Global"), rule("Hamlet", "Book", caseSensitive = true, book = true))
        assertEquals("Book Global", r.apply("Hamlet hamlet"))
        val m = r.matches("Hamlet hamlet")
        assertTrue(m[0].overridesGlobal)
        assertFalse(m[1].overridesGlobal)
    }

    @Test fun bookOnlyMatchDoesNotOverrideGlobal() {
        val r = en(rule("Hamlet", "Book", book = true))
        assertFalse(r.matches("Hamlet").single().overridesGlobal)
    }

    @Test fun bookRuleBeatsLongerGlobalRuleAtSamePosition() {
        val r = en(rule("New York", "NY"), rule("New", "Nu", book = true))
        assertEquals("Nu York", r.apply("New York"))
        assertTrue(r.matches("New York").single().overridesGlobal)
    }

    @Test fun longestMatchWinsWithinOneTier() {
        val r = en(rule("New", "Nu"), rule("New York", "NY"))
        assertEquals("NY and Nu", r.apply("New York and New"))
    }

    @Test fun singlePassSwapsWithoutCycling() {
        val r = en(rule("A", "B"), rule("B", "A"))
        assertEquals("B A", r.apply("A B"))
    }

    @Test fun growingReplacementIsNotRescanned() {
        val r = en(rule("foo", "foobar"))
        assertEquals("foobar foobar", r.apply("foo foo"))
    }

    @Test fun caseSensitiveRuleLeavesOtherCasingAlone() {
        val r = en(rule("Apple", "Elma", caseSensitive = true))
        assertEquals("Elma apple", r.apply("Apple apple"))
    }

    @Test fun caseInsensitiveRuleMatchesAnyCasing() {
        val r = en(rule("Apple", "Elma"))
        assertEquals("Elma Elma Elma", r.apply("Apple apple APPLE"))
    }

    @Test fun turkishFoldingDottedCapitalI() {
        val r = tr(rule("İstanbul", "X"))
        assertEquals("X X X", r.apply("istanbul İSTANBUL İstanbul"))
    }

    @Test fun turkishFoldingDotlessCapitalI() {
        val r = tr(rule("Irmak", "X"))
        assertEquals("X X irmak", r.apply("ırmak IRMAK irmak"))
    }

    @Test fun englishFoldingMapsCapitalIToDottedI() {
        val r = en(rule("Irmak", "X"))
        assertEquals("X ırmak", r.apply("irmak ırmak"))
    }

    @Test fun partialWordsDoNotMatch() {
        val r = en(rule("art", "ART"))
        val text = "start party"
        assertSame(text, r.apply(text))
    }

    @Test fun apostropheAndPeriodEndAWord() {
        val r = en(rule("art", "ART"))
        assertEquals("ART's ART.", r.apply("Art's art."))
    }

    @Test fun blankSourcesAreIgnored() {
        val r = en(rule("", "x"), rule("   ", "y"))
        assertTrue(r.isEmpty)
        val text = "a b"
        assertSame(text, r.apply(text))
    }

    @Test fun emptyRulesReturnSameInstance() {
        val text = "Hamlet"
        assertSame(text, en().apply(text))
        assertTrue(en().isEmpty)
    }

    @Test fun emptyTextAndNoMatchReturnSameInstance() {
        val r = en(rule("Hamlet", "X"))
        val empty = ""
        assertSame(empty, r.apply(empty))
        val text = "Ophelia"
        assertSame(text, r.apply(text))
        assertTrue(r.matches(text).isEmpty())
    }

    @Test fun replacementIsTrimmed() {
        assertEquals("[X]", en(rule("a", "  X  ")).apply("[a]"))
    }

    @Test fun multiWordPhraseMatchesOnlyWholeWords() {
        val r = en(rule("New York", "NY"))
        assertEquals("NY, xNew York New Yorker", r.apply("New York, xNew York New Yorker"))
    }

    @Test fun sourceEndingInPunctuationMatches() {
        val r = en(rule("Dr.", "Doctor"))
        assertEquals("Doctor Watson", r.apply("Dr. Watson"))
        val glued = "XDr. Watson"
        assertSame(glued, r.apply(glued))
    }

    @Test fun digitsAreWordCharacters() {
        val r = tr(rule("3", "üç"))
        val year = "1923"
        assertSame(year, r.apply(year))
        assertEquals("üç kez", r.apply("3 kez"))
    }
}
