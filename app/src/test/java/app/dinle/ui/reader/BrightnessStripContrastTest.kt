package app.dinle.ui.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.dinle.ui.theme.Palette
import app.dinle.ui.theme.colorSchemeFor
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * v1.4 spec §1.6: the strip's colour pairs on every reader palette, with PaletteContrastTest's WCAG formula. Text
 * (the `A`) needs 4.5:1; the ember thumb and track and the off ring are non-text controls and need 3:1.
 */
class BrightnessStripContrastTest {
    private fun ratio(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun check(name: String, fg: Color, bg: Color, floor: Double) {
        val r = ratio(fg, bg)
        assertTrue("$name: %.2f < %.1f".format(Locale.ROOT, r, floor), r >= floor)
    }

    @Test
    fun stripPairsMeetTheirFloors() {
        Palette.entries.forEach { p ->
            val c = colorSchemeFor(p)
            check("$p A on (auto on)", c.onPrimary, c.primary, 4.5)
            check("$p A on surface (auto off)", c.onSurfaceVariant, c.surface, 4.5)
            check("$p off ring", c.onSurfaceVariant, c.surface, 3.0)
            check("$p ember thumb and track", c.primary, c.surface, 3.0)
            check("$p ember against the inactive track", c.primary, c.surfaceContainerHighest, 3.0)
            check("$p chevron", c.onSurfaceVariant, c.surface, 3.0)
        }
    }
}
