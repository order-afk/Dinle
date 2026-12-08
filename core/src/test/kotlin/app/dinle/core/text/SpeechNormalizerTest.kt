package app.dinle.core.text

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechNormalizerTest {
    @Test
    fun goldenRows() {
        for ((lang, input, expected) in Golden.rows("normalizer.txt")) {
            val language = BookLanguage.fromTag(lang) ?: error("bad language $lang")
            assertEquals("normalize($lang): $input", expected, SpeechNormalizer.normalize(input, language))
        }
    }

    @Test
    fun englishDigitsPassThrough() =
        assertEquals("In 1990, 3.5% of 1,000 people.", SpeechNormalizer.normalize("In 1990, 3.5% of 1,000 people.", BookLanguage.EN))

    @Test
    fun abbreviationInsideWordIsNotExpanded() =
        assertEquals("Drama and Mrs Brown.", SpeechNormalizer.normalize("Drama and Mrs Brown.", BookLanguage.EN))
}
