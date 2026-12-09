package app.dinle.ui.quotes

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.dinle.AppContainer
import app.dinle.R
import app.dinle.core.model.BookId
import app.dinle.data.db.BookmarkEntity
import app.dinle.domain.quotes.QuoteExportFormat
import app.dinle.ui.common.screenMargin
import app.dinle.ui.library.PendingBookSheet
import app.dinle.ui.nav.ReaderJump
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The bookmarks and quotes archive (v1.2 spec §2.2–2.3): search, kind and book filters, a card per saved sentence,
 * and export of whatever the filters leave. Tapping a card whose book is still in the library jumps into it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotesScreen(container: AppContainer, onBack: () -> Unit, onOpenInBook: (BookId, ReaderJump) -> Unit) {
    val vm: QuotesViewModel = viewModel(
        factory = viewModelFactory {
            initializer { QuotesViewModel(container.bookmarkRepository, container.bookRepository.observeBooks()) }
        },
    )
    val state by vm.state.collectAsStateWithLifecycle()
    // The field owns its text so typing never waits on the filtered state; the ViewModel gets every change.
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.setQuery(query) }
    var sheetItemId by rememberSaveable { mutableStateOf<Long?>(null) }
    var exporting by rememberSaveable { mutableStateOf(false) }
    var exportFormat by rememberSaveable { mutableStateOf(QuoteExportFormat.PLAIN_TEXT) }
    // The document text waiting for the file picker; lost with the process, which then reports a failed save.
    var pendingExport by remember { mutableStateOf<String?>(null) }

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val locale: Locale = resources.configuration.locales[0]
    val formatDate: (Long) -> String = remember(locale) {
        val dateFormat: DateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
        val format: (Long) -> String = { ms -> dateFormat.format(Date(ms)) }
        format
    }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    // v1.3 spec §4.2: a quote from a pending book (restored without its EPUB) opens the link sheet, never the reader.
    val pendingIds: Set<String> by remember(container) {
        container.bookRepository.observeLibrary(flowOf(emptyMap()))
            .map { library -> library.filter { it.epubMissing }.map { it.book.id.value }.toSet() }
    }.collectAsStateWithLifecycle(initialValue = emptySet())
    var pendingFor by rememberSaveable { mutableStateOf<String?>(null) }
    val openInBook = { id: String, jump: ReaderJump ->
        if (id in pendingIds) pendingFor = id else onOpenInBook(BookId(id), jump)
    }

    val onSaved: (Uri?) -> Unit = { uri ->
        val text = pendingExport
        pendingExport = null
        if (uri != null) {
            scope.launch {
                val ok = text != null && writeText(context, uri, text)
                snackbar.showSnackbar(resources.getString(if (ok) R.string.quotes_export_saved else R.string.quotes_export_failed))
            }
        }
    }
    // One launcher per format: CreateDocument fixes its MIME type when it is built.
    val saveTxt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(QuoteExportFormat.PLAIN_TEXT.mimeType), onSaved)
    val saveMd = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(QuoteExportFormat.MARKDOWN.mimeType), onSaved)

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.journal_quotes_title), modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { exporting = true }, enabled = state.items.isNotEmpty()) {
                        Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.quotes_export))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val margin = screenMargin()
        when {
            !state.loaded -> Unit
            state.all.isEmpty() -> EmptyArchive(Modifier.fillMaxSize().padding(padding))
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Filters scroll with the list, so at large font scales the cards still get the screen.
                item(key = "search") {
                    QuoteSearchField(
                        query = query,
                        onQuery = {
                            query = it
                            vm.setQuery(it)
                        },
                        margin = margin,
                    )
                }
                item(key = "filters") {
                    QuoteFilterChips(
                        kind = state.kind,
                        books = state.bookChips,
                        selectedBook = state.selectedBook,
                        onKind = vm::setKind,
                        onBook = vm::setBook,
                        margin = margin,
                    )
                }
                if (state.items.isEmpty()) {
                    item(key = "no-results") { QuoteNoResults(Modifier.padding(horizontal = margin)) }
                }
                items(state.items, key = { it.id }) { item ->
                    val exists = state.bookExists(item)
                    QuoteCard(
                        item = item,
                        bookTitle = state.titleOf(item),
                        removed = !exists,
                        bookExists = exists,
                        formatDate = formatDate,
                        onClick = {
                            val id = item.bookId
                            if (exists && id != null) {
                                openInBook(id, ReaderJump(item.chapterIndex, item.charOffset))
                            } else {
                                sheetItemId = item.id
                            }
                        },
                        onOptions = { sheetItemId = item.id },
                        modifier = Modifier.padding(horizontal = margin),
                    )
                }
            }
        }
    }

    val sheetItem: BookmarkEntity? = sheetItemId?.let { id -> state.all.firstOrNull { it.id == id } }
    if (sheetItem != null) {
        val exists = state.bookExists(sheetItem)
        QuoteItemSheet(
            item = sheetItem,
            bookExists = exists,
            onOpenInBook = {
                val id = sheetItem.bookId
                sheetItemId = null
                if (exists && id != null) openInBook(id, ReaderJump(sheetItem.chapterIndex, sheetItem.charOffset))
            },
            onSaveNote = { note ->
                vm.updateNote(sheetItem.id, note)
                sheetItemId = null
            },
            onDelete = {
                vm.delete(sheetItem.id)
                sheetItemId = null
            },
            onDismiss = { sheetItemId = null },
        )
    } else if (sheetItemId != null && state.loaded) {
        // The row is gone (deleted elsewhere): forget it rather than keep a dangling id.
        LaunchedEffect(sheetItemId) { sheetItemId = null }
    }

    pendingFor?.let { id ->
        PendingBookSheet(
            container = container,
            bookId = BookId(id),
            onDismiss = { pendingFor = null },
            onLinked = {
                pendingFor = null
                scope.launch { snackbar.showSnackbar(resources.getString(R.string.pending_link_done)) }
            },
        )
    }

    if (exporting) {
        QuoteExportSheet(
            count = state.items.size,
            format = exportFormat,
            onFormat = { exportFormat = it },
            onShare = {
                val text = buildExportText(resources, state.items, exportFormat, formatDate)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = exportFormat.mimeType
                    putExtra(Intent.EXTRA_TEXT, text)
                    putExtra(Intent.EXTRA_SUBJECT, resources.getString(R.string.export_document_title))
                }
                exporting = false
                // A large collection can exceed the binder transaction limit, and a phone may have
                // no share target: both surface as a RuntimeException from startActivity. Without
                // this guard the app crashes; with it the user is pointed at "Save to file".
                try {
                    context.startActivity(Intent.createChooser(send, null))
                } catch (e: RuntimeException) {
                    scope.launch { snackbar.showSnackbar(resources.getString(R.string.quotes_share_failed)) }
                }
            },
            onSave = {
                pendingExport = buildExportText(resources, state.items, exportFormat, formatDate)
                exporting = false
                val name = "${resources.getString(R.string.quotes_export_file_name)}.${exportFormat.extension}"
                when (exportFormat) {
                    QuoteExportFormat.PLAIN_TEXT -> saveTxt.launch(name)
                    QuoteExportFormat.MARKDOWN -> saveMd.launch(name)
                }
            },
            onDismiss = { exporting = false },
        )
    }
}

/** Writes [text] as UTF-8 to the document the user picked. False on any failure, so the snackbar can say so. */
private suspend fun writeText(context: Context, uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
    }.getOrDefault(false)
}

/** Nothing saved yet: a warm pointer to where saving happens (the reader's sentence long-press). */
@Composable
private fun EmptyArchive(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                painterResource(R.drawable.ic_format_quote),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp),
            )
            Text(
                stringResource(R.string.quotes_empty_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp).semantics { heading() },
            )
            Text(
                stringResource(R.string.quotes_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
