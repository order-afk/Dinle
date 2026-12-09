package app.dinle.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import app.dinle.core.model.BookId

/** v1.2: open the reader at a saved sentence (a bookmark or quote); offsets, never segment indices, are persisted. */
data class ReaderJump(val chapterIndex: Int, val charOffset: Int)

sealed interface Route {
    /** v1.1: the tabbed home (Now · Library · Journal); which tab is shown lives in MainActivity, not here. */
    data object Main : Route

    /** [jump]: v1.2, open at that sentence instead of the saved place. */
    data class Reader(val bookId: BookId, val jump: ReaderJump? = null) : Route
    data object Models : Route
    data object Settings : Route
    data object Licenses : Route

    /** v1.2: the bookmarks and quotes archive (from the Journal). */
    data object Quotes : Route

    /** v1.2: the pronunciation dictionary (from Settings). */
    data object Pronunciation : Route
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
    Route.Quotes -> "quotes"
    Route.Pronunciation -> "pronunciation"
    is Route.Reader -> "reader:${bookId.value}" + (jump?.let { "@${it.chapterIndex}:${it.charOffset}" } ?: "")
}

private fun String.decodeRoute(): Route = when {
    this == "models" -> Route.Models
    this == "settings" -> Route.Settings
    this == "licenses" -> Route.Licenses
    this == "quotes" -> Route.Quotes
    this == "pronunciation" -> Route.Pronunciation
    startsWith("reader:") -> decodeReader(removePrefix("reader:"))
    // "main", and "library" saved by v1.0.0 before an update, both open the tabs.
    else -> Route.Main
}

/** "id" (v1.0/v1.1) or "id@chapter:offset" (v1.2 jump). */
private fun decodeReader(value: String): Route.Reader {
    val id = value.substringBefore('@')
    val jump = value.substringAfter('@', "").split(':').mapNotNull { it.toIntOrNull() }
        .takeIf { it.size == 2 }?.let { (c, o) -> ReaderJump(c, o) }
    return Route.Reader(BookId(id), jump)
}

@Composable
fun rememberNavigator(): Navigator = rememberSaveable(saver = NavigatorSaver) { Navigator() }

@Composable
fun NavHost(navigator: Navigator, content: @Composable (Route) -> Unit) {
    // Disabled at the root, so the system back press finishes the Activity.
    BackHandler(enabled = navigator.backStack.size > 1) { navigator.pop() }
    content(navigator.current)
}
