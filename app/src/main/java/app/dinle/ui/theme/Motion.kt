package app.dinle.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing

/** Spec §6.4: enters and state changes. Exits use FastOutLinearInEasing. */
val EmphasizedEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** State flips: pressed states, pill labels, the highlight fade-out. */
const val DurationShort: Int = 150

/** Enters: the return pill, banners. */
const val DurationMedium: Int = 250
