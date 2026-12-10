package app.dinle.ui.reader

import app.dinle.data.Settings
import app.dinle.ui.theme.Palette
import kotlin.math.roundToInt

/**
 * v1.4 spec §5: the decisions behind the brightness strip and the window effect, kept pure so the floor, the slots
 * and the lifecycle rule are JVM-tested. [ReaderBrightness] owns the value rules; this file owns what the UI shows.
 */
object BrightnessControls {
    /** The slider's range: it starts at the floor, so no drag can ever reach 0 (edge case 3). */
    val SLIDER_RANGE: ClosedFloatingPointRange<Float> = ReaderBrightness.MIN..ReaderBrightness.MAX

    /**
     * The value the slider shows: the slot of the palette in force, also while auto is on, so the first touch starts
     * from the level last chosen for this kind of theme.
     */
    fun sliderValue(settings: Settings, palette: Palette): Float = if (ReaderBrightness.isLight(palette)) {
        ReaderBrightness.clamp(settings.lightBrightness, Settings.DEFAULT_LIGHT_BRIGHTNESS)
    } else {
        ReaderBrightness.clamp(settings.darkBrightness, Settings.DEFAULT_DARK_BRIGHTNESS)
    }

    /**
     * The window's `screenBrightness`: [ReaderBrightness.AUTO] whenever the screen is not started (the reader is in
     * the background), else the setting's value. A stopped reader never holds the panel at its own level.
     */
    fun windowTarget(started: Boolean, settings: Settings, palette: Palette): Float = if (!started) {
        ReaderBrightness.AUTO
    } else {
        ReaderBrightness.windowValue(settings.brightnessAuto, palette, settings.lightBrightness, settings.darkBrightness)
    }

    /** The `(A)` toggle: only the flag flips; both slots keep their values for when auto goes off again. */
    fun withAutoToggled(settings: Settings): Settings = settings.copy(brightnessAuto = !settings.brightnessAuto)

    /** The slider's spoken value, 1..100 (the floor reads as 1 %, never 0 %). */
    fun percent(value: Float): Int = (ReaderBrightness.clamp(value) * 100).roundToInt().coerceIn(1, 100)
}
