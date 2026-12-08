package app.dinle.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Spec §4.3: colours only the reader draws, kept beside the Material scheme of the same palette. */
@Immutable
data class ReaderColors(
    /** The rect behind the audible sentence. */
    val highlightPlaying: Color,
    /** The rect behind the tapped sentence. */
    val highlightSelected: Color,
    /** Paused: the underline under the last spoken sentence. */
    val spokenUnderline: Color,
    /** The start bar of a QUOTE block. */
    val quoteBar: Color,
)

fun readerColorsFor(palette: Palette, scheme: ColorScheme): ReaderColors {
    val (playing, selected) = when (palette) {
        Palette.PAPER -> Color(0xFFF3DD9E) to Color(0xFFDCE4EE)
        Palette.NIGHT -> Color(0xFF4B3C1C) to Color(0xFF2C3846)
        Palette.SEPIA -> Color(0xFFE6C878) to Color(0xFFD6DCE0)
        Palette.BLACK -> Color(0xFF3A2F17) to Color(0xFF232D38)
    }
    return ReaderColors(
        highlightPlaying = playing,
        highlightSelected = selected,
        spokenUnderline = scheme.primary.copy(alpha = 0.7f),
        quoteBar = scheme.outlineVariant,
    )
}

val LocalReaderColors = staticCompositionLocalOf { readerColorsFor(Palette.PAPER, colorSchemeFor(Palette.PAPER)) }
