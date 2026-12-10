package app.dinle.ui.reader

import app.dinle.core.model.Book
import app.dinle.core.model.ChapterText
import app.dinle.core.search.SearchHit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the search sheet shows (spec §13.4). */
data class BookSearchState(
    val query: String = "",
    val searching: Boolean = false,
    val hits: List<SearchHit> = emptyList(),
    val capped: Boolean = false,
    /** The query is shorter than `BookTextSearcher.MIN_QUERY_CHARS`: nothing is searched. */
    val tooShort: Boolean = true,
)

/**
 * v1.4 rc2 §13.4: in-book search for the reader, owned by its ViewModel (so loaded chapter texts outlive the sheet).
 * CONTRACT STUB: Wave 2B implements debounce, cancellation and the chapter-text memo behind this API.
 */
class BookSearch(
    private val scope: CoroutineScope,
    private val book: () -> Book?,
    private val load: suspend (Book, Int) -> ChapterText,
) {
    private val _state = MutableStateFlow(BookSearchState())
    val state: StateFlow<BookSearchState> = _state.asStateFlow()

    fun setQuery(text: String) {
        _state.value = _state.value.copy(query = text)
    }

    fun clear() {
        _state.value = BookSearchState()
    }
}
