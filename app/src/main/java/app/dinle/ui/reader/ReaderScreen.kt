package app.dinle.ui.reader

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.dinle.AppContainer
import app.dinle.R
import app.dinle.core.model.BlockKind
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.ChapterText
import app.dinle.core.model.TextSegment
import app.dinle.core.tts.EngineKind
import app.dinle.data.PageFlipMode
import app.dinle.data.db.BookmarkKind
import app.dinle.fonts.resolveReaderFont
import app.dinle.playback.PlaybackEvent
import app.dinle.playback.ResourceGovernor
import app.dinle.ui.cast.VoiceCastScreen
import app.dinle.ui.cast.voiceCastViewModel
import app.dinle.ui.nav.ReaderJump
import app.dinle.ui.pronunciation.BookPronunciationSheet
import app.dinle.ui.reader.paging.PageSlice
import app.dinle.ui.reader.paging.lineAnchorOffset
import app.dinle.ui.theme.CardShape
import app.dinle.ui.theme.DinleTheme
import app.dinle.ui.theme.DurationMedium
import app.dinle.ui.theme.DurationShort
import app.dinle.ui.theme.EmphasizedEasing
import app.dinle.ui.theme.LocalPalette
import app.dinle.ui.theme.Palette
import app.dinle.ui.theme.TABULAR_NUMS
import app.dinle.ui.theme.bookTextStyle
import app.dinle.ui.theme.resolve
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
fun ReaderScreen(
    container: AppContainer,
    bookId: BookId,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    /** v1.2: open at a saved sentence (from Bookmarks & Quotes) instead of the saved place; applied once. */
    jump: ReaderJump? = null,
) {
    val vm: ReaderViewModel = viewModel(
        key = "reader-${bookId.value}",
        factory = viewModelFactory {
            initializer {
                ReaderViewModel(
                    bookId, container.bookRepository, container.positionRepository,
                    container.chapterTextCache, container.epubImporter, container.settingsRepository,
                    container.playback, container.playbackEngine.events, container.playbackEngine.sleepTimer,
                    container.modelRepository.observeModels(), container.playbackEngine::voiceChanged,
                    container.bookmarkRepository, container.pronunciationRepository,
                )
            }
        },
    )
    // The VM outlives this route (Activity-scoped), so the jump is a one-shot per visit, not a constructor argument.
    var jumpDone by rememberSaveable(jump) { mutableStateOf(false) }
    LaunchedEffect(jump) {
        if (jump != null && !jumpDone) {
            jumpDone = true
            vm.jumpTo(jump)
        }
    }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    // §4.6: the whole reader (bars, sheets, dialogs) takes the reader theme's palette.
    val palette = settings.readerTheme.resolve(systemDark)
    SystemBarsFor(palette, systemDark)
    // v1.4 §5: the reader window's own brightness; restored to the system's when the reader leaves.
    ReaderWindowBrightness(settings, palette)
    DinleTheme(palette) {
        ReaderContent(container, vm, onBack, onOpenModels)
    }
}

/** Status- and navigation-bar icons follow the reader's palette, and go back to the system's on leaving. */
@Composable
private fun SystemBarsFor(palette: Palette, systemDark: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    DisposableEffect(palette, systemDark) {
        val bars = WindowCompat.getInsetsController(window, view)
        bars.isAppearanceLightStatusBars = palette.isLight
        bars.isAppearanceLightNavigationBars = palette.isLight
        onDispose {
            bars.isAppearanceLightStatusBars = !systemDark
            bars.isAppearanceLightNavigationBars = !systemDark
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderContent(container: AppContainer, vm: ReaderViewModel, onBack: () -> Unit, onOpenModels: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val bookmarks by vm.bookmarks.collectAsStateWithLifecycle()
    val contents by vm.contents.collectAsStateWithLifecycle()
    // v1.4.0 polish: the leading cover page's spine index, once its picture is confirmed.
    val cover by vm.cover.collectAsStateWithLifecycle()
    val ruleCount by vm.pronunciationRuleCount.collectAsStateWithLifecycle()
    // The sentence the pronunciation sheet previews (the long-pressed one), or null when opened from Listening.
    var pronunciationSample by rememberSaveable { mutableStateOf<String?>(null) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val listen by vm.listen.collectAsStateWithLifecycle()
    val voice by vm.voice.collectAsStateWithLifecycle()
    var sheet by rememberSaveable { mutableStateOf<ReaderSheet?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(vm) {
        vm.events.collect { event ->
            if (event is PlaybackEvent.AutoEco) {
                val result = snackbar.showSnackbar(
                    message = resources.getString(
                        if (event.cause == ResourceGovernor.Cause.RUNWAY) R.string.autoeco_runway else R.string.autoeco_hot,
                    ),
                    actionLabel = resources.getString(R.string.autoeco_use_quality),
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) vm.useEngine(EngineKind.QUALITY)
            }
        }
    }
    // The list registers how to read its viewport; Play asks it at press time (§3.1 resolution).
    val probe = remember { ViewportProbe() }
    val book = state.book
    val chapter = state.chapter
    val engine = listen.engine ?: settings.engine
    // v1.4 §4.1: the chosen font; an id that no longer resolves (deleted custom font) reads as Literata.
    val fontRepository = container.customFontRepository
    val customFonts by fontRepository.fonts.collectAsStateWithLifecycle()
    val readerFont = remember(settings.fontId, customFonts) {
        resolveReaderFont(settings.fontId, customFonts, fontRepository::loadFamily)
    }
    // v1.4 §3.1: VERTICAL is the v1.3 list; HORIZONTAL pages. The mode is a UI preference: playback keeps running.
    val horizontal = settings.pageFlipMode == PageFlipMode.HORIZONTAL
    PageFlipModeSwitchEffect(settings.pageFlipMode, vm)
    // HORIZONTAL's middle-tap toggle; VERTICAL always shows its chrome.
    var chromeHidden by rememberSaveable { mutableStateOf(false) }
    val chromeVisible = !horizontal || !chromeHidden

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            ChromeSlot(chromeVisible, onReveal = { chromeHidden = false }) {
                ReaderTopBar(
                    book, state.chapterIndex, cover, onBack,
                    onSearch = { sheet = ReaderSheet.Search },
                    onContents = { sheet = ReaderSheet.Contents },
                    onText = { sheet = ReaderSheet.Text },
                )
            }
        },
        bottomBar = {
            if (book != null) ChromeSlot(chromeVisible, onReveal = { chromeHidden = false }) {
                // The audible (or last spoken) sentence's place in the displayed chapter.
                val progressRef = chapter?.let { if (listen.active) listen.current else vm.lastSpoken(it) }
                val chapterProgress = if (chapter != null && progressRef?.chapterIndex == chapter.chapterIndex && chapter.segments.isNotEmpty()) {
                    (progressRef.segmentIndex + 1f) / chapter.segments.size
                } else {
                    null
                }
                ListenBar(
                    listen = listen,
                    engine = engine,
                    speed = settings.speed,
                    chapterProgress = chapterProgress,
                    onPlayPause = { if (horizontal) vm.onPlayPausePage(probe.readPage()) else vm.onPlayPause(probe.read()) },
                    onSkip = vm::skip,
                    onOpenListening = { sheet = ReaderSheet.Listening },
                    onOpenModels = onOpenModels,
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val error = state.error
            when {
                error != null -> ReaderErrorView(
                    error,
                    onRetry = { vm.openChapter(state.chapterIndex) },
                    onBack = onBack,
                    modifier = Modifier.align(Alignment.Center),
                )
                book == null || chapter == null -> Loading(Modifier.align(Alignment.Center))
                else -> {
                    val bookStyle = bookTextStyle(
                        settings.fontScale, settings.lineHeight, rememberReaderTextShaping(book.language),
                        MaterialTheme.colorScheme.onSurface, readerFont.family,
                    )
                    // key: a new chapter gets a fresh list (or pager) state and layout cache.
                    key(state.chapterIndex) {
                        val saved = savedOffsets(bookmarks, state.chapterIndex)
                        if (horizontal) {
                            ReaderPager(
                                book, state, chapter, listen, bookStyle, vm, probe, onBack, saved,
                                onToggleChrome = { chromeHidden = !chromeHidden },
                                chromeVisible = chromeVisible,
                                cover = cover,
                            )
                        } else if (cover != null && state.chapterIndex == cover) {
                            CoverScroll(book, ReadableChapters.next(book.chapters, state.chapterIndex), vm, onBack)
                        } else {
                            ChapterList(book, state, chapter, listen, bookStyle, vm, probe, onBack, saved, cover)
                        }
                    }
                    // HORIZONTAL draws "Return to audio" itself, just above its page band (§14.3), so it never
                    // overlaps the page row; VERTICAL keeps the v1.3 pill.
                    if (!horizontal) {
                        ReturnPill(
                            visible = listen.active && !state.follow,
                            onClick = vm::returnToAudio,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                        )
                    }
                }
            }
            // v1.4 §5: an overlay below the pinned top bar; it never moves the text (D14). Part of the chrome.
            if (chromeVisible) BrightnessStrip(settings, vm::updateSettings, Modifier.align(Alignment.TopCenter))
        }
    }

    when (sheet) {
        ReaderSheet.Contents -> book?.let {
            ContentsSheet(
                it,
                state.chapterIndex,
                listen,
                bookmarks = bookmarks,
                contents = contents,
                currentOffset = vm.anchorOffset,
                // The audible sentence's start when its chapter is the one shown; else that chapter's start.
                audible = listen.current?.takeIf { listen.engaged }?.let { ref ->
                    ref.chapterIndex to (chapter?.takeIf { it.chapterIndex == ref.chapterIndex }?.segments?.getOrNull(ref.segmentIndex)?.start ?: 0)
                },
                onOpenEntry = { chapterIndex, charOffset -> sheet = null; vm.openContentsEntry(chapterIndex, charOffset) },
                onOpenBookmark = { b -> sheet = null; vm.jumpTo(ReaderJump(b.chapterIndex, b.charOffset)) },
                onDeleteBookmark = { b -> vm.deleteBookmark(b.id) },
                onDismiss = { sheet = null },
            )
        }
        ReaderSheet.Search -> book?.let {
            SearchSheet(
                vm.search,
                it,
                // Same path as a quote opened from the Journal: both modes land on the hit's sentence (§13.4).
                onOpen = { hit -> sheet = null; vm.jumpTo(ReaderJump(hit.chapterIndex, hit.charOffset)) },
                onDismiss = { sheet = null },
            )
        }
        ReaderSheet.Text -> TextThemeSheet(settings, vm, container.customFontRepository, onDismiss = { sheet = null })
        ReaderSheet.Listening -> {
            val castVm = book?.let { voiceCastViewModel(container, it) }
            val cast = castVm?.state?.collectAsStateWithLifecycle()?.value
            ListeningSheet(
                listen, engine, settings.speed, voice, vm,
                pronunciationRuleCount = ruleCount,
                onOpenPronunciation = {
                    pronunciationSample = null
                    sheet = ReaderSheet.Pronunciation
                },
                onDismiss = { sheet = null },
                cast = cast,
                onVoiceMode = { castVm?.setMode(it) },
                onOpenVoiceCast = { sheet = ReaderSheet.VoiceCast },
            )
        }
        // v1.5.0: full screen over the reader; back returns to the Listening sheet it was opened from.
        ReaderSheet.VoiceCast -> book?.let {
            VoiceCastScreen(voiceCastViewModel(container, it), onDismiss = { sheet = ReaderSheet.Listening })
        }
        ReaderSheet.Pronunciation -> book?.let {
            BookPronunciationSheet(container, it, pronunciationSample, onDismiss = { sheet = null })
        }
        null -> Unit
    }

    // v1.2: long-press actions on one sentence. Saved rows are matched by offset, like every persisted position.
    val actionSegment = state.actionSegment
    val actionText = actionSegment?.let(vm::sentenceText)
    if (actionSegment != null && actionText != null && sheet == null) {
        // Reads vm.bookmarks.value; `bookmarks` above is collected here, so a change recomposes this.
        val bookmark = vm.savedOn(actionSegment, BookmarkKind.BOOKMARK)
        val quote = vm.savedOn(actionSegment, BookmarkKind.QUOTE)
        SentenceActionSheet(
            sentenceText = actionText,
            bookmarked = bookmark != null,
            quote = quote,
            onToggleBookmark = { vm.toggleBookmark(actionSegment) },
            onSaveQuote = { note ->
                vm.saveQuote(actionSegment, note)
                vm.closeSentenceActions()
            },
            onRemoveQuote = {
                quote?.let { vm.deleteBookmark(it.id) }
                vm.closeSentenceActions()
            },
            onFixPronunciation = {
                pronunciationSample = actionText
                vm.closeSentenceActions()
                sheet = ReaderSheet.Pronunciation
            },
            onDismiss = vm::closeSentenceActions,
            onListenFromHere = { vm.listenFrom(actionSegment) },
        )
    }
}

private enum class ReaderSheet { Search, Contents, Text, Listening, Pronunciation, VoiceCast }

/**
 * v1.4 §3.1: a change of page-flip mode while a chapter is shown lands the new view on the audible sentence (while
 * listening) or the anchor. The first mode seen (screen entry, rotation) is not a switch.
 */
@Composable
private fun PageFlipModeSwitchEffect(mode: PageFlipMode, vm: ReaderViewModel) {
    var shown by remember { mutableStateOf<PageFlipMode?>(null) }
    LaunchedEffect(mode) {
        val previous = shown
        shown = mode
        if (previous != null && previous != mode) vm.onPageFlipModeChanged(mode)
    }
}

/**
 * v1.4 §3.1 chrome (top bar, ListenBar) in HORIZONTAL. The Scaffold slot keeps its size whether shown or hidden, so
 * the page area never changes and hiding never re-paginates (D14); hidden, the bar fades out, leaves the
 * accessibility tree, and a tap on its place brings the chrome back instead of reaching the invisible buttons.
 * Visible (always, in VERTICAL) it is the bar exactly as before.
 */
@Composable
private fun ChromeSlot(visible: Boolean, onReveal: () -> Unit, content: @Composable () -> Unit) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(DurationShort), label = "chrome")
    Box {
        Box(Modifier.graphicsLayer { this.alpha = alpha }.then(if (visible) Modifier else Modifier.clearAndSetSemantics {})) {
            content()
        }
        if (!visible) {
            val reveal by rememberUpdatedState(onReveal)
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { reveal() } })
        }
    }
}

/** Start offsets of the saved sentences in [chapterIndex] (bookmarks and quotes alike). */
private fun savedOffsets(bookmarks: List<app.dinle.data.db.BookmarkEntity>, chapterIndex: Int): Set<Int> =
    bookmarks.asSequence().filter { it.chapterIndex == chapterIndex }.map { it.charOffset }.toSet()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderTopBar(
    book: Book?,
    chapterIndex: Int,
    cover: Int?,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onContents: () -> Unit,
    onText: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    // Pinned (D14): the viewport height must not change while a chapter is shown.
    TopAppBar(
        title = {
            Column {
                Text(book?.title.orEmpty(), style = rememberReaderTextShaping(book?.language).applyTo(MaterialTheme.typography.titleMedium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val chapterTitle = book?.chapters?.getOrNull(chapterIndex)?.title.orEmpty()
                Text(
                    when {
                        book == null -> ""
                        // v1.4.0 polish: the cover page is "Cover" / "Kapak", never a numbered chapter.
                        chapterIndex == cover -> stringResource(R.string.reader_cover)
                        chapterTitle.isBlank() -> stringResource(R.string.chapter_number, ReadableChapters.displayNumber(book.chapters, chapterIndex))
                        else -> chapterTitle
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
            }
        },
        actions = {
            // v1.4 rc2 §13.4: search sits directly left of Contents.
            IconButton(onClick = onSearch, enabled = book != null) {
                Icon(painterResource(R.drawable.ic_search), contentDescription = stringResource(R.string.reader_search))
            }
            IconButton(onClick = onContents, enabled = book != null) {
                Icon(painterResource(R.drawable.ic_toc), contentDescription = stringResource(R.string.reader_contents))
            }
            IconButton(onClick = onText) {
                Icon(painterResource(R.drawable.ic_text_format), contentDescription = stringResource(R.string.reader_text_and_theme))
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface, scrolledContainerColor = colors.surface),
        modifier = Modifier.drawBehind {
            val y = size.height - 0.5.dp.toPx()
            drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        },
    )
}

@Composable
private fun Loading(modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
        Text(
            stringResource(R.string.reader_opening),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun ReaderErrorView(error: ReaderError, onRetry: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.widthIn(max = 360.dp).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            painterResource(R.drawable.ic_info),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        Text(
            stringResource(
                when (error) {
                    ReaderError.BookMissing -> R.string.reader_error_book_missing
                    ReaderError.ChapterUnreadable -> R.string.reader_error_chapter
                },
            ),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
        )
        if (error == ReaderError.ChapterUnreadable) {
            OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.action_try_again)) }
        }
        TextButton(onClick = onBack) { Text(stringResource(R.string.action_back_to_library)) }
    }
}

/** Overlays the list or pages (it never resizes the viewport); only while listening and not following. */
@Composable
internal fun ReturnPill(visible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(DurationMedium, easing = EmphasizedEasing)) + slideInVertically(tween(DurationMedium)) { it / 2 },
        exit = fadeOut(tween(DurationShort)),
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = if (LocalPalette.current.isLight) 3.dp else 0.dp,
            modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
            Row(
                Modifier.height(40.dp).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_graphic_eq), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.reader_return_to_audio), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Lets the bottom bar read the list's viewport on demand; set by the chapter list currently shown. */
class ViewportProbe {
    var reader: (() -> Viewport?)? = null

    /** v1.4 HORIZONTAL: the page shown now, set by the pager. */
    var pageReader: (() -> PageSlice?)? = null

    fun read(): Viewport? = reader?.invoke()

    fun readPage(): PageSlice? = pageReader?.invoke()
}

@Composable
private fun ChapterList(
    book: Book,
    state: ReaderUiState,
    chapter: ChapterText,
    listen: ListenState,
    bookStyle: TextStyle,
    vm: ReaderViewModel,
    probe: ViewportProbe,
    onBack: () -> Unit,
    savedStarts: Set<Int>,
    cover: Int?,
) {
    val listState = rememberLazyListState()
    // Book-derived titles are set in Literata too: they get the same shaping as the body (N8).
    val shaping = rememberReaderTextShaping(book.language)
    // Cached per visible block (§3.1 viewport anchor); entries leave with their items.
    val layouts = remember { mutableStateMapOf<Int, TextLayoutResult>() }
    val topGapPx = with(LocalDensity.current) { RESTORE_TOP_GAP.toPx() }
    // Half a line between blocks (spec §5.3); spacing goes between items, never above a block's text.
    val blockGap = with(LocalDensity.current) { (bookStyle.lineHeight * 0.5f).toDp() }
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
    VerticalAnchorEffect(listState, layouts, chapter, topGapPx, vm)
    ManualSaveEffect(listState, chapter, layouts, vm, onDirty = { unsavedScroll = it }, isDirty = { unsavedScroll })
    FollowEffect(listState, layouts, chapter, spoken.takeIf { listen.active && state.follow && state.restore == null })

    LazyColumn(
        state = listState,
        modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(blockGap),
    ) {
        item(key = "prev") {
            ChapterHeader(book, chapter, state.chapterIndex, cover, shaping, onPrevious = vm::openChapter)
        }
        if (chapter.blocks.isEmpty()) {
            item(key = "empty") {
                Text(
                    stringResource(R.string.reader_empty_chapter),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }
        items(count = chapter.blocks.size, key = { "b$it" }) { b ->
            val block = chapter.blocks[b]
            val text = remember(chapter, b) { chapter.text.substring(block.start, block.end) }
            fun local(seg: TextSegment?) = seg?.takeIf { it.blockIndex == b }?.let { (it.start - block.start) until (it.end - block.start) }
            // v1.2: saved sentences of this block, found by their start offset.
            val saved = if (savedStarts.isEmpty()) {
                emptyList()
            } else {
                remember(chapter, b, savedStarts) {
                    chapter.segments.filter { it.blockIndex == b && it.start in savedStarts }.mapNotNull(::local)
                }
            }
            val marks = if (selected?.blockIndex != b && spoken?.blockIndex != b && saved.isEmpty()) {
                BlockMarks.NONE
            } else {
                BlockMarks(
                    playing = local(spoken).takeIf { listen.active },
                    spoken = local(spoken).takeIf { !listen.active },
                    selected = local(selected),
                    saved = saved,
                )
            }
            DisposableEffect(b) { onDispose { layouts.remove(b) } }
            ReaderBlock(
                text = text,
                kind = block.kind,
                marks = marks,
                bookStyle = bookStyle,
                onLayout = { layouts[b] = it },
                onTap = { vm.onTap(b, it) },
                onLongPress = { vm.onLongPress(b, it) },
            )
        }
        item(key = "next") {
            val next = ReadableChapters.next(book.chapters, state.chapterIndex)?.let { book.chapters[it] }
            if (next != null) {
                NextChapterCard(next.title, ReadableChapters.displayNumber(book.chapters, next.index), shaping, onOpen = { vm.openChapter(next.index) })
            } else {
                TheEnd(onBack)
            }
        }
    }
}

/**
 * v1.4 §3.3: reports the sentence at the restore gap (48 dp below the top) as the reading anchor, so a switch to
 * pages lands where this list is. Read where a restore puts a sentence, so a round trip between the modes is stable.
 * Nothing on screen changes; the ViewModel ignores it while a restore is pending.
 */
@Composable
private fun VerticalAnchorEffect(
    listState: LazyListState,
    layouts: SnapshotStateMap<Int, TextLayoutResult>,
    chapter: ChapterText,
    topGapPx: Float,
    vm: ReaderViewModel,
) {
    LaunchedEffect(listState, chapter) {
        snapshotFlow { gapAnchor(listState, chapter, layouts, topGapPx) }
            .filterNotNull()
            .collect { vm.onVerticalAnchor(chapter.chapterIndex, it) }
    }
}

/** The anchor offset of the line at [gapPx] in the list's viewport; null before the first layout. */
private fun gapAnchor(listState: LazyListState, chapter: ChapterText, layouts: Map<Int, TextLayoutResult>, gapPx: Float): Int? {
    val items = listState.layoutInfo.visibleItemsInfo
    // The first item reaching below the gap (one in the spacing above it counts from its first line).
    val item = items.firstOrNull { it.offset + it.size > gapPx } ?: return null
    val b = item.index - FIRST_BLOCK_ITEM
    return when {
        b < 0 -> 0 // the chapter header: the chapter start
        b >= chapter.blocks.size -> chapter.text.length // the next-chapter card: the chapter end
        else -> {
            val block = chapter.blocks[b]
            val layout = layouts[b] ?: return viewportAnchorOffset(chapter, b, null)
            // +1 px: a restore's scroll can leave the line top a fraction above the gap.
            val line = layout.getLineForVerticalPosition((gapPx - item.offset).coerceAtLeast(0f) + 1f)
            lineAnchorOffset(chapter, block.start + layout.getLineStart(line), block.start + layout.getLineEnd(line))
        }
    }
}

/** Item 0, the only place for the chapter header (I2): previous link, "Chapter n of m", the title and a rule. */
@Composable
private fun ChapterHeader(book: Book, chapter: ChapterText, index: Int, cover: Int?, shaping: ReaderTextShaping, onPrevious: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp)) {
        // Textless spine items are stepped over; before the first real chapter only the cover page, if there is one.
        val prev = ReadableChapters.previous(book.chapters, index, cover)?.let { book.chapters[it] }
        if (prev != null) {
            TextButton(onClick = { onPrevious(prev.index) }) {
                Text(stringResource(R.string.reader_previous_chapter), style = MaterialTheme.typography.labelLarge, color = colors.primary)
            }
        }
        Spacer(Modifier.height(if (prev != null) 16.dp else 32.dp))
        Text(
            // Counted over the chapters with text: a cover-first book's spine 1 is "Chapter 1 of 12".
            stringResource(R.string.chapter_of, ReadableChapters.displayNumber(book.chapters, index), ReadableChapters.displayTotal(book.chapters)),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_NUMS),
            color = colors.onSurfaceVariant,
        )
        val title = book.chapters.getOrNull(index)?.title.orEmpty()
        if (title.isNotBlank() && !firstBlockRepeats(chapter, title)) {
            Text(
                title,
                style = shaping.applyTo(MaterialTheme.typography.headlineSmall),
                color = colors.onSurface,
                modifier = Modifier.padding(top = 4.dp).semantics { heading() },
            )
        }
        Box(Modifier.padding(top = 16.dp).width(48.dp).height(1.dp).drawBehind { drawRect(colors.outlineVariant) })
    }
}

/** The chapter's first block is a HEADING saying the title already: don't print it twice. */
internal fun firstBlockRepeats(chapter: ChapterText, title: String): Boolean {
    val first = chapter.blocks.firstOrNull()?.takeIf { it.kind == BlockKind.HEADING } ?: return false
    fun norm(s: String) = s.trim().replace(Regex("\\s+"), " ").lowercase()
    return norm(chapter.text.substring(first.start, first.end)) == norm(title)
}

@Composable
internal fun NextChapterCard(title: String, number: Int, shaping: ReaderTextShaping, onOpen: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 48.dp)) {
        Surface(onClick = onOpen, color = MaterialTheme.colorScheme.surfaceContainerLow, shape = CardShape, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.reader_next_chapter),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        // [number] is the displayed one (ReadableChapters.displayNumber), not the spine index.
                        title.ifBlank { stringResource(R.string.chapter_number, number) },
                        style = shaping.applyTo(MaterialTheme.typography.titleMedium),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
            }
        }
    }
}

@Composable
internal fun TheEnd(onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 48.dp, bottom = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(R.string.reader_the_end),
            style = MaterialTheme.typography.headlineSmall.copy(fontStyle = FontStyle.Italic),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(Modifier.padding(vertical = 16.dp).width(48.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        TextButton(onClick = onBack) { Text(stringResource(R.string.action_back_to_library)) }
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
