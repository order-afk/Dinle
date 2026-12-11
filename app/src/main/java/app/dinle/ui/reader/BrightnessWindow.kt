package app.dinle.ui.reader

import android.view.Window

/**
 * Writes [value] to this window's `screenBrightness` (`-1f` = follow the system). Only the window's own layout
 * parameters change, never a system setting, so no permission is needed. An unchanged value is skipped: each write
 * is a WindowManager relayout, and the slider writes on every drag step.
 */
internal fun Window.applyReaderBrightness(value: Float) {
    val params = attributes
    if (params.screenBrightness == value) return
    params.screenBrightness = value
    // Re-assigning is what tells the WindowManager; mutating the object alone does nothing.
    attributes = params
}
