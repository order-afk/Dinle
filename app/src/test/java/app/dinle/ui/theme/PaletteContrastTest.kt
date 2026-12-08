package app.dinle.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.dinle.ui.common.COVER_CLOTHS
import app.dinle.ui.common.COVER_CREAM
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

/** Spec §4.5: every text pair stays at or above its WCAG floor, and no baseline purple survives. */
class PaletteContrastTest {
    private fun ratio(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun check(name: String, fg: Color, bg: Color, floor: Double) {
        val r = ratio(fg, bg)
        assertTrue("$name: %.2f < %.1f".format(java.util.Locale.ROOT, r, floor), r >= floor)
    }

    private fun each(palettes: List<Palette>, block: (Palette, ColorScheme, ReaderColors) -> Unit) = palettes.forEach {
        val scheme = colorSchemeFor(it)
        block(it, scheme, readerColorsFor(it, scheme))
    }

    private val all = Palette.entries

    @Test fun textPairsMeetTheirFloors() {
        each(all) { p, c, r ->
            check("$p onSurface/surface", c.onSurface, c.surface, 7.0)
            check("$p primary/surface", c.primary, c.surface, 4.5)
            check("$p onSurfaceVariant/surfaceContainerHighest", c.onSurfaceVariant, c.surfaceContainerHighest, 4.5)
            check("$p onPrimary/primary", c.onPrimary, c.primary, 4.5)
            check("$p onSurface/highlightPlaying", c.onSurface, r.highlightPlaying, 7.0)
            check("$p onSurface/highlightSelected", c.onSurface, r.highlightSelected, 7.0)
            check("$p inverseOnSurface/inverseSurface", c.inverseOnSurface, c.inverseSurface, 4.5)
        }
        each(listOf(Palette.PAPER, Palette.NIGHT)) { p, c, _ ->
            check("$p onPrimaryContainer/primaryContainer", c.onPrimaryContainer, c.primaryContainer, 4.5)
        }
        each(listOf(Palette.PAPER, Palette.NIGHT, Palette.SEPIA)) { p, c, _ ->
            check("$p onSecondary/secondary", c.onSecondary, c.secondary, 4.5)
        }
        each(listOf(Palette.PAPER, Palette.NIGHT, Palette.BLACK)) { p, c, _ ->
            check("$p onTertiary/tertiary", c.onTertiary, c.tertiary, 4.5)
        }
        COVER_CLOTHS.forEachIndexed { i, cloth -> check("cream/cloth $i", COVER_CREAM, cloth, 4.5) }
    }

    @Test fun noBaselinePurple() {
        val purple = listOf(0xFF6750A4, 0xFFD0BCFF, 0xFF625B71, 0xFFCCC2DC, 0xFF7D5260, 0xFFEFB8C8).map { Color(it) }
        each(all) { p, c, _ ->
            listOf(c.primary, c.secondary, c.tertiary).forEach { assertFalse("$p uses baseline $it", it in purple) }
            // The *Fixed roles come from the table too (spec §4.2).
            listOf(c.primaryFixed, c.secondaryFixed, c.tertiaryFixedDim, c.onTertiaryFixedVariant)
                .forEach { assertFalse("$p fixed role is baseline $it", it in purple) }
        }
    }
}
