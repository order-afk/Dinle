package app.dinle.ui.reader

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocaleList
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dinle.R
import app.dinle.core.model.Book
import app.dinle.core.model.ChapterText
import app.dinle.ui.reader.paging.ChapterPaginator
import app.dinle.ui.reader.paging.PageFragment
import app.dinle.ui.reader.paging.PageJumpHistory
import app.dinle.ui.reader.paging.PageSlice
import app.dinle.ui.reader.paging.PagerOverlayLayout
import app.dinle.ui.reader.paging.PagerPages
import app.dinle.ui.reader.paging.TapZone
import app.dinle.ui.reader.paging.TextMeasurerBlockMeasurer
import app.dinle.ui.reader.paging.blockLocalOffset
import app.dinle.ui.reader.paging.followVoiceTarget
import app.dinle.ui.reader.paging.fragmentMarks
import app.dinle.ui.reader.paging.pageFragments
import app.dinle.ui.reader.paging.pageIndexFor
import app.dinle.ui.reader.paging.pendingSplitTurn
import app.dinle.ui.reader.paging.readerPageGeometry
import app.dinle.ui.reader.paging.splitTurnArmed
import app.dinle.ui.reader.paging.tapZone
import app.dinle.ui.theme.TABULAR_NUMS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** VERTICAL's column cap, so a page on a tablet keeps a readable measure. */
private val PAGE_MAX_WIDTH = 640.dp
private val PAGE_SIDE_PADDING = 24.dp

/** Air between the top bar and a page's first line. */
private val PAGE_TOP_PADDING = 16.dp

/** The page indicator's band under the page area; never part of the paginated height. */
private val INDICATOR_HEIGHT = PagerOverlayLayout.INDICATOR_DP.dp

/** Page 1's compact chapter header ("Chapter n of m", the title, a rule); passed to the paginator as its reserve. */
private val HEADER_RESERVE = 88.dp
private const val PAGE_SAVE_IDLE_MS = 800L
private const val TAG = "ReaderPager"

/**
 * v1.4 spec §3.1: the HORIZONTAL reader. The displayed chapter is paginated off the main thread for the current
 * font, size, line height and page box, shown in a [HorizontalPager] with a sentinel page at each end (settling there
 * opens the neighbouring chapter), and landed on the ViewModel's anchor offset (§3.3) every time it is paginated.
 * One gesture detector per page: a tap turns the page (outer quarters) or toggles the chrome (middle half); a
 * long-press opens the sentence's actions and never turns a page.
 */
@Composable
internal fun ReaderPager(
    book: Book,
    state: ReaderUiState,
    chapter: ChapterText,
    listen: ListenState,
    bookStyle: TextStyle,
    vm: ReaderViewModel,
    probe: ViewportProbe,
    onBack: () -> Unit,
    savedStarts: Set<Int>,
    onToggleChrome: () -> Unit,
    /** §13.3: the scrubber exists only while the chrome shows. */
    chromeVisible: Boolean,
) {
    // Saveable here, above the pagination: rotation re-paginates (ChapterPages leaves composition meanwhile), and an
    // open "Go to page" dialog should survive it. ReaderScreen keys this per chapter, so a chapter change closes it.
    val goToOpen = rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val pageWidthPx = with(density) { minOf(maxWidth, PAGE_MAX_WIDTH).roundToPx() }
        val indicatorPx = with(density) { INDICATOR_HEIGHT.roundToPx() }
        val pagerHeightPx = constraints.maxHeight - indicatorPx
        val textHeightPx = pagerHeightPx - with(density) { PAGE_TOP_PADDING.roundToPx() }
        val reservePx = with(density) { HEADER_RESERVE.roundToPx() }
        val slices = rememberPagination(chapter, bookStyle, pageWidthPx, textHeightPx, reservePx)
        if (slices == null) {
            // Never a stale page: until this chapter is paginated for this box and style, only a spinner.
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(32.dp), strokeWidth = 3.dp)
            // "Return to audio" must not vanish while a font change re-paginates.
            PagerChipsRow(
                backPage = null, onBack = {}, returnVisible = listen.active && !state.follow, onReturn = vm::returnToAudio,
                scrubberShown = false, modifier = Modifier.align(Alignment.BottomCenter),
            )
        } else {
            ChapterPages(
                book, state, chapter, listen, bookStyle, vm, probe, onBack, savedStarts, onToggleChrome, slices,
                pagerHeight = with(density) { pagerHeightPx.toDp() },
                chromeVisible = chromeVisible,
                goToOpen = goToOpen,
            )
        }
    }
}

/** What one pagination was computed for; a result for another key is never shown. */
private data class PaginationKey(
    val chapter: ChapterText,
    val bookStyle: TextStyle,
    val widthPx: Int,
    val heightPx: Int,
    val reservePx: Int,
    val density: Float,
    val fontScale: Float,
    val locales: LocaleList,
)

private class Paginated(val key: PaginationKey, val slices: List<PageSlice>)

/**
 * Runs [ChapterPaginator] on `Dispatchers.Default` whenever the chapter, style or page box changes (font, size, line
 * height, rotation). Each pass gets its own [TextMeasurer], which is not thread-safe. Null while computing.
 */
@Composable
private fun rememberPagination(chapter: ChapterText, bookStyle: TextStyle, widthPx: Int, heightPx: Int, reservePx: Int): List<PageSlice>? {
    val density = LocalDensity.current
    val resolver = LocalFontFamilyResolver.current
    val direction = LocalLayoutDirection.current
    val locales = LocalLocaleList.current
    if (widthPx <= 0 || heightPx <= 0) return null
    // Colour never changes a line break: a theme switch must not re-paginate (or flash the spinner).
    val measuredStyle = bookStyle.copy(color = Color.Unspecified)
    val key = PaginationKey(chapter, measuredStyle, widthPx, heightPx, reservePx, density.density, density.fontScale, locales)
    var result by remember { mutableStateOf<Paginated?>(null) }
    LaunchedEffect(key) {
        val slices = withContext(Dispatchers.Default) { paginate(key, resolver, density, direction) }
        result = Paginated(key, slices)
    }
    return result?.takeIf { it.key == key }?.slices
}

private fun paginate(key: PaginationKey, resolver: FontFamily.Resolver, density: Density, direction: LayoutDirection): List<PageSlice> {
    val geometry = readerPageGeometry(key.widthPx, key.heightPx, key.bookStyle, density, key.reservePx)
    return try {
        val measurer = TextMeasurerBlockMeasurer(TextMeasurer(resolver, key.locales, density, direction, 0), key.bookStyle, density)
        ChapterPaginator(measurer).paginate(key.chapter, geometry)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // A measuring failure must not take the reader down: the chapter becomes one long (clipped) page.
        Log.w(TAG, "Pagination failed: ${e.message}")
        listOf(PageSlice(0, key.chapter.text.length))
    }
}

/** Plain flags read from gesture and lifecycle callbacks; not state, nothing recomposes on them. */
private class PagerFlags {
    /**
     * How many voice-driven animations (follow, the §13.1 split turn) are running, so neither is taken for the user
     * (spec §3.1). A count, not a flag: one finishing must not clear the guard while the other still runs.
     */
    var programmatic: Int = 0

    /** The user turned a page that is not saved yet (MANUAL write after 800 ms idle, or at stop). */
    var unsaved: Boolean = false
}

@Composable
private fun ChapterPages(
    book: Book,
    state: ReaderUiState,
    chapter: ChapterText,
    listen: ListenState,
    bookStyle: TextStyle,
    vm: ReaderViewModel,
    probe: ViewportProbe,
    onBack: () -> Unit,
    savedStarts: Set<Int>,
    onToggleChrome: () -> Unit,
    slices: List<PageSlice>,
    pagerHeight: Dp,
    chromeVisible: Boolean,
    goToOpen: MutableState<Boolean>,
) {
    val chapterIndex = state.chapterIndex
    val pages = PagerPages(hasPrevious = chapterIndex > 0, sliceCount = slices.size)
    val next = book.chapters.getOrNull(chapterIndex + 1)
    // A fresh pager per pagination, created on the anchor's page: landing needs no scroll and no saved page index
    // from an older pagination can win over the anchor (the ViewModel keeps it across rotation).
    val pagerState = remember(slices) {
        PagerState(currentPage = pages.pagerPageOf(slices.pageIndexFor(vm.anchorOffset))) { pages.pageCount }
    }
    val flags = remember(pagerState) { PagerFlags() }
    val scope = rememberCoroutineScope()

    val selected = state.selectedSegment?.let { chapter.segments.getOrNull(it) }
    val spokenRef = if (listen.active) listen.current else vm.lastSpoken(chapter)
    val spoken = spokenRef?.takeIf { it.chapterIndex == chapter.chapterIndex }?.let { chapter.segments.getOrNull(it.segmentIndex) }

    val currentSlices by rememberUpdatedState(slices)
    DisposableEffect(pagerState, probe) {
        probe.pageReader = { pages.sliceIndexOf(pagerState.currentPage)?.let { currentSlices.getOrNull(it) } }
        onDispose { probe.pageReader = null }
    }

    // A restore (jump, chapter load, Contents pick) lands on the anchor the load set, then is done.
    LaunchedEffect(state.restore, pagerState) {
        if (state.restore == null) return@LaunchedEffect
        pagerState.scrollToPage(pages.pagerPageOf(slices.pageIndexFor(vm.anchorOffset)))
        vm.restoreDone()
    }

    // A voice-driven page turn: animated, and guarded so the drag listener never sees it as the user.
    suspend fun voiceTurn(slice: Int) {
        flags.programmatic++
        try {
            pagerState.animateScrollToPage(pages.pagerPageOf(slice))
        } finally {
            flags.programmatic--
        }
    }

    val speed = vm.settings.collectAsStateWithLifecycle().value.speed
    val audible = listen.current?.takeIf { it.chapterIndex == chapterIndex }

    // §3.1 TTS follow: show the audible sentence's page. Never keyed on a page settle or an anchor update. When it
    // re-runs mid-sentence (resume, Return to audio, a fresh pager after re-pagination), the §13.1 estimate keeps a
    // page the split turn already reached instead of pulling back. Status and speed are keys too: a speed change
    // restarts the sentence (BUFFERING, clock reset), so the reader goes back to the page where it starts and the
    // split turn is scheduled again; an underrun keeps the clock, so the page stays.
    val followStart = spoken?.start?.takeIf { listen.active && state.follow && state.restore == null }
    LaunchedEffect(followStart, listen.status, speed, pagerState) {
        val current = pages.sliceIndexOf(pagerState.currentPage) ?: -1
        val turns = if (followStart != null && spoken != null) vm.splitTurns(slices, spoken.start, spoken.end, speed) else emptyList()
        val elapsed = audible?.let(vm::sentenceElapsedMs) ?: 0L
        val target = followVoiceTarget(slices, followStart, turns, elapsed, current) ?: return@LaunchedEffect
        voiceTurn(target)
    }

    // §13.1: a sentence split across pages turns the page when the voice is estimated to cross the boundary. Every
    // key that changes the estimate or the permission re-keys (cancels) the wait: a new sentence, pause or
    // buffering, a speed change, re-pagination, a settled page (the turn itself, or the user's), follow turning off
    // (a user swipe, tap turn, scrubber or dialog jump) and a pending restore.
    val settledSlice = pages.sliceIndexOf(pagerState.settledPage)
    LaunchedEffect(audible, listen.status, speed, slices, settledSlice, state.follow, state.restore, pagerState) {
        if (!splitTurnArmed(listen.status, state.follow, state.restore != null, audible, chapterIndex)) return@LaunchedEffect
        val seg = audible?.let { chapter.segments.getOrNull(it.segmentIndex) } ?: return@LaunchedEffect
        val current = settledSlice ?: return@LaunchedEffect
        val turns = vm.splitTurns(slices, seg.start, seg.end, speed)
        val next = pendingSplitTurn(turns, current, vm.sentenceElapsedMs(audible)) ?: return@LaunchedEffect
        delay(next.delayMs)
        voiceTurn(next.pageIndex)
    }

    // A user swipe turns follow off while listening (the Return to audio chip appears) and marks the page unsaved.
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect {
            if (it is DragInteraction.Start && flags.programmatic == 0) {
                flags.unsaved = true
                vm.onUserDrag()
            }
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collectLatest { page ->
            when {
                pages.isPreviousSentinel(page) -> {
                    flags.unsaved = false
                    vm.openChapterAtEnd(chapterIndex - 1)
                }
                pages.isNextSentinel(page) -> {
                    flags.unsaved = false
                    if (next != null) vm.openChapter(next.index)
                }
                else -> {
                    val slice = pages.sliceIndexOf(page) ?: return@collectLatest
                    vm.onPageShown(chapterIndex, slices, slice)
                    if (flags.unsaved) {
                        delay(PAGE_SAVE_IDLE_MS)
                        vm.onPageSettled(chapterIndex, slices[slice])
                        flags.unsaved = false
                    }
                }
            }
        }
    }

    PageSaveOnStop(pagerState, pages, slices, flags, vm, chapterIndex)

    fun turn(delta: Int) {
        val from = if (pagerState.isScrollInProgress) pagerState.targetPage else pagerState.currentPage
        val target = (from + delta).coerceIn(0, pages.pageCount - 1)
        if (target == from) return
        // A tap-zone turn is the user's, like a swipe.
        flags.unsaved = true
        vm.onUserDrag()
        scope.launch { pagerState.animateScrollToPage(target) }
    }

    // §13.3 "Back to page X": the last scrubber or dialog jump. Remembered with the pager, so a re-pagination (new
    // page numbers) drops it; ReaderScreen keys the pager per chapter, so a chapter change drops it too.
    var jump by remember(pagerState) { mutableStateOf<PageJumpHistory?>(null) }
    LaunchedEffect(jump) {
        val shown = jump ?: return@LaunchedEffect
        delay(shown.remainingMs(SystemClock.elapsedRealtime()))
        if (jump === shown) jump = null
    }

    // A scrubber, dialog or chip jump is the user's: like a swipe it breaks follow while listening and is saved after
    // 800 ms idle (the settled-page collector). It goes straight to the page: animating through 80 pages helps nobody.
    fun userJump(slice: Int, record: Boolean) {
        val from = pages.sliceIndexOf(pagerState.currentPage)
        if (slice == from) return
        flags.unsaved = true
        vm.onUserDrag()
        // A new jump replaces the chip; the chip's own way back clears it.
        jump = if (record && from != null) PageJumpHistory.recordJump(from, slice, SystemClock.elapsedRealtime()) else null
        scope.launch { pagerState.scrollToPage(pages.pagerPageOf(slice)) }
    }

    val currentSlice = pages.sliceIndexOf(pagerState.currentPage)
    val scrubberShown = PagerOverlayLayout.scrubberShown(chromeVisible, slices.size)

    Box(Modifier.fillMaxSize()) {
        PagerColumn(pagerState, pagerHeight, currentSlice, slices.size, onOpenGoTo = { goToOpen.value = true }) { page ->
            PageGestures(onTurn = ::turn, onToggleChrome = onToggleChrome) { hitTester ->
                val slice = pages.sliceIndexOf(page)
                when {
                    slice != null -> PageText(
                        book, chapter, chapterIndex, slices[slice], isFirst = slice == 0,
                        marks = { f -> fragmentMarks(chapter, f, spoken, listen.active, selected, savedStarts) },
                        bookStyle = bookStyle,
                        vm = vm,
                        hitTester = hitTester,
                    )
                    pages.isPreviousSentinel(page) -> PreviousChapterSentinel(book, chapterIndex - 1)
                    else -> NextChapterSentinel(book, next?.index, onBack, onOpen = { next?.let { vm.openChapter(it.index) } })
                }
            }
        }
        // Overlays over the page area's bottom: none resizes the pager, so none re-paginates (D14). Composed only
        // while the chrome shows: hidden, the scrubber takes no touches and has no TalkBack node (§13.8 case 3).
        if (scrubberShown && currentSlice != null) {
            PageScrubber(
                currentPage = currentSlice,
                pageCount = slices.size,
                onJump = { userJump(it, record = true) },
                railMaxWidth = PAGE_MAX_WIDTH,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = INDICATOR_HEIGHT),
            )
        }
        PagerChipsRow(
            backPage = jump?.back()?.plus(1),
            onBack = { jump?.back()?.let { userJump(it, record = false) } },
            returnVisible = listen.active && !state.follow,
            onReturn = vm::returnToAudio,
            scrubberShown = scrubberShown,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    if (goToOpen.value && currentSlice != null) {
        GoToPageDialog(
            currentPage = currentSlice,
            pageCount = slices.size,
            onGo = { page ->
                goToOpen.value = false
                userJump(page, record = true)
            },
            onDismiss = { goToOpen.value = false },
        )
    }
}

/** The pager over the `Page X of Y` band; the band is the only part of the page area that is not a page. */
@Composable
private fun PagerColumn(
    pagerState: PagerState,
    pagerHeight: Dp,
    currentSlice: Int?,
    sliceCount: Int,
    onOpenGoTo: () -> Unit,
    page: @Composable (Int) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().height(pagerHeight),
        ) { page(it) }
        Box(Modifier.fillMaxWidth().height(INDICATOR_HEIGHT), contentAlignment = Alignment.Center) {
            if (currentSlice != null) PageIndicator(currentSlice, sliceCount, onOpenGoTo)
        }
    }
}

/**
 * `Page X of Y` (spec §3.1), also the way into "Go to page" (§13.3): a button for TalkBack, with a 48 dp target
 * although its band is 32 dp (the target overhangs the band; the scrubber above, drawn later, keeps its own touches).
 */
@Composable
private fun PageIndicator(slice: Int, count: Int, onClick: () -> Unit) {
    val goTo = stringResource(R.string.reader_go_to_page)
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .clickable(role = Role.Button, onClickLabel = goTo, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(R.string.reader_page_of, slice + 1, count),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_NUMS),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * §13.3: "Back to page X" ([backPage], 1-based, null while hidden) and "Return to audio" in one bottom-centred row,
 * so they never overlap. Above the scrubber while it shows, else just above the page indicator.
 */
@Composable
private fun PagerChipsRow(
    backPage: Int?,
    onBack: () -> Unit,
    returnVisible: Boolean,
    onReturn: () -> Unit,
    scrubberShown: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.padding(bottom = PagerOverlayLayout.chipsBottomDp(scrubberShown).dp),
        horizontalArrangement = Arrangement.spacedBy(PagerOverlayLayout.chipsGapDp(backPage != null, returnVisible).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackToPageChip(backPage, onBack)
        ReturnPill(visible = returnVisible, onClick = onReturn)
    }
}

/** Like VERTICAL's ManualSaveEffect: a page turned but not yet saved is saved at Activity stop or when leaving. */
@Composable
private fun PageSaveOnStop(pagerState: PagerState, pages: PagerPages, slices: List<PageSlice>, flags: PagerFlags, vm: ReaderViewModel, chapterIndex: Int) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, pagerState) {
        fun flush() {
            if (!flags.unsaved) return
            flags.unsaved = false
            pages.sliceIndexOf(pagerState.settledPage)?.let { vm.onPageSettled(chapterIndex, slices[it]) }
        }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) flush() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            flush()
        }
    }
}

/**
 * The fragments drawn on one page, registered by their Text's layout and position, so a long-press at a page point
 * finds the fragment under it and the offset inside it.
 */
private class FragmentHitTester {
    private val entries = HashMap<Int, Pair<PageFragment, TextLayoutResult>>()
    private val coordinates = HashMap<Int, LayoutCoordinates>()
    var page: LayoutCoordinates? = null

    /** Set by the page's text (sentinel pages have none): fragment and fragment-local offset of a long-press. */
    var onLongPress: ((PageFragment, Int) -> Unit)? = null

    fun layout(index: Int, fragment: PageFragment, layout: TextLayoutResult) {
        entries[index] = fragment to layout
    }

    fun position(index: Int, coords: LayoutCoordinates) {
        coordinates[index] = coords
    }

    fun clear() {
        entries.clear()
        coordinates.clear()
    }

    /** The fragment under [point] (page coordinates) and the fragment-local offset there; null between blocks. */
    fun hit(point: Offset): Pair<PageFragment, Int>? {
        val root = page?.takeIf { it.isAttached } ?: return null
        for ((index, entry) in entries) {
            val coords = coordinates[index]?.takeIf { it.isAttached } ?: continue
            val local = point - root.localPositionOf(coords, Offset.Zero)
            if (local.x < 0f || local.y < 0f || local.x > coords.size.width || local.y > coords.size.height) continue
            return entry.first to entry.second.getOffsetForPosition(local)
        }
        return null
    }
}

/**
 * The page's single gesture detector (spec §3.1): a press is either a tap (zone: previous page, chrome, next page)
 * or a long-press (the sentence's actions), never both, and never a sentence tap. TalkBack gets the same three tap
 * actions as custom actions.
 */
@Composable
private fun PageGestures(
    onTurn: (Int) -> Unit,
    onToggleChrome: () -> Unit,
    content: @Composable (FragmentHitTester) -> Unit,
) {
    val hitTester = remember { FragmentHitTester() }
    val haptics = LocalHapticFeedback.current
    val turn by rememberUpdatedState(onTurn)
    val toggle by rememberUpdatedState(onToggleChrome)
    val previousLabel = stringResource(R.string.cd_page_previous)
    val nextLabel = stringResource(R.string.cd_page_next)
    val toggleLabel = stringResource(R.string.cd_toggle_reader_controls)
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { hitTester.page = it }
            .pointerInput(hitTester) {
                detectTapGestures(
                    onTap = { pos ->
                        when (tapZone(pos.x, size.width.toFloat())) {
                            TapZone.PREVIOUS_PAGE -> turn(-1)
                            TapZone.NEXT_PAGE -> turn(1)
                            TapZone.TOGGLE_CHROME -> toggle()
                        }
                    },
                    onLongPress = { pos ->
                        hitTester.hit(pos)?.let { (fragment, offset) ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            hitTester.onLongPress?.invoke(fragment, offset)
                        }
                    },
                )
            }
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(previousLabel) { turn(-1); true },
                    CustomAccessibilityAction(nextLabel) { turn(1); true },
                    CustomAccessibilityAction(toggleLabel) { toggle(); true },
                )
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        content(hitTester)
    }
}

/** One chapter page: on page 1 the compact header, then the page's block fragments half a line apart. */
@Composable
private fun PageText(
    book: Book,
    chapter: ChapterText,
    chapterIndex: Int,
    slice: PageSlice,
    isFirst: Boolean,
    marks: (PageFragment) -> BlockMarks,
    bookStyle: TextStyle,
    vm: ReaderViewModel,
    hitTester: FragmentHitTester,
) {
    val fragments = remember(chapter, slice) { pageFragments(chapter, slice) }
    val blockGap = with(LocalDensity.current) { (bookStyle.lineHeight * 0.5f).toDp() }
    val shaping = rememberReaderTextShaping(book.language)
    DisposableEffect(fragments) { onDispose { hitTester.clear() } }
    hitTester.onLongPress = { f, offset -> vm.onLongPress(f.blockIndex, blockLocalOffset(chapter, f, offset)) }
    Column(
        Modifier
            .widthIn(max = PAGE_MAX_WIDTH)
            .fillMaxSize()
            .padding(start = PAGE_SIDE_PADDING, end = PAGE_SIDE_PADDING, top = PAGE_TOP_PADDING),
    ) {
        if (isFirst) CompactChapterHeader(book, chapter, chapterIndex, shaping)
        if (chapter.blocks.isEmpty()) {
            Text(
                stringResource(R.string.reader_empty_chapter),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // The paginator measured exactly this stack: no gap above the first fragment, spacedBy between fragments.
        Column(verticalArrangement = Arrangement.spacedBy(blockGap)) {
            fragments.forEachIndexed { i, f ->
                val block = chapter.blocks[f.blockIndex]
                val text = remember(chapter, f) { chapter.text.substring(f.start, f.end) }
                ReaderBlock(
                    text = text,
                    kind = block.kind,
                    marks = marks(f),
                    bookStyle = bookStyle,
                    onLayout = { hitTester.layout(i, f, it) },
                    onTap = {},
                    // TalkBack's custom action (local 0) and nothing else: touches go to the page's detector.
                    onLongPress = { vm.onLongPress(f.blockIndex, blockLocalOffset(chapter, f, it)) },
                    gesturesEnabled = false,
                    showBullet = f.isBlockStart,
                    onTextPositioned = { hitTester.position(i, it) },
                )
            }
        }
    }
}

/** Page 1's header in [HEADER_RESERVE]: VERTICAL's ChapterHeader, compacted (its links are the sentinel pages). */
@Composable
private fun CompactChapterHeader(book: Book, chapter: ChapterText, index: Int, shaping: ReaderTextShaping) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().height(HEADER_RESERVE).clipToBounds()) {
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.chapter_of, index + 1, book.chapters.size),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_NUMS),
            color = colors.onSurfaceVariant,
        )
        val title = book.chapters.getOrNull(index)?.title.orEmpty()
        if (title.isNotBlank() && !firstBlockRepeats(chapter, title)) {
            Text(
                title,
                style = shaping.applyTo(MaterialTheme.typography.titleLarge),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp).semantics { heading() },
            )
        }
        Box(Modifier.padding(top = 12.dp).width(48.dp).height(1.dp).drawBehind { drawRect(colors.outlineVariant) })
    }
}

/** The page before page 1: settling here opens the previous chapter at its last page. */
@Composable
private fun PreviousChapterSentinel(book: Book, index: Int) {
    val shaping = rememberReaderTextShaping(book.language)
    Column(
        Modifier.fillMaxSize().padding(horizontal = PAGE_SIDE_PADDING),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.reader_chapter_previous_swipe),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            book.chapters.getOrNull(index)?.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.chapter_number, index + 1),
            style = shaping.applyTo(MaterialTheme.typography.titleMedium),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** The page after the last one: the next chapter (opened on settling, or by its card) or "The end". */
@Composable
private fun NextChapterSentinel(book: Book, nextIndex: Int?, onBack: () -> Unit, onOpen: () -> Unit) {
    val shaping = rememberReaderTextShaping(book.language)
    Box(Modifier.fillMaxSize().widthIn(max = PAGE_MAX_WIDTH).padding(horizontal = PAGE_SIDE_PADDING), contentAlignment = Alignment.Center) {
        val next = nextIndex?.let { book.chapters.getOrNull(it) }
        if (next != null) NextChapterCard(next.title, next.index, shaping, onOpen) else TheEnd(onBack)
    }
}
