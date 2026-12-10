package app.dinle.ui.reader

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.dinle.data.Settings
import app.dinle.ui.theme.Palette

/**
 * v1.4 spec §5: applies [ReaderBrightness.windowValue] to the reader window's `screenBrightness`, and restores
 * `BRIGHTNESS_OVERRIDE_NONE` when the reader leaves composition or the lifecycle leaves the screen. No system setting
 * is written (zero permissions).
 *
 * While the slider is dragged, [BrightnessStrip] writes the live value to the same window and commits once on
 * release; the committed setting then arrives here and is applied again (a no-op, the value is the same).
 */
@Composable
fun ReaderWindowBrightness(settings: Settings, palette: Palette) {
    val window = LocalActivity.current?.window ?: return
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestSettings by rememberUpdatedState(settings)
    val latestPalette by rememberUpdatedState(palette)

    DisposableEffect(window, lifecycleOwner) {
        val lifecycle = lifecycleOwner.lifecycle
        // Registering replays ON_START when the screen is already started, so the first value is applied here too.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START ->
                    window.applyReaderBrightness(BrightnessControls.windowTarget(true, latestSettings, latestPalette))
                Lifecycle.Event.ON_STOP -> window.applyReaderBrightness(ReaderBrightness.AUTO)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            // Back to the library (or any other screen): the window follows the system again.
            window.applyReaderBrightness(ReaderBrightness.AUTO)
        }
    }

    // A settings or theme change while the reader is shown: apply it at once (switching theme swaps the slot).
    val target = ReaderBrightness.windowValue(settings.brightnessAuto, palette, settings.lightBrightness, settings.darkBrightness)
    DisposableEffect(window, target) {
        // Read when the effect runs, not during composition: while stopped the window keeps following the system,
        // and the ON_START above applies the newest value on return.
        val started = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        window.applyReaderBrightness(BrightnessControls.windowTarget(started, latestSettings, latestPalette))
        onDispose { }
    }
}
