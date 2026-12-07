package app.dinle.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Dark only, pure black for AMOLED. Dynamic color stays off so wallpaper tints never grey the background.
private val DinleColors = darkColorScheme(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainer = Color.Black,
)

@Composable
fun DinleTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DinleColors, content = content)
}
