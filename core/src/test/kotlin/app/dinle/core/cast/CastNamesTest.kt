package app.dinle.core.cast

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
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
}
