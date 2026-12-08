package app.dinle.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.dinle.AppContainer
import app.dinle.R
import app.dinle.ui.common.COVER_CLOTHS
import app.dinle.ui.common.screenMargin
import app.dinle.ui.nav.Navigator
import app.dinle.ui.nav.Route
import app.dinle.ui.theme.CardShape
import app.dinle.ui.theme.CoverShape
import app.dinle.ui.theme.LocalPalette

// "*/*" too: many file providers label EPUBs as octet-stream.
private val EPUB_TYPES = arrayOf("application/epub+zip", "*/*")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(container: AppContainer, navigator: Navigator) {
    val vm: LibraryViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                LibraryViewModel(
                    container.bookRepository, container.positionRepository,
                    container.epubImporter, container.chapterTextCache,
                    container.playback, container.modelRepository.observeModels(),
                )
            }
        },
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::import) }
    val addBook = { if (!state.importing) picker.launch(EPUB_TYPES) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbar.showSnackbar(
            when (message) {
                LibraryMessage.Duplicate -> resources.getString(R.string.library_duplicate)
                is LibraryMessage.ImportFailed -> resources.getString(R.string.library_import_failed, message.detail)
            },
        )
        vm.messageShown()
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.library_title)) },
                actions = {
                    IconButton(onClick = { navigator.push(Route.Models) }) {
                        Icon(painterResource(R.drawable.ic_graphic_eq), contentDescription = stringResource(R.string.cd_voices))
                    }
                    IconButton(onClick = { navigator.push(Route.Settings) }) {
                        Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.cd_settings))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            if (state.items.isNotEmpty()) AddBookFab(state.importing, addBook)
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val margin = screenMargin()
        LazyVerticalGrid(
            columns = GridCells.Adaptive(96.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = margin, end = margin, top = 8.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (!state.hasVoices) {
                item(key = "no-voices", span = { GridItemSpan(maxLineSpan) }) {
                    NoVoicesBanner(onGetVoices = { navigator.push(Route.Models) })
                }
            }
            state.continueItem?.let { cont ->
                item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                    ContinueCard(
                        cont,
                        onOpen = { navigator.push(Route.Reader(cont.book.id)) },
                        onPause = vm::pause,
                        onResume = vm::resume,
                    )
                }
            }
            if (state.items.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { EmptyShelf(state.importing, addBook) }
            }
            items(state.items, key = { it.book.id.value }) { item ->
                BookCard(
                    item = item,
                    onOpen = { navigator.push(Route.Reader(item.book.id)) },
                    onDelete = { vm.delete(item.book.id) },
                    onLanguage = { vm.setLanguage(item.book.id, it) },
                )
            }
        }
    }
}

@Composable
private fun AddBookFab(importing: Boolean, onClick: () -> Unit) {
    val light = LocalPalette.current.isLight
    ExtendedFloatingActionButton(
        text = { Text(stringResource(if (importing) R.string.library_adding else R.string.library_add_book)) },
        icon = {
            if (importing) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimaryContainer)
            } else {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null)
            }
        },
        // A taps-ignoring FAB while an import runs, as the old disabled buttons did.
        onClick = { if (!importing) onClick() },
        // §6.3: a shadow only in light palettes.
        elevation = if (light) {
            FloatingActionButtonDefaults.elevation(3.dp, 3.dp, 3.dp, 3.dp)
        } else {
            FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp)
        },
    )
}

@Composable
private fun NoVoicesBanner(onGetVoices: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = CardShape, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.library_no_voices_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.library_no_voices_body),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            TextButton(onClick = onGetVoices, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.action_get_voices))
            }
        }
    }
}

@Composable
private fun EmptyShelf(importing: Boolean, onAdd: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 360.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Three plain cloths leaning on each other: decoration only.
            Box(Modifier.size(width = 120.dp, height = 84.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                listOf(-6f to -24.dp, 0f to 0.dp, 6f to 24.dp).forEachIndexed { i, (angle, dx) ->
                    Box(
                        Modifier
                            .offset(x = dx)
                            .size(width = 48.dp, height = 72.dp)
                            .rotate(angle)
                            .background(COVER_CLOTHS[i], CoverShape),
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.library_empty_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.library_empty_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onAdd, enabled = !importing) {
                if (importing) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.size(8.dp))
                Text(stringResource(if (importing) R.string.library_adding else R.string.library_add_book))
            }
        }
    }
}
