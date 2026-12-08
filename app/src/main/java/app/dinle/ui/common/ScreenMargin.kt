package app.dinle.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Spec §6.1: 16dp side margins, 24dp once the window is at least 600dp wide. */
@Composable
fun screenMargin(): Dp {
    val width: Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return if (width >= 600.dp) 24.dp else 16.dp
}
