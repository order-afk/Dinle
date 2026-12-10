package app.dinle.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import app.dinle.R
import app.dinle.ui.reader.ReaderTextShaping

/** Spec §5.1 (D3). The heaviest bundled weight is SemiBold: never ask Literata for Bold. */
val Literata: FontFamily = FontFamily(
    Font(R.font.literata_regular, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.literata_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.literata_semibold, FontWeight.SemiBold, FontStyle.Normal),
    Font(R.font.literata_semibold_italic, FontWeight.SemiBold, FontStyle.Italic),
)

private val M3 = Typography()

// Serif rows: Literata SemiBold, letter spacing 0. Sans rows keep the M3 defaults, which already are the §5.2 sizes.
private fun serif(base: TextStyle, size: Int, line: Int): TextStyle = base.copy(
    fontFamily = Literata,
    fontWeight = FontWeight.SemiBold,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = 0.sp,
)

private val HeadlineMedium = serif(M3.headlineMedium, 28, 36)

/** Spec §5.2. displayX and headlineLarge take the nearest row above them, headlineMedium. */
val DinleTypography: Typography = Typography(
    displayLarge = HeadlineMedium,
    displayMedium = HeadlineMedium,
    displaySmall = HeadlineMedium,
    headlineLarge = HeadlineMedium,
    headlineMedium = HeadlineMedium,
    headlineSmall = serif(M3.headlineSmall, 24, 32),
    titleLarge = serif(M3.titleLarge, 20, 26),
    titleMedium = serif(M3.titleMedium, 16, 20),
    titleSmall = serif(M3.titleSmall, 14, 18),
    bodyLarge = M3.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = M3.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = M3.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
    labelLarge = M3.labelLarge.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = M3.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = M3.labelSmall.copy(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

/** Numbers that change in place (percent, speed, sleep time, chapter n of m) keep their width. */
const val TABULAR_NUMS: String = "tnum"

/**
 * Spec §5.3: the book text. [shaping] gives the locale (hyphenation, Turkish `locl`) and, for Turkish, turns the
 * `fi` ligature off (N8, which supersedes D9). No lineHeightStyle is set: the probe was tuned on the defaults.
 * v1.4 §4.1: [fontFamily] is the reader's chosen font; the shaping applies to it whether bundled or imported.
 */
fun bookTextStyle(
    fontScale: Float,
    lineHeight: Float,
    shaping: ReaderTextShaping,
    color: Color = Color.Unspecified,
    fontFamily: FontFamily = Literata,
): TextStyle =
    shaping.applyTo(
        TextStyle(
            fontFamily = fontFamily,
            fontSize = 18.sp * fontScale,
            lineHeight = 18.sp * fontScale * lineHeight,
            color = color,
            textAlign = TextAlign.Start,
            lineBreak = LineBreak.Paragraph,
            hyphens = Hyphens.Auto,
        ),
    )
