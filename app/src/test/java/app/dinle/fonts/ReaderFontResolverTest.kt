package app.dinle.fonts

import androidx.compose.ui.text.font.FontFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** v1.4 spec §4.1: resolution never throws and falls back to Literata. */
class ReaderFontResolverTest {
    private val sha = "a".repeat(64)
    private val custom = CustomFont(sha, "My Font", "ttf", 1234L, 1L)
    private val customFamily = FontFamily.Monospace

    @Test
    fun builtInIdGivesItsFont() {
        val font = resolveReaderFont("builtin:pt_sans", listOf(custom)) { error("not called for built-ins") }
        assertEquals("builtin:pt_sans", font.id)
        assertEquals(FontCategory.SANS_SERIF, font.category)
    }

    @Test
    fun presentLoadableCustomFont() {
        val font = resolveReaderFont("custom:$sha", listOf(custom)) { customFamily }
        assertEquals(ReaderFont("custom:$sha", "My Font", FontCategory.CUSTOM, customFamily), font)
    }

    @Test
    fun unknownIdsFallBackToLiterata() {
        listOf("", "builtin:wingdings", "literata", "custom:", "something:else").forEach { id ->
            assertSame(id, FontCatalog.default, resolveReaderFont(id, listOf(custom)) { customFamily })
        }
    }

    @Test
    fun missingCustomFontFallsBack() {
        val other = "b".repeat(64)
        assertSame(FontCatalog.default, resolveReaderFont("custom:$other", listOf(custom)) { customFamily })
        assertSame(FontCatalog.default, resolveReaderFont("custom:$sha", emptyList()) { customFamily })
    }

    @Test
    fun loaderReturningNullFallsBack() {
        assertSame(FontCatalog.default, resolveReaderFont("custom:$sha", listOf(custom)) { null })
    }

    @Test
    fun loaderThrowingFallsBack() {
        assertSame(FontCatalog.default, resolveReaderFont("custom:$sha", listOf(custom)) { throw IllegalStateException("corrupt") })
    }
}
