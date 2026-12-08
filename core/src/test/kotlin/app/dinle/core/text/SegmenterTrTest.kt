package app.dinle.core.text

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class SegmenterTrTest {
    private val tr = BookLanguage.TR

    private fun pieces(text: String): List<String> = Segmenter.split(text, tr).map { text.substring(it.start, it.end) }

    @Test
    fun goldenCases() = assertGoldenSegments("segmenter_tr.txt", tr)

    @Test
    fun uppercaseAbbreviationIsLowercasedWithTurkishLocale() =
        // "DR." must match "dr" under the Turkish locale; "İ" must not break the lookup.
        assertEquals(1, pieces("Sayın DR. İsmail Bey bugün geldi.").size)

    @Test
    fun ordinalDoesNotBreakButEnglishYearDoes() {
        assertEquals(1, pieces("Bu 2. Kitap bence çok daha iyiydi.").size)
        assertEquals(2, Segmenter.split("He was born in 1990. The war ended.", BookLanguage.EN).size)
    }

    @Test
    fun turkishUppercaseLettersStartSentences() =
        assertEquals(listOf("Eve geç geldik.", "Şimdi uyuyoruz.", "Çok yorgunuz."),
            pieces("Eve geç geldik. Şimdi uyuyoruz. Çok yorgunuz."))
}
