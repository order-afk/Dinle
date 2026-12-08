package app.dinle.ui.reader

import app.dinle.ui.reader.ReaderTextShaping.Companion.TURKISH_FEATURES
import androidx.compose.ui.text.TextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** N8: Turkish never ligates `fi`; English keeps the font's ligatures. */
class ReaderTextShapingTest {
    private fun resolve(book: String?, ui: String = "en-US") = ReaderTextShaping.resolve(book, ui)

    @Test fun turkishTagsNormalize() {
        listOf("tr", "tr-TR", "TR", "tr_TR", "tur", " Tr-tr ").forEach { tag ->
            val s = resolve(tag)
            assertEquals(tag, "tr", s.localeTag)
            assertEquals(tag, TURKISH_FEATURES, s.fontFeatureSettings)
        }
    }

    @Test fun englishTagsNormalize() {
        listOf("en", "en-US", "EN", "en_GB", "eng").forEach { tag ->
            val s = resolve(tag, ui = "tr-TR")
            assertEquals(tag, "en", s.localeTag)
            assertNull(tag, s.fontFeatureSettings)
        }
    }

    @Test fun blankBookLanguageFallsBackToTurkishUi() {
        listOf(null, "", "  ", "und", "x").forEach { book ->
            val s = resolve(book, ui = "tr-TR")
            assertEquals("tr", s.localeTag)
            assertEquals(TURKISH_FEATURES, s.fontFeatureSettings)
        }
    }

    @Test fun blankBookLanguageFallsBackToEnglishUi() {
        val s = resolve("", ui = "en-US")
        assertEquals("en", s.localeTag)
        assertNull(s.fontFeatureSettings)
    }

    @Test fun bookLanguageWinsOverUi() {
        assertEquals("en", resolve("en", ui = "tr").localeTag)
        assertEquals("tr", resolve("tr", ui = "en").localeTag)
    }

    @Test fun otherLatinLanguageKeepsItsTagAndLigatures() {
        val s = resolve("de-DE", ui = "tr")
        assertEquals("de", s.localeTag)
        assertNull(s.fontFeatureSettings)
    }

    @Test fun nothingKnownFallsBackToEnglish() {
        assertEquals("en", resolve(null, ui = "").localeTag)
    }

    @Test fun appliedStyleCarriesLocaleAndFeatures() {
        val tr = resolve("tr").applyTo(TextStyle())
        assertEquals("tr", tr.localeList?.first()?.language)
        assertEquals(TURKISH_FEATURES, tr.fontFeatureSettings)
        val en = resolve("en").applyTo(TextStyle())
        assertEquals("en", en.localeList?.first()?.language)
        assertNull(en.fontFeatureSettings)
        // Existing features survive: English keeps them as they are, Turkish adds its overrides.
        val tnum = TextStyle(fontFeatureSettings = "tnum")
        assertEquals("tnum", resolve("en").applyTo(tnum).fontFeatureSettings)
        assertEquals("tnum, $TURKISH_FEATURES", resolve("tr").applyTo(tnum).fontFeatureSettings)
    }
}
