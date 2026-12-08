package app.dinle.ui.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.dinle.AppContainer
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.ChapterText
import app.dinle.core.model.TextSegment
import app.dinle.playback.PlaybackEvent
import app.dinle.playback.ResourceGovernor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** LazyColumn item 0 is the "previous chapter" row, so block b is item b + 1. */
private const val FIRST_BLOCK_ITEM = 1
private const val MANUAL_SAVE_IDLE_MS = 800L
private const val FOLLOW_BAND_TOP = 0.15f
private const val FOLLOW_BAND_BOTTOM = 0.75f
private const val FOLLOW_TARGET = 0.30f
private const val LAYOUT_WAIT_MS = 1_000L
private val RESTORE_TOP_GAP = 48.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(container: AppContainer, bookId: BookId, onBack: () -> Unit) {
    val vm: ReaderViewModel = viewModel(
        key = "reader-${bookId.value}",
        factory = viewModelFactory {
            initializer {
                ReaderViewModel(
                    bookId, container.bookRepository, container.positionRepository,
                    container.chapterTextCache, container.epubImporter, container.settingsRepository,
                    container.playback, container.playbackEngine.events, container.playbackEngine.sleepTimer,
                    container.modelRepository.observeModels(), container.playbackEngine::voiceChanged,
                )
            }
        },
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val listen by vm.listen.collectAsStateWithLifecycle()
    val voice by vm.voice.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf<ReaderSheet?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) {
        vm.events.collect { event ->
            if (event is PlaybackEvent.AutoEco) {
                snackbar.showSnackbar(
                    when (event.cause) {
                        ResourceGovernor.Cause.RUNWAY ->
                            "Quality can't keep up on this phone right now: switched to Eco. Tap Eco to go back to Quality."
                        else -> "The phone is very hot: switched to Eco. Tap Eco to go back to Quality."
                    },
                )
            }
        }
    }
    // The list registers how to read its viewport; Play asks it at press time (§3.1 resolution).
    val probe = remember { ViewportProbe() }
    val book = state.book
    val chapter = state.chapter

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        book?.chapters?.getOrNull(state.chapterIndex)?.title ?: book?.title.orEmpty(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = {
                    TextButton(onClick = { sheet = ReaderSheet.Contents }, enabled = book != null) { Text("Contents") }
                    TextButton(onClick = { sheet = ReaderSheet.Text }) { Text("Aa") }
                },
            )
        },
        bottomBar = {
            if (book != null) {
                ListenBar(
                    listen = listen,
                    engine = listen.engine ?: settings.engine,
                    onPlayPause = { vm.onPlayPause(probe.read()) },
                    onSkip = vm::skip,
                    onToggleEngine = vm::toggleEngine,
                    speed = settings.speed,
                    onSpeed = { sheet = ReaderSheet.Speed },
                    onSleep = { sheet = ReaderSheet.Sleep },
                    voice = voice?.current,
                    onVoice = { sheet = ReaderSheet.Voice },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.error != null -> Text(state.error.orEmpty(), Modifier.align(Alignment.Center))
                book == null || chapter == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                else -> {
                    val baseStyle = MaterialTheme.typography.bodyLarge.let {
                        val size = 18.sp * settings.fontScale
                        it.copy(fontSize = size, lineHeight = size * settings.lineHeight)
                    }
                    // key: a new chapter gets a fresh list state and layout cache.
                    key(state.chapterIndex) {
                        ChapterList(book, state, chapter, listen, baseStyle, vm, probe)
                    }
                    if (listen.active && !state.follow) {
                        AssistChip(
                            onClick = vm::returnToAudio,
                            label = { Text("Return to audio") },
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                        )
                    }
                }
            }
        }
    }

    when (sheet) {
        ReaderSheet.Contents -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            LazyColumn {
                itemsIndexed(book?.chapters.orEmpty()) { i, ch ->
                    ListItem(
                        headlineContent = { Text(ch.title) },
                        trailingContent = { if (i == state.chapterIndex) Text("•") },
                        modifier = Modifier.fillMaxWidth().clickable { sheet = null; vm.openChapter(i) },
                    )
                }
            }
        }
        ReaderSheet.Text -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Stepper("Font size", String.format(Locale.ROOT, "%.0f%%", settings.fontScale * 100), { vm.setFontScale(-0.1f) }, { vm.setFontScale(0.1f) })
                Stepper("Line height", String.format(Locale.ROOT, "%.1f", settings.lineHeight), { vm.setLineHeight(-0.1f) }, { vm.setLineHeight(0.1f) })
            }
        }
        ReaderSheet.Speed -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            SpeedSheet(settings.speed) { sheet = null; vm.setSpeed(it) }
        }
        ReaderSheet.Voice -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            voice?.let { v -> VoiceList(v.count, v.current) { sheet = null; vm.setVoice(it) } }
        }
        ReaderSheet.Sleep -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            SleepSheet(listen.sleepTimer) { sheet = null; vm.setSleepTimer(it) }
        }
        null -> Unit
    }
}

private enum class ReaderSheet { Contents, Text, Speed, Voice, Sleep }

/** Lets the bottom bar read the list's viewport on demand; set by the chapter list currently shown. */
class ViewportProbe {
    var reader: (() -> Viewport?)? = null

    fun read(): Viewport? = reader?.invoke()
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f))
        OutlinedButton(onClick = onMinus) { Text("−") }
        Text(value, Modifier.padding(horizontal = 12.dp))
        OutlinedButton(onClick = onPlus) { Text("+") }
    }
}

@Composable
private fun ChapterList(
    book: Book,
    state: ReaderUiState,
    chapter: ChapterText,
    listen: ListenState,
    baseStyle: TextStyle,
    vm: ReaderViewModel,
    probe: ViewportProbe,
) {
    val listState = rememberLazyListState()
    // Cached per visible block (§3.1 viewport anchor); entries leave with their items.
    val layouts = remember { mutableStateMapOf<Int, TextLayoutResult>() }
    val topGapPx = with(LocalDensity.current) { RESTORE_TOP_GAP.toPx() }
    val selected = state.selectedSegment?.let { chapter.segments.getOrNull(it) }
    // Audible segment while active; the last spoken one (dim underline) otherwise. Only if it is in this chapter.
    val spokenRef = if (listen.active) listen.current else vm.lastSpoken(chapter)
    val spoken = spokenRef?.takeIf { it.chapterIndex == chapter.chapterIndex }?.let { chapter.segments.getOrNull(it.segmentIndex) }
    var unsavedScroll by remember { mutableStateOf(false) }

    val currentChapter by rememberUpdatedState(chapter)
    DisposableEffect(listState, probe) {
        probe.reader = { readViewport(listState, currentChapter, layouts) }
        onDispose { probe.reader = null }
    }
    RestoreEffect(state.restore, listState, layouts, topGapPx, vm)
    ManualSaveEffect(listState, chapter, layouts, vm, onDirty = { unsavedScroll = it }, isDirty = { unsavedScroll })
    FollowEffect(listState, layouts, chapter, spoken.takeIf { listen.active && state.follow && state.restore == null })

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "prev") {
            val prev = book.chapters.getOrNull(state.chapterIndex - 1)
            if (prev != null) {
                TextButton(onClick = { vm.openChapter(prev.index) }) { Text("← ${prev.title}") }
            } else {
                Box(Modifier.padding(top = 8.dp))
            }
        }
        if (chapter.blocks.isEmpty()) {
            item(key = "empty") { Text("This chapter has no text.") }
        }
        items(count = chapter.blocks.size, key = { "b$it" }) { b ->
            val block = chapter.blocks[b]
            val text = remember(chapter, b) { chapter.text.substring(block.start, block.end) }
            fun local(seg: TextSegment?) = seg?.takeIf { it.blockIndex == b }?.let { (it.start - block.start) until (it.end - block.start) }
            val marks = if (selected?.blockIndex != b && spoken?.blockIndex != b) {
                BlockMarks.NONE
            } else {
                BlockMarks(
                    playing = local(spoken).takeIf { listen.active },
                    spoken = local(spoken).takeIf { !listen.active },
                    selected = local(selected),
                )
            }
            DisposableEffect(b) { onDispose { layouts.remove(b) } }
            ReaderBlock(
                text = text,
                kind = block.kind,
                marks = marks,
                baseStyle = baseStyle,
                onLayout = { layouts[b] = it },
                onTap = { vm.onTap(b, it) },
            )
        }
        item(key = "next") {
            val next = book.chapters.getOrNull(state.chapterIndex + 1)
            if (next != null) {
                TextButton(onClick = { vm.openChapter(next.index) }, modifier = Modifier.padding(vertical = 24.dp)) {
                    Text("${next.title} →")
                }
            }
        }
    }
}

/** §3.1 restore: the saved segment's line sits 48 dp below the top of the viewport. */
@Composable
private fun RestoreEffect(
    target: RestoreTarget?,
    listState: LazyListState,
    layouts: SnapshotStateMap<Int, TextLayoutResult>,
    topGapPx: Float,
    vm: ReaderViewModel,
) {
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        if (target.blockIndex == 0 && target.localOffset == 0) {
            listState.scrollToItem(0)
        } else {
            listState.scrollToItem(target.blockIndex + FIRST_BLOCK_ITEM)
            val layout = snapshotFlow { layouts[target.blockIndex] }.filterNotNull().first()
            val lineTop = layout.getLineTop(layout.getLineForOffset(target.localOffset))
            listState.scrollBy(lineTop - topGapPx)
        }
        vm.restoreDone()
    }
}

/**
 * MANUAL writes only follow a user drag (programmatic restore scrolls never write, or every open would
 * drift the position), and only after 800 ms of scroll idle. A drag still unsaved at Activity stop is saved then.
 */
@Composable
private fun ManualSaveEffect(
    listState: LazyListState,
    chapter: ChapterText,
    layouts: SnapshotStateMap<Int, TextLayoutResult>,
    vm: ReaderViewModel,
    onDirty: (Boolean) -> Unit,
    isDirty: () -> Boolean,
) {
    val currentChapter by rememberUpdatedState(chapter)
    fun viewport(): Viewport? = readViewport(listState, currentChapter, layouts)

    LaunchedEffect(listState) {
        launch {
            listState.interactionSource.interactions.collect {
                if (it is DragInteraction.Start) {
                    onDirty(true)
                    vm.onUserDrag()
                }
            }
        }
        snapshotFlow { listState.isScrollInProgress }.collectLatest { scrolling ->
            if (!scrolling && isDirty()) {
                delay(MANUAL_SAVE_IDLE_MS)
                viewport()?.let(vm::onViewportSettled)
                onDirty(false)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && isDirty()) {
                viewport()?.let(vm::onViewportSettled)
                onDirty(false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            // Leaving the reader (Back, chapter switch) within the idle window must not lose the scroll.
            if (isDirty()) viewport()?.let(vm::onViewportSettled)
        }
    }
}

/** The list's viewport in block terms, or null before the first layout. */
private fun readViewport(listState: LazyListState, chapter: ChapterText, layouts: Map<Int, TextLayoutResult>): Viewport? {
    val blocks = chapter.blocks.size
    val visible = listState.layoutInfo.visibleItemsInfo
        .filter { it.index >= FIRST_BLOCK_ITEM && it.index < FIRST_BLOCK_ITEM + blocks }
    val first = visible.firstOrNull { it.offset + it.size > 0 } ?: return null
    val firstBlock = first.index - FIRST_BLOCK_ITEM
    return Viewport(
        firstBlock = firstBlock,
        scrollOffsetInBlock = (-first.offset).coerceAtLeast(0),
        layout = layouts[firstBlock],
        visibleBlocks = (visible.first().index - FIRST_BLOCK_ITEM)..(visible.last().index - FIRST_BLOCK_ITEM),
    )
}

/**
 * §3.1 follow mode: when the audible segment's line leaves the band from 15 % to 75 % of the viewport, scroll so
 * that it sits at 30 %. Programmatic scrolls never count as user drags, so following never turns itself off.
 */
@Composable
private fun FollowEffect(
    listState: LazyListState,
    layouts: SnapshotStateMap<Int, TextLayoutResult>,
    chapter: ChapterText,
    segment: TextSegment?,
) {
    LaunchedEffect(segment) {
        val seg = segment ?: return@LaunchedEffect
        val item = seg.blockIndex + FIRST_BLOCK_ITEM
        val viewport = listState.layoutInfo.let { it.viewportEndOffset - it.viewportStartOffset }.toFloat()
        if (viewport <= 0f) return@LaunchedEffect
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == item }) listState.animateScrollToItem(item)
        val layout = withTimeoutOrNull(LAYOUT_WAIT_MS) { snapshotFlow { layouts[seg.blockIndex] }.filterNotNull().first() }
            ?: return@LaunchedEffect
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == item } ?: return@LaunchedEffect
        val localOffset = (seg.start - chapter.blocks[seg.blockIndex].start).coerceAtLeast(0)
        val lineY = info.offset + layout.getLineTop(layout.getLineForOffset(localOffset))
        if (lineY < FOLLOW_BAND_TOP * viewport || lineY > FOLLOW_BAND_BOTTOM * viewport) {
            listState.animateScrollBy(lineY - FOLLOW_TARGET * viewport)
        }
    }
}
