package app.dinle.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.dinle.data.Settings

/**
 * v1.4 spec §5: the brightness strip under the reader's top bar: `(A)` auto toggle, an ember slider over
 * [ReaderBrightness.MIN]..[ReaderBrightness.MAX], and a collapse/expand chevron. An overlay: it never moves the text.
 * Reads the palette from `LocalPalette`; every change goes through [onUpdate] (ReaderViewModel.updateSettings).
 *
 * Wave 2 contract stub: agent 2B implements it with this signature.
 */
@Composable
fun BrightnessStrip(settings: Settings, onUpdate: ((Settings) -> Settings) -> Unit, modifier: Modifier = Modifier) {
}
