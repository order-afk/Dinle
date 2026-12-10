package app.dinle.ui.reader

import androidx.compose.runtime.Composable
import app.dinle.data.Settings
import app.dinle.ui.theme.Palette

/**
 * v1.4 spec §5: applies [ReaderBrightness.windowValue] to the reader window's `screenBrightness`, and restores
 * `BRIGHTNESS_OVERRIDE_NONE` when the reader leaves composition or the lifecycle leaves the screen. No system setting
 * is written (zero permissions).
 *
 * Wave 2 contract stub: agent 2B implements it with this signature.
 */
@Composable
fun ReaderWindowBrightness(settings: Settings, palette: Palette) {
}
