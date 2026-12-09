package app.dinle.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.dinle.AppContainer
import app.dinle.ui.common.MiniPlayerBar
import app.dinle.ui.journal.JournalScreen
import app.dinle.ui.library.LibraryScreen
import app.dinle.ui.nav.Navigator
import app.dinle.ui.nav.Route
import app.dinle.ui.now.NowScreen

/**
 * v1.1 §4: the three tabs over one bottom bar, with the mini-player above it on Library and Journal. [tab] and
 * [tabStates] are hoisted above the NavHost (MainActivity), so the reader and back keeps the tab and its scroll.
 * Each tab screen owns its Scaffold and top bar; this one only adds the bottom bar and consumes its height.
 */
@Composable
fun MainShell(
    container: AppContainer,
    navigator: Navigator,
    tab: MainTab,
    onTab: (MainTab) -> Unit,
    tabStates: SaveableStateHolder,
) {
    val miniPlayer: MiniPlayerViewModel = viewModel(
        factory = viewModelFactory { initializer { MiniPlayerViewModel(container.playback, container.bookRepository.observeBooks()) } },
    )
    val item by miniPlayer.item.collectAsStateWithLifecycle()

    // Back from Library or Journal goes to Now first; back on Now leaves the app.
    BackHandler(enabled = tab != MainTab.NOW) { onTab(MainTab.NOW) }

    Scaffold(
        // The tab screens' own Scaffolds take the status bar; here only the bottom bar's height is reserved.
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            Column {
                val playing = item
                if (playing != null && tab.showsMiniPlayer) {
                    MiniPlayerBar(
                        playing,
                        onOpen = { navigator.push(Route.Reader(playing.book.id)) },
                        onPlayPause = miniPlayer::playPause,
                    )
                }
                TabBar(tab, onTab)
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            tabStates.SaveableStateProvider(tab.name) {
                when (tab) {
                    MainTab.NOW -> NowScreen(container, navigator)
                    MainTab.LIBRARY -> LibraryScreen(container, navigator)
                    MainTab.JOURNAL -> JournalScreen(container, navigator)
                }
            }
        }
    }
}

@Composable
private fun TabBar(selected: MainTab, onTab: (MainTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    NavigationBar(containerColor = colors.surfaceContainer) {
        MainTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onTab(tab) },
                // The label carries the name; the icon is decoration.
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(stringResource(tab.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = colors.onSecondaryContainer,
                    selectedTextColor = colors.onSurface,
                    indicatorColor = colors.secondaryContainer,
                    unselectedIconColor = colors.onSurfaceVariant,
                    unselectedTextColor = colors.onSurfaceVariant,
                ),
            )
        }
    }
}
