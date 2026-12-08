package app.dinle.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import app.dinle.core.model.BookId

sealed interface Route {
    data object Library : Route
    data class Reader(val bookId: BookId) : Route
    data object Models : Route
    data object Settings : Route
    data object Licenses : Route
}

/** Hand-rolled back stack (PLAN A4). The root route is never popped; back on it exits the app. */
class Navigator(initial: List<Route> = listOf(Route.Library)) {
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
    Route.Library -> "library"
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
    else -> Route.Library
}

@Composable
fun rememberNavigator(): Navigator = rememberSaveable(saver = NavigatorSaver) { Navigator() }

@Composable
fun NavHost(navigator: Navigator, content: @Composable (Route) -> Unit) {
    // Disabled at the root, so the system back press finishes the Activity.
    BackHandler(enabled = navigator.backStack.size > 1) { navigator.pop() }
    content(navigator.current)
}
