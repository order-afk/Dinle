package app.dinle.ui.quotes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dinle.core.model.Book
import app.dinle.data.db.BookmarkEntity
import app.dinle.data.repository.BookmarkRepository
import app.dinle.domain.library.ShelfFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The kind chips. */
enum class QuoteKindFilter { ALL, QUOTES, BOOKMARKS }

/** One book chip: [key] is the book id, or "removed:" + title snapshot for a book that left the library. */
data class QuoteBookChip(val key: String, val title: String, val removed: Boolean)

data class QuotesUiState(
    /** False until the first database emission, so the empty state does not flash on open. */
    val loaded: Boolean = false,
    /** Every row, newest first; the item sheet looks rows up here so a filtered-out row can still be edited. */
    val all: List<BookmarkEntity> = emptyList(),
    /** What the filters leave, still newest first. */
    val items: List<BookmarkEntity> = emptyList(),
    /** Book id to its current title, for the books still in the library. */
    val currentTitles: Map<String, String> = emptyMap(),
    val bookChips: List<QuoteBookChip> = emptyList(),
    val kind: QuoteKindFilter = QuoteKindFilter.ALL,
    /** The selected chip's key; null = all books. */
    val selectedBook: String? = null,
) {
    val existingBookIds: Set<String> get() = currentTitles.keys

    fun bookExists(item: BookmarkEntity): Boolean = item.bookId?.let { it in currentTitles } ?: false

    /** The library's current title when the book is still there, else the title saved with the row. */
    fun titleOf(item: BookmarkEntity): String = item.bookId?.let { currentTitles[it] } ?: item.bookTitleSnapshot
}

/** The bookmarks and quotes archive (v1.2 spec §2.2): filters are applied here so the screen only renders. */
class QuotesViewModel(private val bookmarks: BookmarkRepository, books: Flow<List<Book>>) : ViewModel() {
    private val kind = MutableStateFlow(QuoteKindFilter.ALL)
    private val book = MutableStateFlow<String?>(null)
    private val query = MutableStateFlow("")

    val state: StateFlow<QuotesUiState> = combine(bookmarks.observeAll(), books, kind, book, query) { all, bookList, kind, bookKey, query ->
        build(all, bookList, kind, bookKey, query)
    }
        // Folding every row on each keystroke is cheap but not free: keep it off the main thread.
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), QuotesUiState())

    fun setKind(value: QuoteKindFilter) {
        kind.value = value
    }

    fun setBook(key: String?) {
        book.value = key
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun updateNote(id: Long, note: String?) {
        viewModelScope.launch { bookmarks.updateNote(id, note) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { bookmarks.delete(id) }
    }

    companion object {
        private const val REMOVED_PREFIX: String = "removed:"

        fun bookKey(item: BookmarkEntity): String = item.bookId ?: (REMOVED_PREFIX + item.bookTitleSnapshot)

        internal fun build(
            all: List<BookmarkEntity>,
            books: List<Book>,
            kind: QuoteKindFilter,
            bookKey: String?,
            query: String,
        ): QuotesUiState {
            val titles: Map<String, String> = books.associate { it.id.value to it.title }
            val chips: List<QuoteBookChip> = all.distinctBy(::bookKey).map { item ->
                val current = item.bookId?.let { titles[it] }
                QuoteBookChip(bookKey(item), current ?: item.bookTitleSnapshot, removed = current == null)
            }
            // The chosen book may have lost its last item; fall back to every book rather than an empty list.
            val selected = bookKey?.takeIf { key -> chips.any { it.key == key } }
            val words = ShelfFilter.fold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
            val items = all.filter { item ->
                val kindOk = when (kind) {
                    QuoteKindFilter.ALL -> true
                    QuoteKindFilter.QUOTES -> item.isQuote
                    QuoteKindFilter.BOOKMARKS -> !item.isQuote
                }
                kindOk && (selected == null || bookKey(item) == selected) && matches(words, item, titles)
            }
            return QuotesUiState(
                loaded = true,
                all = all,
                items = items,
                currentTitles = titles,
                bookChips = chips,
                kind = kind,
                selectedBook = selected,
            )
        }

        private fun matches(words: List<String>, item: BookmarkEntity, titles: Map<String, String>): Boolean {
            if (words.isEmpty()) return true
            val title = item.bookId?.let { titles[it] } ?: item.bookTitleSnapshot
            val haystack = ShelfFilter.fold(item.sentenceText) + "\u001F" +
                ShelfFilter.fold(item.note.orEmpty()) + "\u001F" + ShelfFilter.fold(title)
            return words.all { it in haystack }
        }
    }
}
