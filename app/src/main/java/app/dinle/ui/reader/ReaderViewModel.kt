package app.dinle.ui.reader

import android.util.Log
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.ChapterText
import app.dinle.core.model.PositionSource
import app.dinle.core.model.ReadingPosition
import app.dinle.core.model.SegmentRef
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.PlaybackController
import app.dinle.core.tts.PlaybackState
import app.dinle.core.tts.PlaybackStatus
import app.dinle.core.tts.SleepTimer
import app.dinle.data.BookRepository
import app.dinle.data.InstalledModel
import app.dinle.data.ReaderTheme
import app.dinle.data.ChapterTextCache
import app.dinle.data.PositionRepository
import app.dinle.data.Settings
import app.dinle.data.SettingsRepository
import app.dinle.data.db.BookmarkEntity
import app.dinle.data.repository.BookmarkRepository
import app.dinle.data.repository.PronunciationRepository
import app.dinle.data.repository.SentenceTarget
import app.dinle.importer.EpubImporter
import app.dinle.playback.PlaybackEngine
import app.dinle.playback.PlaybackEvent
import app.dinle.playback.ProfileResolver
import app.dinle.ui.nav.ReaderJump
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReaderUiState(
    val book: Book? = null,
    val chapterIndex: Int = 0,
    val chapter: ChapterText? = null,
    val selectedSegment: Int? = null,   // the tap anchor (§3.1 play-button rule 1)
    val restore: RestoreTarget? = null, // one-shot scroll request, cleared by restoreDone()
    val follow: Boolean = true,         // §3.1 follow mode; a drag during playback turns it off
    val error: ReaderError? = null,
    val actionSegment: Int? = null,     // v1.2: the long-pressed sentence whose action sheet is open
)

/** The speaker choice for the book's language on the active engine: [current] of Voice 0..[count]-1. */
data class VoiceChoice(val kind: EngineKind, val language: BookLanguage, val count: Int, val current: Int)

/** What the screen reports about the list (when scrolling settles, and when Play is pressed). */
data class Viewport(val firstBlock: Int, val scrollOffsetInBlock: Int, val layout: TextLayoutResult?, val visibleBlocks: IntRange)

/** This book's slice of the playback state; null fields when the controller is busy with another book (or idle). */
data class ListenState(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val current: SegmentRef? = null,
    val engine: EngineKind? = null,
    val error: String? = null,
    val degraded: Boolean = false,
    val sleepAtMillis: Long? = null,
    val sleepTimer: SleepTimer? = null,
) {
    val active: Boolean get() = status in PlaybackEngine.ACTIVE
    val engaged: Boolean get() = active || status == PlaybackStatus.PAUSED
}

class ReaderViewModel(
    private val bookId: BookId,
    private val books: BookRepository,
    private val positions: PositionRepository,
    private val cache: ChapterTextCache,
    private val importer: EpubImporter,
    private val settingsRepository: SettingsRepository,
    private val controller: PlaybackController,
    /** Auto-Eco notices (PlaybackEngine.events), shown as a snackbar. */
    val events: Flow<PlaybackEvent>,
    private val sleepTimer: StateFlow<SleepTimer?>,
    models: Flow<List<InstalledModel>>,
    /** PlaybackEngine.voiceChanged: re-reads the voice and restarts the current sentence with it. */
    private val onVoiceChanged: () -> Unit,
    /** v1.2: bookmarks and quotes; pronunciation rules (only counted here, applied by the playback seam). */
    private val bookmarkRepository: BookmarkRepository,
    pronunciation: PronunciationRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ReaderUiState())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    val settings: StateFlow<Settings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings())

    val listen: StateFlow<ListenState> = combine(controller.state, sleepTimer, ::listenState)
        .stateIn(viewModelScope, SharingStarted.Eagerly, listenState(controller.state.value, sleepTimer.value))

    /** The voice chip/sheet: shown only when the model for the active engine and this book's language has several. */
    val voice: StateFlow<VoiceChoice?> = combine(_state, settings, models, listen) { st, s, installed, l ->
        val language = st.book?.language ?: return@combine null
        val kind = l.engine ?: s.engine
        val count = ProfileResolver.model(kind, language, s, installed)?.voiceCount ?: 0
        if (count > 1) VoiceChoice(kind, language, count, s.voiceFor(kind, language).coerceIn(0, count - 1)) else null
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** v1.2: this book's bookmarks and quotes, in reading order (Contents › Bookmarks and the margin marks). */
    val bookmarks: StateFlow<List<BookmarkEntity>> = bookmarkRepository.observeForBook(bookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** v1.2: enabled pronunciation rules that apply to this book (its own and its language's global ones). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pronunciationRuleCount: StateFlow<Int> = _state.map { it.book?.language }.distinctUntilChanged()
        .flatMapLatest { language ->
            if (language == null) emptyFlow() else pronunciation.observeForBook(bookId, language).map { rules -> rules.count { it.enabled } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** A jump asked for before the book finished loading (the reader opened from a saved quote). */
    private var pendingJump: ReaderJump? = null

    /** Last persisted position: a saved TTS one is "last spoken" when nothing has played in this session. */
    private var saved: ReadingPosition? = null

    /** Chapter being loaded by auto-advance, so one audible event does not start several loads. */
    private var advancing: Int? = null

    /** Where an unreadable chapter was being opened, so "Try again" returns to that offset. */
    private var failedOffset: Int = 0

    init {
        viewModelScope.launch {
            val stored = books.book(bookId)?.takeIf { opensInReader(books.isEpubMissing(bookId)) }
            if (stored == null) {
                _state.update { it.copy(error = ReaderError.BookMissing) }
                return@launch
            }
            val book = importer.reindexIfStale(stored)
            // Settings › "Follow audio" is the default each time a book opens; a drag still turns it off.
            val followDefault = settingsRepository.settings.first().followAudio
            _state.update { it.copy(follow = followDefault) }
            saved = positions.observe(bookId).first()
            // While this book plays, the reader opens where the voice is, not where the last debounced write was.
            val playing = listen.value.current?.takeIf { listen.value.engaged }
            val jump = pendingJump?.takeIf { it.chapterIndex in book.chapters.indices }
            pendingJump = null
            if (jump != null) {
                _state.update { it.copy(book = book) }
                jumpTo(jump)
            } else if (playing != null && playing.chapterIndex in book.chapters.indices) {
                loadAt(book, playing)
            } else {
                val position = saved?.takeIf { it.chapterIndex in book.chapters.indices }
                load(book, position?.chapterIndex ?: 0, position?.charOffset ?: 0)
            }
            launch { positions.observe(bookId).collect { saved = it } }
            launch { listen.collect { followChapter(it) } }
        }
    }

    fun openChapter(index: Int) {
        val st = _state.value
        val book = st.book ?: return
        if (index !in book.chapters.indices) return
        if (st.error != null && index == st.chapterIndex) {
            // "Try again" on an unreadable chapter: the same place again, and nothing is written over the saved one.
            _state.update { it.copy(error = null) }
            viewModelScope.launch { load(book, index, failedOffset) }
            return
        }
        if (index == st.chapterIndex) return
        // Browsing to another chapter while listening is a manual departure: stop following.
        if (listen.value.active) _state.update { it.copy(follow = false) } else write(index, 0, PositionSource.JUMP)
        viewModelScope.launch { load(book, index, 0) }
    }

    /** Tap → segment; tapping the selected segment again clears the selection. */
    fun onTap(blockIndex: Int, localOffset: Int) {
        val chapter = _state.value.chapter ?: return
        val block = chapter.blocks.getOrNull(blockIndex) ?: return
        val seg = chapter.segmentIndexAt(block.start + localOffset)
        if (seg < 0 || chapter.segments[seg].blockIndex != blockIndex) return
        _state.update { it.copy(selectedSegment = if (it.selectedSegment == seg) null else seg) }
    }

    /** v1.2: long-press → that sentence becomes the anchor (Play starts there) and its action sheet opens. */
    fun onLongPress(blockIndex: Int, localOffset: Int) {
        val chapter = _state.value.chapter ?: return
        val block = chapter.blocks.getOrNull(blockIndex) ?: return
        val seg = chapter.segmentIndexAt(block.start + localOffset)
        if (seg < 0 || chapter.segments[seg].blockIndex != blockIndex) return
        _state.update { it.copy(selectedSegment = seg, actionSegment = seg) }
    }

    fun closeSentenceActions() = _state.update { it.copy(actionSegment = null) }

    /** v1.2: the long-pressed sentence's text (copy, pronunciation preview). */
    fun sentenceText(segmentIndex: Int): String? {
        val chapter = _state.value.chapter ?: return null
        val seg = chapter.segments.getOrNull(segmentIndex) ?: return null
        return chapter.text.substring(seg.start, seg.end).trim()
    }

    fun toggleBookmark(segmentIndex: Int) {
        val target = target(segmentIndex) ?: return
        viewModelScope.launch { bookmarkRepository.toggleBookmark(target) }
    }

    fun saveQuote(segmentIndex: Int, note: String?) {
        val target = target(segmentIndex) ?: return
        viewModelScope.launch { bookmarkRepository.saveQuote(target, note) }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { bookmarkRepository.delete(id) }
    }

    /** The saved rows on one sentence of the displayed chapter (matched by start offset, CLAUDE.md: offsets persist). */
    fun savedOn(segmentIndex: Int, kind: String): BookmarkEntity? {
        val st = _state.value
        val seg = st.chapter?.segments?.getOrNull(segmentIndex) ?: return null
        return bookmarks.value.firstOrNull { it.kind == kind && it.chapterIndex == st.chapterIndex && it.charOffset == seg.start }
    }

    /**
     * v1.2: open [jump]'s chapter at its offset, with that sentence as the anchor. Like a chapter pick, it is a
     * manual departure while listening (follow off) and a JUMP position otherwise.
     */
    fun jumpTo(jump: ReaderJump) {
        val book = _state.value.book
        if (book == null) {
            pendingJump = jump
            return
        }
        if (jump.chapterIndex !in book.chapters.indices) return
        if (listen.value.active) _state.update { it.copy(follow = false) } else write(jump.chapterIndex, jump.charOffset, PositionSource.JUMP)
        viewModelScope.launch {
            load(book, jump.chapterIndex, jump.charOffset)
            val chapter = _state.value.chapter?.takeIf { it.chapterIndex == jump.chapterIndex } ?: return@launch
            val seg = chapter.segmentIndexAt(jump.charOffset)
            if (seg >= 0) _state.update { it.copy(selectedSegment = seg) }
        }
    }

    private fun target(segmentIndex: Int): SentenceTarget? {
        val st = _state.value
        val book = st.book ?: return null
        val chapter = st.chapter ?: return null
        val seg = chapter.segments.getOrNull(segmentIndex) ?: return null
        return SentenceTarget(
            bookId = bookId,
            bookTitle = book.title,
            chapterIndex = st.chapterIndex,
            sentenceIndex = segmentIndex,
            charOffset = seg.start,
            chapterTitle = book.chapters.getOrNull(st.chapterIndex)?.title,
            sentenceText = chapter.text.substring(seg.start, seg.end),
        )
    }

    /** Called 800 ms after a user scroll settles, and on Activity stop if a scroll is still unsaved (§3.1). */
    fun onViewportSettled(viewport: Viewport) {
        val chapter = _state.value.chapter ?: return
        if (listen.value.active) return // while playing, TTS owns the position
        // A small nudge must not overwrite the listening position: wait until the last spoken segment left the viewport.
        val spoken = lastSpoken(chapter)
        if (spoken != null && spoken in VisibleBlocks(chapter, viewport.visibleBlocks)) return
        write(_state.value.chapterIndex, anchorOffset(chapter, viewport), PositionSource.MANUAL)
    }

    /** A user drag (never a programmatic scroll) during playback stops following the voice. */
    fun onUserDrag() {
        if (listen.value.active) _state.update { it.copy(follow = false) }
    }

    /** The "Return to audio" chip: follow again, loading the voice's chapter if the reader is elsewhere. */
    fun returnToAudio() {
        _state.update { it.copy(follow = true) }
        followChapter(listen.value)
    }

    /** ListenBar's big button: pause while active, otherwise resolve where to start (§3.1) and play. */
    fun onPlayPause(viewport: Viewport?) {
        if (listen.value.active) {
            controller.pause()
            return
        }
        val st = _state.value
        val chapter = st.chapter ?: return
        val anchor = st.selectedSegment?.let { SegmentRef(st.chapterIndex, it) }
        val viewportAnchor = SegmentRef(
            st.chapterIndex,
            viewport?.let { chapter.segmentIndexAt(anchorOffset(chapter, it)) }?.coerceAtLeast(0) ?: 0,
        )
        val from = resolvePlayStart(anchor, lastSpoken(chapter), viewport?.let { VisibleBlocks(chapter, it.visibleBlocks) }, viewportAnchor)
        _state.update { it.copy(selectedSegment = null, follow = true) }
        controller.play(bookId, from)
    }

    fun skip(delta: Int) {
        if (listen.value.engaged) controller.skip(delta)
    }

    /** The Listening sheet's engine choice (D5) and Auto-Eco's "Use Quality"; a no-op for the engine in use. */
    fun useEngine(kind: EngineKind) {
        if ((listen.value.engine ?: settings.value.engine) != kind) controller.switchEngine(kind)
    }

    fun setReaderTheme(theme: ReaderTheme) = updateSettings { it.copy(readerTheme = theme) }

    /** Speed sheet: applies now (restarting the sentence) and becomes the default for later books. */
    fun setSpeed(speed: Float) {
        controller.setSpeed(speed)
        updateSettings { it.copy(speed = speed) }
    }

    /** Voice sheet: saved for this engine and the book's language only, and applied at the current sentence. */
    fun setVoice(voiceId: Int) {
        val choice = voice.value ?: return
        viewModelScope.launch {
            settingsRepository.update { it.withVoice(choice.kind, choice.language, voiceId.coerceIn(0, choice.count - 1)) }
            onVoiceChanged()
        }
    }

    fun setSleepTimer(timer: SleepTimer?) = controller.setSleepTimer(timer)

    fun restoreDone() = _state.update { it.copy(restore = null) }

    fun setFontScale(delta: Float) = updateSettings { it.copy(fontScale = (it.fontScale + delta).coerceIn(0.7f, 2.0f)) }

    fun setLineHeight(delta: Float) = updateSettings { it.copy(lineHeight = (it.lineHeight + delta).coerceIn(1.0f, 2.2f)) }

    /**
     * §3.1 lastSpoken = state.current ?: savedPosition.takeIf { source == TTS }, as a ref in [chapter] when it is
     * the displayed one (a saved offset in another chapter cannot be visible, so it does not matter there).
     */
    fun lastSpoken(chapter: ChapterText): SegmentRef? {
        listen.value.current?.let { return it }
        val p = saved?.takeIf { it.source == PositionSource.TTS && it.chapterIndex == chapter.chapterIndex } ?: return null
        return chapter.segmentIndexAt(p.charOffset).takeIf { it >= 0 }?.let { SegmentRef(chapter.chapterIndex, it) }
    }

    private fun listenState(s: PlaybackState, timer: SleepTimer?): ListenState =
        if (s.bookId != bookId) {
            ListenState(engine = s.engine)
        } else {
            ListenState(s.status, s.current, s.engine, s.error?.name, s.degraded, s.sleepAtMillis, timer)
        }

    /** §3.1: when playback crosses into another chapter, the reader loads it if follow is on. */
    private fun followChapter(s: ListenState) {
        val st = _state.value
        val book = st.book ?: return
        val current = s.current ?: return
        if (!s.active || !st.follow || current.chapterIndex == st.chapterIndex || advancing == current.chapterIndex) return
        advancing = current.chapterIndex
        viewModelScope.launch {
            loadAt(book, current)
            advancing = null
        }
    }

    private fun anchorOffset(chapter: ChapterText, viewport: Viewport): Int {
        val lineStart = viewport.layout?.let { it.getLineStart(it.getLineForVerticalPosition(viewport.scrollOffsetInBlock.toFloat())) }
        return viewportAnchorOffset(chapter, viewport.firstBlock, lineStart)
    }

    /** v1.4: reader preferences (font, page turning, brightness) are plain settings edits made from the sheets. */
    fun updateSettings(transform: (Settings) -> Settings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    private suspend fun loadAt(book: Book, ref: SegmentRef) {
        val offset = runCatching { cache.get(book, ref.chapterIndex).segments.getOrNull(ref.segmentIndex)?.start }.getOrNull()
        load(book, ref.chapterIndex, offset ?: 0)
    }

    private suspend fun load(book: Book, index: Int, charOffset: Int) {
        val chapter = try {
            cache.get(book, index)
        } catch (e: Exception) {
            // The cause is for the log; the screen shows a localized message and a way back.
            Log.w(TAG, "Cannot open chapter $index: ${e.message}")
            failedOffset = charOffset
            _state.update { it.copy(book = book, chapterIndex = index, chapter = null, restore = null, error = ReaderError.ChapterUnreadable) }
            return
        }
        _state.update {
            ReaderUiState(
                book = book,
                chapterIndex = index,
                chapter = chapter,
                restore = restoreTarget(chapter, charOffset),
                follow = it.follow,
            )
        }
    }

    private fun write(chapterIndex: Int, charOffset: Int, source: PositionSource) {
        val position = ReadingPosition(bookId, chapterIndex, charOffset, source, System.currentTimeMillis())
        saved = position
        positions.saveNow(position)
    }

    private companion object {
        const val TAG = "ReaderViewModel"
    }
}
