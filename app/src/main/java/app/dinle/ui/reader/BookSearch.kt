package app.dinle.ui.reader

import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.ChapterText
import app.dinle.core.search.BookTextSearcher
import app.dinle.core.search.SearchChapter
import app.dinle.core.search.SearchHit
import app.dinle.core.search.SearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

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
 * v1.4 rc2 §13.4: in-book search for the reader, owned by its ViewModel, so the query, the results and the loaded
 * chapter texts outlive the sheet (closing and reopening it shows the same results and reloads nothing).
 *
 * [setQuery] updates [state] at once (the field must echo every key), then a single collector waits [debounceMs]
 * and searches on [searchDispatcher]. It uses `collectLatest`, so a new query cancels both the pending wait and a
 * running scan: only the latest query ever reaches the state.
 *
 * [searchDispatcher] and [debounceMs] exist for JVM tests; the ViewModel uses the defaults.
 */
class BookSearch(
    private val scope: CoroutineScope,
    private val book: () -> Book?,
    private val load: suspend (Book, Int) -> ChapterText,
    private val searchDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val debounceMs: Long = DEBOUNCE_MS,
    private val searcher: BookTextSearcher = BookTextSearcher(),
) {
    private val _state = MutableStateFlow(BookSearchState())
    val state: StateFlow<BookSearchState> = _state.asStateFlow()

    /**
     * The normalized query the collector works on. A StateFlow conflates equal values, so a keystroke that does not
     * change the folded query (a trailing space, `I` → `ı`) starts no new search and keeps the shown results.
     */
    private val needles = MutableStateFlow("")

    /**
     * Each loaded chapter's text and title for the reader's lifetime (§13.4: "a second query reloads nothing"). Only
     * the strings are kept: a `ChapterText` also carries blocks and segments the search never needs. Keyed by book
     * too, should the same reader ever show another book. Concurrent because the scan runs off the main thread.
     */
    private val memo = ConcurrentHashMap<MemoKey, SearchChapter>()

    private data class MemoKey(val bookId: BookId, val chapterIndex: Int)

    init {
        scope.launch {
            needles.collectLatest { needle ->
                if (needle.length < BookTextSearcher.MIN_QUERY_CHARS) return@collectLatest
                delay(debounceMs)
                val result = withContext(searchDispatcher) { runSearch(needle) }
                // collectLatest already cancels a superseded search; this guard also covers a clear() that lands
                // between the scan's end and this update.
                _state.update { current ->
                    if (needles.value != needle) {
                        current
                    } else {
                        current.copy(searching = false, hits = result.hits, capped = result.capped)
                    }
                }
            }
        }
    }

    /** The field's text changed. Results of the previous query stay visible until the new ones arrive. */
    fun setQuery(text: String) {
        val needle = searcher.normalizeQuery(text)
        val tooShort = needle.length < BookTextSearcher.MIN_QUERY_CHARS
        _state.update { current ->
            when {
                tooShort -> BookSearchState(query = text, tooShort = true)
                // Same folded query: whatever is shown (or still being searched) is already its answer.
                needle == needles.value -> current.copy(query = text)
                else -> current.copy(query = text, searching = true, tooShort = false)
            }
        }
        needles.value = needle
    }

    /** Empties the field and the results; a pending or running search is cancelled. The chapter memo stays. */
    fun clear() {
        needles.value = ""
        _state.value = BookSearchState()
    }

    private suspend fun runSearch(needle: String): SearchResult {
        val current = book() ?: return SearchResult.EMPTY
        return try {
            searcher.search(needle, current.chapters.size) { index -> chapter(current, index) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The searcher itself should not throw; if it does, an empty result beats a spinner that never stops.
            SearchResult.EMPTY
        }
    }

    /** The memoized chapter, loading it on first use; null (skipped by the searcher) when it cannot be read. */
    private suspend fun chapter(book: Book, index: Int): SearchChapter? {
        val key = MemoKey(book.id, index)
        memo[key]?.let { return it }
        val text = try {
            load(book, index).text
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A broken spine item must not hide the rest of the book's hits. Not memoized: an I/O hiccup may pass.
            return null
        }
        // A blank title stays blank: the row shows the localized "Chapter n" instead.
        val title = book.chapters.getOrNull(index)?.title.orEmpty()
        return SearchChapter(index, title, text).also { memo[key] = it }
    }

    companion object {
        /** §13.4: long enough to skip the intermediate states of a typed word, short enough to feel live. */
        const val DEBOUNCE_MS: Long = 200L
    }
}
