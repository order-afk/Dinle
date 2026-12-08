package app.dinle.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import app.dinle.data.ReaderTheme

/** Spec §4.1: Paper and Sepia are light; Night and Black are dark. */
enum class Palette(val isLight: Boolean) { PAPER(true), SEPIA(true), NIGHT(false), BLACK(false) }

/** Spec §4.6: the reader's palette. App chrome always uses Paper or Night by the system setting. */
fun ReaderTheme.resolve(systemDark: Boolean): Palette = when (this) {
    ReaderTheme.AUTO -> if (systemDark) Palette.NIGHT else Palette.PAPER
    ReaderTheme.PAPER -> Palette.PAPER
    ReaderTheme.SEPIA -> Palette.SEPIA
    ReaderTheme.NIGHT -> Palette.NIGHT
    ReaderTheme.BLACK -> Palette.BLACK
}

/** The palette in force, for the few things that differ between light and dark (shadows only in light, §6.3). */
val LocalPalette = staticCompositionLocalOf { Palette.PAPER }

/** "Paper, ink, ember": the fixed palette is the identity, so dynamic colour stays off. */
@Composable
fun DinleTheme(palette: Palette, content: @Composable () -> Unit) {
    val scheme = remember(palette) { colorSchemeFor(palette) }
    val readerColors = remember(palette, scheme) { readerColorsFor(palette, scheme) }
    CompositionLocalProvider(LocalReaderColors provides readerColors, LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme, typography = DinleTypography, shapes = DinleShapes, content = content)
    }
}
