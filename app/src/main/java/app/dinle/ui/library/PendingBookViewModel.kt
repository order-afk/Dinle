package app.dinle.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dinle.core.model.BookId
import app.dinle.data.BookRepository
import app.dinle.data.PositionRepository
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.data.repository.BookmarkRepository
import app.dinle.data.repository.PronunciationRepository
import app.dinle.domain.library.BookProgress
import app.dinle.importer.EpubImporter
import app.dinle.importer.LinkResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What became of a link or delete started from the pending sheet. */
sealed interface PendingOutcome {
    /** The EPUB matched and the book is readable again: the sheet closes and the host says so. */
    data object Linked : PendingOutcome
    data object Deleted : PendingOutcome

    /** Not this book's EPUB; nothing changed and the sheet stays open. */
    data object Mismatch : PendingOutcome

    /** [reason] is the importer's own (English) detail, wrapped in `library_import_failed`. */
    data class Failed(val reason: String) : PendingOutcome
}

data class PendingBookUiState(
    /** False until the library's first emission, so a missing book is not mistaken for a deleted one. */
    val loaded: Boolean = false,
    val title: String = "",
    val author: String = "",
    /** Still waiting for its EPUB; false once linked or gone. */
    val pending: Boolean = false,
    val progressPercent: Int = 0,
    val savedCount: Int = 0,
    val ruleCount: Int = 0,
    /** A link or delete is running. */
    val busy: Boolean = false,
    val outcome: PendingOutcome? = null,
)

private data class PendingFacts(val loaded: Boolean, val title: String, val author: String, val pending: Boolean, val percent: Int)

/**
 * One pending book's sheet (v1.3 spec §4.2), shared by the Library, the Journal and the quotes archive so each can
 * offer "Select EPUB file to link" instead of opening a reader that has no file to read.
 */
class PendingBookViewModel(
    private val id: BookId,
    books: BookRepository,
    positions: PositionRepository,
    bookmarks: BookmarkRepository,
    rules: PronunciationRepository,
    private val importer: EpubImporter,
) : ViewModel() {
    private val busy = MutableStateFlow(false)
    private val outcome = MutableStateFlow<PendingOutcome?>(null)

    private val facts = combine(books.observeLibrary(flowOf(emptyMap())), positions.observeAll()) { library, saved ->
        val item = library.firstOrNull { it.book.id == id }
        if (item == null) {
            PendingFacts(loaded = true, title = "", author = "", pending = false, percent = 0)
        } else {
            PendingFacts(
                loaded = true,
                title = item.book.title,
                author = item.book.author.orEmpty().trim(),
                pending = item.epubMissing,
                percent = BookProgress.displayPercent(bookPercent(item.book, saved[id]), item.status),
            )
        }
    }

    private val counts = combine(
        bookmarks.observeForBook(id).map { it.size },
        rules.rules.map { bookRuleCount(it, id) },
    ) { saved, own -> saved to own }

    val state: StateFlow<PendingBookUiState> = combine(facts, counts, busy, outcome) { f, (saved, own), working, result ->
        PendingBookUiState(
            loaded = f.loaded,
            title = f.title,
            author = f.author,
            pending = f.pending,
            progressPercent = f.percent,
            savedCount = saved,
            ruleCount = own,
            busy = working,
            outcome = result,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PendingBookUiState())

    /** [uri] is the EPUB the user picked; only this book's own file is accepted (matched by its SHA-256). */
    fun link(uri: Uri) {
        if (busy.value) return
        busy.value = true
        outcome.value = null
        viewModelScope.launch {
            outcome.value = when (val result = importer.linkPending(uri, id)) {
                is LinkResult.Linked -> PendingOutcome.Linked
                LinkResult.Mismatch -> PendingOutcome.Mismatch
                is LinkResult.Failed -> PendingOutcome.Failed(result.reason)
            }
            busy.value = false
        }
    }

    /** Spec §4.4: the quotes stay in the archive with their snapshots; the book's own rules go with it. */
    fun delete() {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            importer.delete(id)
            outcome.value = PendingOutcome.Deleted
            busy.value = false
        }
    }

    /** The sheet closed: a stale outcome must not close or annotate the next one. */
    fun clearOutcome() {
        outcome.value = null
    }
}

/** Rules saved for this book alone; the global rules of its language are not counted. */
fun bookRuleCount(rules: List<PronunciationRuleEntity>, id: BookId): Int = rules.count { it.bookId == id.value }
