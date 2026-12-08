package app.dinle.ui.reader

import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.ChapterText
import app.dinle.core.model.PositionSource
import app.dinle.core.model.ReadingPosition
import app.dinle.data.BookRepository
import app.dinle.data.ChapterTextCache
import app.dinle.data.PositionRepository
import app.dinle.data.Settings
import app.dinle.data.SettingsRepository
import app.dinle.importer.EpubImporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReaderUiState(
    val book: Book? = null,
    val chapterIndex: Int = 0,
    val chapter: ChapterText? = null,
    val selectedSegment: Int? = null,   // the tap anchor (§3.1 play-button rule 1, used from Phase 4)
    val restore: RestoreTarget? = null, // one-shot scroll request, cleared by restoreDone()
    val error: String? = null,
)

/** What the screen reports about the list when scrolling settles. */
data class Viewport(val firstBlock: Int, val scrollOffsetInBlock: Int, val layout: TextLayoutResult?, val visibleBlocks: IntRange)

class ReaderViewModel(
    private val bookId: BookId,
    private val books: BookRepository,
    private val positions: PositionRepository,
    private val cache: ChapterTextCache,
    private val importer: EpubImporter,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ReaderUiState())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    val settings: StateFlow<Settings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings())

    /** Last persisted position: decides whether a manual scroll may overwrite a TTS position. */
    private var saved: ReadingPosition? = null

    init {
        viewModelScope.launch {
            val stored = books.book(bookId)
            if (stored == null) {
                _state.update { it.copy(error = "Book not found.") }
                return@launch
            }
            val book = importer.reindexIfStale(stored)
            saved = positions.observe(bookId).first()
            val position = saved?.takeIf { it.chapterIndex in book.chapters.indices }
            load(book, position?.chapterIndex ?: 0, position?.charOffset ?: 0)
        }
    }

    fun openChapter(index: Int) {
        val book = _state.value.book ?: return
        if (index !in book.chapters.indices || index == _state.value.chapterIndex) return
        write(index, 0, PositionSource.JUMP)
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

    /** Called 800 ms after a user scroll settles, and on Activity stop if a scroll is still unsaved (§3.1). */
    fun onViewportSettled(viewport: Viewport) {
        val chapter = _state.value.chapter ?: return
        val lineStart = viewport.layout?.let { it.getLineStart(it.getLineForVerticalPosition(viewport.scrollOffsetInBlock.toFloat())) }
        val anchor = viewportAnchorOffset(chapter, viewport.firstBlock, lineStart)
        // A small nudge must not overwrite the listening position: wait until the last spoken segment left the viewport.
        val spoken = saved?.takeIf { it.source == PositionSource.TTS && it.chapterIndex == _state.value.chapterIndex }
        if (spoken != null && blockIndexAt(chapter, spoken.charOffset) in viewport.visibleBlocks) return
        write(_state.value.chapterIndex, anchor, PositionSource.MANUAL)
    }

    fun restoreDone() = _state.update { it.copy(restore = null) }

    fun setFontScale(delta: Float) = updateSettings { it.copy(fontScale = (it.fontScale + delta).coerceIn(0.7f, 2.0f)) }

    fun setLineHeight(delta: Float) = updateSettings { it.copy(lineHeight = (it.lineHeight + delta).coerceIn(1.0f, 2.2f)) }

    private fun updateSettings(transform: (Settings) -> Settings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    private suspend fun load(book: Book, index: Int, charOffset: Int) {
        val chapter = try {
            cache.get(book, index)
        } catch (e: Exception) {
            _state.update { it.copy(error = "Cannot open chapter: ${e.message}") }
            return
        }
        _state.value = ReaderUiState(
            book = book,
            chapterIndex = index,
            chapter = chapter,
            restore = restoreTarget(chapter, charOffset),
        )
    }

    private fun write(chapterIndex: Int, charOffset: Int, source: PositionSource) {
        val position = ReadingPosition(bookId, chapterIndex, charOffset, source, System.currentTimeMillis())
        saved = position
        positions.saveNow(position)
    }
}
