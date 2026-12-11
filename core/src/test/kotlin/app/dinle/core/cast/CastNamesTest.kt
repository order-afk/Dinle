package app.dinle.core.cast

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CastNamesTest {
    @Test
    fun keysAreLowerCasedWithTheBookLocaleAndSpacesCollapsed() {
        assertEquals("ismail", CastNames.key("İSMAİL", BookLanguage.TR))
        assertEquals("ırmak", CastNames.key("IRMAK", BookLanguage.TR))
        assertEquals("king claudius", CastNames.key("  KING   Claudius ", BookLanguage.EN))
    }

    @Test
    fun keysAreUnicodeNormalized() {
        assertEquals(CastNames.key("Ayşe", BookLanguage.TR), CastNames.key("Ayşe", BookLanguage.TR))
    }

    @Test
    fun allCapsCueNamesAreTitleCasedPerLocale() {
        assertEquals("King Claudius", CastNames.display("KING CLAUDIUS", BookLanguage.EN))
        assertEquals("İsmail", CastNames.display("İSMAİL", BookLanguage.TR))
        assertEquals("Işık", CastNames.display("IŞIK", BookLanguage.TR))
    }

    @Test
    fun mixedCaseSpellingsAreKept() {
        assertEquals("McDuff", CastNames.display("McDuff", BookLanguage.EN))
        assertEquals("Mr. Darcy", CastNames.display("Mr. Darcy", BookLanguage.EN))
    }

    @Test
    fun coreTokensLeaveOutTitles() {
        assertEquals(listOf("darcy"), CastNames.coreTokens("mr. darcy"))
        assertEquals(listOf("ali"), CastNames.coreTokens("ali bey"))
    }

    @Test
    fun turkishCaseSuffixesAfterAnApostropheAreStripped() {
        assertEquals("Ali", CastNames.stripSuffix("Ali'ye"))
        assertEquals("Ayşe", CastNames.stripSuffix("Ayşe’nin"))
        assertEquals("Ali", CastNames.stripSuffix("Ali"))
    }

    @Test
    fun aSpokenCueInCapitalsIsTitleCasedForTheEngine() {
        assertEquals("King.", CastNames.speakableCue("KING.", BookLanguage.EN))
        assertEquals("First Clown.", CastNames.speakableCue("FIRST CLOWN.", BookLanguage.EN))
        assertEquals("Guernsey-Man.", CastNames.speakableCue("GUERNSEY-MAN.", BookLanguage.EN))
        assertEquals("King Henry V.", CastNames.speakableCue("KING HENRY V.", BookLanguage.EN)) // a numeral stays
        assertEquals("Richard II:", CastNames.speakableCue("RICHARD II:", BookLanguage.EN))
        assertEquals("Hamlet.", CastNames.speakableCue("Hamlet.", BookLanguage.EN)) // already a word
        assertEquals("I.", CastNames.speakableCue("I.", BookLanguage.EN))
    }

    @Test
    fun turkishCuesAreTitleCasedInTheTurkishLocaleAndKeepTheirLength() {
        assertEquals("Işık.", CastNames.speakableCue("IŞIK.", BookLanguage.TR))
        assertEquals("İsmail Bey —", CastNames.speakableCue("İSMAİL BEY —", BookLanguage.TR))
        listOf("İSMAİL BEY.", "IŞIK.", "FIRST CLOWN.").forEach { cue ->
            assertEquals(cue.length, CastNames.speakableCue(cue, BookLanguage.TR).length)
            assertEquals(cue.length, CastNames.speakableCue(cue, BookLanguage.EN).length)
        }
    }

    @Test
    fun aSpeechPartThatStopsMidVerseIsClosedWithAPeriod() {
        assertEquals("I shall th'effect of this good lesson keep.", CastNames.closedSpeech("I shall th'effect of this good lesson keep"))
        assertEquals("For Hamlet, and the trifling of his favour.", CastNames.closedSpeech("For Hamlet, and the trifling of his favour,"))
        assertEquals("\"Come in, Doctor Watson.\"", CastNames.closedSpeech("\"Come in, Doctor Watson,\""))
        assertEquals("(Gel buraya.)", CastNames.closedSpeech("(Gel buraya)"))
        assertEquals("Lovin'.", CastNames.closedSpeech("Lovin'")) // an elision is not a closing quote
    }

    @Test
    fun aSpeechPartThatAlreadyEndsIsLeftAlone() {
        listOf("No more but so?", "Farewell.", "Aboard, aboard!", "Hear me:", "So;", "Well...", "\"Is it?\"", "", "   ")
            .forEach { assertEquals(it, it, CastNames.closedSpeech(it)) }
    }

    @Test
    fun aDisplayPieceEndsASentenceOnlyOnASentenceMark() {
        fun ends(s: String) = CastNames.endsSentence(s, 0, s.length)
        assertTrue(ends("OPHELIA."))
        assertTrue(ends("“Is she to be buried?” "))
        assertTrue(ends("Well…"))
        assertFalse(ends("“Come in, Dr. Watson,”"))
        assertFalse(ends("LAERTES:"))
        assertFalse(ends("lovin’"))
        assertFalse(ends(""))
    }
}
