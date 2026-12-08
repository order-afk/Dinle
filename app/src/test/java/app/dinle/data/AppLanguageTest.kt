package app.dinle.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLanguageTest {
    @Test fun tags() {
        assertNull(AppLanguage.SYSTEM.tag)
        assertEquals("en", AppLanguage.EN.tag)
        assertEquals("tr", AppLanguage.TR.tag)
    }

    @Test fun readsTheFirstLanguageOfAList() {
        assertEquals(AppLanguage.TR, AppLanguage.fromLanguageTags("tr"))
        assertEquals(AppLanguage.TR, AppLanguage.fromLanguageTags("tr-TR,en-US"))
        assertEquals(AppLanguage.TR, AppLanguage.fromLanguageTags("TR"))
        assertEquals(AppLanguage.EN, AppLanguage.fromLanguageTags("en-US"))
        assertEquals(AppLanguage.EN, AppLanguage.fromLanguageTags("en_GB,tr"))
    }

    @Test fun emptyOrUnsupportedIsSystem() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTags(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTags(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTags("de-DE"))
    }

    @Test fun everyLanguageRoundTripsThroughItsTag() {
        AppLanguage.entries.forEach { assertEquals(it, AppLanguage.fromLanguageTags(it.tag)) }
    }
}
