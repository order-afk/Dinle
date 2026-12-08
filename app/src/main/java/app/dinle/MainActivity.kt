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
import app.dinle.ui.reader.ReaderScreen
import app.dinle.ui.settings.SettingsScreen
import app.dinle.ui.theme.DinleTheme
import kotlinx.coroutines.launch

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
                        is Route.Reader -> ReaderScreen(container, route.bookId, onBack = navigator::pop)
                        // Models arrive in Phase 3.
                        Route.Models -> PlaceholderScreen("Models", onBack = navigator::pop)
                    }
                }
            }
        }
    }

    /** §3.1: positions are flushed when the Activity stops, so a kill right after never loses one. */
    override fun onStop() {
        super.onStop()
        val container = (application as DinleApp).container
        container.appScope.launch { container.positionRepository.flush() }
    }
}
