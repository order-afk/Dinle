package app.dinle.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import app.dinle.core.model.BookId

sealed interface Route {
    /** v1.1: the tabbed home (Now · Library · Journal); which tab is shown lives in MainActivity, not here. */
    data object Main : Route
    data class Reader(val bookId: BookId) : Route
    data object Models : Route
    data object Settings : Route
    data object Licenses : Route
}

/** Hand-rolled back stack (PLAN A4). The root route is never popped; back on it exits the app. */
class Navigator(initial: List<Route> = listOf(Route.Main)) {
    val backStack: SnapshotStateList<Route> = mutableStateListOf<Route>().apply { addAll(initial) }

    val current: Route get() = backStack.last()

    fun push(route: Route) {
        backStack.add(route)
    }

    fun pop() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }
}

/** Saved as strings so the back stack survives rotation and process death. */
private val NavigatorSaver = listSaver<Navigator, String>(
    save = { nav -> nav.backStack.map { it.encode() } },
    restore = { saved -> Navigator(saved.map { it.decodeRoute() }) },
)

private fun Route.encode(): String = when (this) {
    Route.Main -> "main"
    Route.Models -> "models"
    Route.Settings -> "settings"
    Route.Licenses -> "licenses"
    is Route.Reader -> "reader:${bookId.value}"
}

private fun String.decodeRoute(): Route = when {
    this == "models" -> Route.Models
    this == "settings" -> Route.Settings
    this == "licenses" -> Route.Licenses
    startsWith("reader:") -> Route.Reader(BookId(removePrefix("reader:")))
    // "main", and "library" saved by v1.0.0 before an update, both open the tabs.
    else -> Route.Main
}

@Composable
fun rememberNavigator(): Navigator = rememberSaveable(saver = NavigatorSaver) { Navigator() }

@Composable
fun NavHost(navigator: Navigator, content: @Composable (Route) -> Unit) {
    // Disabled at the root, so the system back press finishes the Activity.
    BackHandler(enabled = navigator.backStack.size > 1) { navigator.pop() }
    content(navigator.current)
}
