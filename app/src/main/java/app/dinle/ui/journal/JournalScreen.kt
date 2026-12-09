package app.dinle.ui.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.dinle.AppContainer
import app.dinle.R
import app.dinle.core.model.BookId
import app.dinle.ui.common.AppBarActions
import app.dinle.ui.common.DailyGoalSheet
import app.dinle.ui.common.screenMargin
import app.dinle.ui.library.PendingBookSheet
import app.dinle.ui.nav.Navigator
import app.dinle.ui.nav.Route
import app.dinle.ui.theme.CardShape
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The Journal tab: streaks, a month of activity, where the time went, and this year's finished books.
 * Sections are independent keyed items; each one after the header opens with a SectionTitle, whose own top
 * padding gives the even 24dp rhythm, so v1.2 can slot a section in after "header" without touching the others.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalScreen(container: AppContainer, navigator: Navigator) {
    val vm: JournalViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                JournalViewModel(
                    container.readingStatsRepository,
                    container.settingsRepository,
                    container.bookRepository,
                    container.shelfRepository.observeMemberships(),
                )
            }
        },
    )
    val state by vm.state.collectAsStateWithLifecycle()
    // v1.2: only the count is shown here; the archive screen owns the list.
    val savedCount by remember(container) { container.bookmarkRepository.observeAll().map { it.size } }
        .collectAsStateWithLifecycle(initialValue = 0)
    var editingGoal by rememberSaveable { mutableStateOf(false) }
    // v1.3: a finished book can be pending (restored without its EPUB); it gets the link sheet, never the reader.
    var pendingFor by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_journal)) },
                actions = {
                    AppBarActions(onVoices = { navigator.push(Route.Models) }, onSettings = { navigator.push(Route.Settings) })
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
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = margin, end = margin, top = 8.dp, bottom = 32.dp),
        ) {
            item(key = "header") { SummaryHeader(state, onEditGoal = { editingGoal = true }) }
            item(key = "quotes") { QuotesEntryCard(savedCount, onOpen = { navigator.push(Route.Quotes) }) }
            item(key = "activity") {
                MonthHeatmap(
                    month = state.month,
                    today = state.today,
                    dailySeconds = state.dailySeconds,
                    goalMinutes = state.goalMinutes,
                    canGoNext = state.canGoNext,
                    onPrevious = vm::previousMonth,
                    onNext = vm::nextMonth,
                )
            }
            item(key = "breakdown") { BreakdownBars(state.monthBreakdown) }
            item(key = "finished") {
                FinishedShelf(
                    state.finishedThisYear,
                    onOpen = { book ->
                        if (book.id in state.pendingIds) pendingFor = book.id.value else navigator.push(Route.Reader(book.id))
                    },
                )
            }
        }
    }

    if (editingGoal) {
        DailyGoalSheet(minutes = state.goalMinutes, onChange = vm::setGoal, onDismiss = { editingGoal = false })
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
}

/** v1.2: the way into Bookmarks & Quotes, right below the summary. */
@Composable
private fun QuotesEntryCard(count: Int, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onOpen,
        shape = CardShape,
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
    ) {
        Row(
            Modifier.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_format_quote), contentDescription = null, tint = colors.primary, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.journal_quotes_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    if (count > 0) pluralStringResource(R.plurals.journal_quotes_count, count, count) else stringResource(R.string.journal_quotes_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}
