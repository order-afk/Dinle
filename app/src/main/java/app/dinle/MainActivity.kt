package app.dinle

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.dinle.ui.PlaceholderScreen
import app.dinle.ui.library.LibraryScreen
import app.dinle.ui.nav.NavHost
import app.dinle.ui.nav.Route
import app.dinle.ui.nav.rememberNavigator
import app.dinle.ui.settings.SettingsScreen
import app.dinle.ui.theme.DinleTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as DinleApp).container
        setContent {
            DinleTheme {
                val navigator = rememberNavigator()
                NavHost(navigator) { route ->
                    when (route) {
                        Route.Library -> LibraryScreen(container, navigator)
                        Route.Settings -> SettingsScreen(onBack = navigator::pop)
                        // Reader arrives in Phase 2, Models in Phase 3.
                        is Route.Reader -> PlaceholderScreen("Reader", onBack = navigator::pop)
                        Route.Models -> PlaceholderScreen("Models", onBack = navigator::pop)
                    }
                }
            }
        }
    }
}
