package app.dinle.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer

/** Pinned: a book's generated cover must keep its colour from one release to the next. */
class CoverClothTest {
    @Test fun turkishTitle() = assertEquals(6, coverClothIndex("Kürk Mantolu Madonna", "Sabahattin Ali"))

    @Test fun englishTitle() = assertEquals(5, coverClothIndex("Pride and Prejudice", "Jane Austen"))

    @Test fun caseAndOuterSpaceDoNotMatter() = assertEquals(5, coverClothIndex("  PRIDE AND PREJUDICE ", "Jane Austen"))

    @Test fun decomposedTextMatchesPrecomposed() {
        val decomposed = Normalizer.normalize("Kürk Mantolu Madonna", Normalizer.Form.NFD)
        assertTrue(decomposed.length > "Kürk Mantolu Madonna".length)
        assertEquals(6, coverClothIndex(decomposed, "Sabahattin Ali"))
    }

    @Test fun alwaysInRange() {
        listOf("", "a", "İstanbul", "ıIiİ", "x".repeat(500), "\u0000", "🙂").forEach { t ->
            assertTrue(coverClothIndex(t, t.reversed()) in 0..7)
        }
        assertEquals(8, COVER_CLOTHS.size)
    }
}
