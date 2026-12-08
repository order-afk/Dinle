package app.dinle.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Spec §6.2. Cards and dialogs use medium (16dp), sheets large (24dp); pills and chips are CircleShape. */
val DinleShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Real and generated book covers. */
val CoverShape: RoundedCornerShape = RoundedCornerShape(6.dp)

/** Cards and grouped settings. */
val CardShape: RoundedCornerShape = RoundedCornerShape(16.dp)

/** Bottom sheets: top corners only. */
val SheetShape: RoundedCornerShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
