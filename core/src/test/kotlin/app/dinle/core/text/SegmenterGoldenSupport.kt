package app.dinle.core.text

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals

internal fun assertGoldenSegments(file: String, language: BookLanguage) {
    for (case in Golden.segmentCases(file)) {
        val text = TextCleaner.clean(case.input)
        val actual = Segmenter.split(text, language).map { text.substring(it.start, it.end) }
        assertEquals("segments of: ${case.input}", case.expected, actual)
    }
}
