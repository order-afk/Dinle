package app.dinle.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.ReadingPosition
import app.dinle.core.tts.PlaybackController
import app.dinle.core.tts.PlaybackState
import app.dinle.core.tts.PlaybackStatus
import app.dinle.data.BookRepository
import app.dinle.data.ChapterTextCache
import app.dinle.data.InstalledModel
import app.dinle.data.PositionRepository
import app.dinle.importer.EpubImporter
import app.dinle.importer.ImportResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [started]: the book has a saved position, so its label is a percent rather than "New". */
data class LibraryItem(val book: Book, val progressPercent: Int, val started: Boolean)

/** A snackbar to show, resolved to text by the screen. */
sealed interface LibraryMessage {
    data object Duplicate : LibraryMessage
    /** [detail] is the EPUB parser's own (English) reason, wrapped in `library_import_failed`. */
    data class ImportFailed(val detail: String) : LibraryMessage
}

/** The Continue card. [status] is the player's status while it holds this book, else null. */
data class ContinueItem(val book: Book, val chapterIndex: Int, val percent: Int, val status: PlaybackStatus?)

data class LibraryUiState(
    val items: List<LibraryItem> = emptyList(),
    val importing: Boolean = false,
    val message: LibraryMessage? = null,
    val continueItem: ContinueItem? = null,
    val hasVoices: Boolean = true,
)

class LibraryViewModel(
    private val books: BookRepository,
    positionRepository: PositionRepository,
    private val importer: EpubImporter,
    private val cache: ChapterTextCache,
    private val controller: PlaybackController,
    models: Flow<List<InstalledModel>>,
) : ViewModel() {
    private val importing = MutableStateFlow(false)
    private val message = MutableStateFlow<LibraryMessage?>(null)

    private val library = combine(books.observeBooks(), positionRepository.observeAll(), controller.state) { list, positions, player ->
        val items = list.map { LibraryItem(it, progress(it, positions[it.id]), positions[it.id] != null) }
        items to continueItem(items, positions, player)
    }

    val state: StateFlow<LibraryUiState> = combine(
        library,
        importing,
        message,
        models.map { it.isNotEmpty() }.distinctUntilChanged(),
    ) { (items, cont), busy, msg, hasVoices ->
        LibraryUiState(items, busy, msg, cont, hasVoices)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun import(uri: Uri) {
        if (importing.value) return
        viewModelScope.launch {
            importing.value = true
            message.value = when (val result = importer.import(uri)) {
                is ImportResult.Imported -> null
                is ImportResult.Duplicate -> LibraryMessage.Duplicate
                is ImportResult.Failed -> LibraryMessage.ImportFailed(result.reason)
            }
            importing.value = false
        }
    }

    fun delete(id: BookId) {
        viewModelScope.launch { importer.delete(id) }
    }

    fun setLanguage(id: BookId, language: BookLanguage) {
        viewModelScope.launch {
            books.setLanguage(id, language)
            cache.invalidate(id)
        }
    }

    fun pause() = controller.pause()

    fun resume() = controller.resume()

    fun messageShown() {
        message.value = null
    }

    /** The book in the player while it is playing or paused; otherwise the one read most recently. */
    private fun continueItem(items: List<LibraryItem>, positions: Map<BookId, ReadingPosition>, player: PlaybackState): ContinueItem? {
        val inPlayer = player.bookId?.takeIf { player.status !in NOT_HELD }?.let { id -> items.firstOrNull { it.book.id == id } }
        val item = inPlayer ?: items
            .filter { it.started }
            .maxByOrNull { positions[it.book.id]?.updatedAtMillis ?: Long.MIN_VALUE }
            ?: return null
        val position = positions[item.book.id]
        val chapter = (if (inPlayer != null) player.current?.chapterIndex else null) ?: position?.chapterIndex ?: 0
        return ContinueItem(item.book, chapter, item.progressPercent, if (inPlayer != null) player.status else null)
    }

    private fun progress(book: Book, position: ReadingPosition?): Int {
        val total = book.totalChars
        val chapter = position?.let { book.chapters.getOrNull(it.chapterIndex) }
        if (total == 0 || chapter == null) return 0
        return ((chapter.startCharInBook + position.charOffset).toLong() * 100 / total).toInt().coerceIn(0, 100)
    }

    private companion object {
        val NOT_HELD = setOf(PlaybackStatus.IDLE, PlaybackStatus.ENDED, PlaybackStatus.ERROR)
    }
}
