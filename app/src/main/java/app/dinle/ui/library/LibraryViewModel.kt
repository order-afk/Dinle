package app.dinle.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.ReadingPosition
import app.dinle.data.BookRepository
import app.dinle.data.ChapterTextCache
import app.dinle.data.PositionRepository
import app.dinle.importer.EpubImporter
import app.dinle.importer.ImportResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryItem(val book: Book, val progressPercent: Int)

data class LibraryUiState(
    val items: List<LibraryItem> = emptyList(),
    val importing: Boolean = false,
    val message: String? = null,
)

class LibraryViewModel(
    private val books: BookRepository,
    positionRepository: PositionRepository,
    private val importer: EpubImporter,
    private val cache: ChapterTextCache,
) : ViewModel() {
    private val importing = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<LibraryUiState> = combine(
        books.observeBooks(),
        positionRepository.observeAll(),
        importing,
        message,
    ) { bookList, positions, busy, msg ->
        LibraryUiState(bookList.map { LibraryItem(it, progress(it, positions[it.id])) }, busy, msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun import(uri: Uri) {
        viewModelScope.launch {
            importing.value = true
            message.value = when (val result = importer.import(uri)) {
                is ImportResult.Imported -> null
                is ImportResult.Duplicate -> "This book is already in your library."
                is ImportResult.Failed -> "Could not import: ${result.reason}"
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

    fun messageShown() {
        message.value = null
    }

    private fun progress(book: Book, position: ReadingPosition?): Int {
        val total = book.totalChars
        val chapter = position?.let { book.chapters.getOrNull(it.chapterIndex) }
        if (total == 0 || chapter == null) return 0
        return ((chapter.startCharInBook + position.charOffset).toLong() * 100 / total).toInt().coerceIn(0, 100)
    }
}
