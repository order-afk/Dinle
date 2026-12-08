package app.dinle.ui.theme

import app.dinle.data.ReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderThemeTest {
    @Test fun resolveTable() {
        val expected = mapOf(
            (ReaderTheme.AUTO to false) to Palette.PAPER,
            (ReaderTheme.AUTO to true) to Palette.NIGHT,
            (ReaderTheme.PAPER to false) to Palette.PAPER,
            (ReaderTheme.PAPER to true) to Palette.PAPER,
            (ReaderTheme.SEPIA to false) to Palette.SEPIA,
            (ReaderTheme.SEPIA to true) to Palette.SEPIA,
            (ReaderTheme.NIGHT to false) to Palette.NIGHT,
            (ReaderTheme.NIGHT to true) to Palette.NIGHT,
            (ReaderTheme.BLACK to false) to Palette.BLACK,
            (ReaderTheme.BLACK to true) to Palette.BLACK,
        )
        expected.forEach { (input, palette) -> assertEquals("$input", palette, input.first.resolve(input.second)) }
    }

    @Test fun lightness() {
        assertEquals(listOf(true, true, false, false), listOf(Palette.PAPER, Palette.SEPIA, Palette.NIGHT, Palette.BLACK).map { it.isLight })
    }
}
