package app.dinle.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.dinle.R
import app.dinle.data.Settings
import app.dinle.fonts.CustomFontRepository
import app.dinle.ui.common.DinleSheet
import app.dinle.ui.common.SectionTitle
import app.dinle.ui.common.Stepper
import app.dinle.ui.common.ThemeSwatches
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Spec §10.5: theme, text size and line spacing, applied live (recomposition and reflow only). v1.4 adds the font
 * picker ([fonts]: bundled plus imported) and page turning; both are settings edits through [vm].
 */
@Composable
fun TextThemeSheet(settings: Settings, vm: ReaderViewModel, fonts: CustomFontRepository, onDismiss: () -> Unit) {
    DinleSheet(title = stringResource(R.string.reader_text_and_theme), onDismiss = onDismiss) {
        SectionTitle(stringResource(R.string.theme_title))
        ThemeSwatches(selected = settings.readerTheme, onSelect = vm::setReaderTheme)
        TextSteppers(
            fontScale = settings.fontScale,
            lineHeight = settings.lineHeight,
            onFontScale = vm::setFontScale,
            onLineHeight = vm::setLineHeight,
        )
    }
}

/** Text size and line spacing steppers; [onFontScale] and [onLineHeight] take a ±0.1 step. Shared with Settings. */
@Composable
fun TextSteppers(fontScale: Float, lineHeight: Float, onFontScale: (Float) -> Unit, onLineHeight: (Float) -> Unit) {
    Stepper(
        label = stringResource(R.string.text_size),
        value = stringResource(R.string.percent_value, (fontScale * 100).roundToInt()),
        onMinus = { onFontScale(-0.1f) },
        onPlus = { onFontScale(+0.1f) },
        minusDescription = stringResource(R.string.cd_text_smaller),
        plusDescription = stringResource(R.string.cd_text_larger),
        minusEnabled = fontScale > 0.7f + 0.001f,
        plusEnabled = fontScale < 2.0f - 0.001f,
    )
    Stepper(
        label = stringResource(R.string.line_spacing),
        value = String.format(Locale.ROOT, "%.1f", lineHeight),
        onMinus = { onLineHeight(-0.1f) },
        onPlus = { onLineHeight(+0.1f) },
        minusDescription = stringResource(R.string.cd_spacing_less),
        plusDescription = stringResource(R.string.cd_spacing_more),
        minusEnabled = lineHeight > 1.0f + 0.001f,
        plusEnabled = lineHeight < 2.2f - 0.001f,
    )
}
