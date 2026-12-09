package app.dinle.domain.library

import java.text.Normalizer
import java.util.Locale

/** The status chips on the Library screen. */
enum class StatusFilter { ALL, READING, UNREAD, FINISHED }

/** What the Library is narrowed to: free text (title or author), a status, and optionally one custom shelf. */
data class ShelfQuery(
    val text: String = "",
    val status: StatusFilter = StatusFilter.ALL,
    val shelfId: Long? = null,
)

/** Pure, Turkish-aware Library filtering (v1.1 spec §3.5). */
object ShelfFilter {
    private val TURKISH: Locale = Locale.forLanguageTag("tr")

    /**
     * Folds [text] for matching. Turkish lower-casing first (İ→i, I→ı), then ı→i, so a search for "istanbul" finds
     * "İSTANBUL" and one for "index" still finds an English "INDEX" (which Turkish rules would turn into "ındex").
     * NFC first, so a decomposed "ü" from one EPUB matches a precomposed one typed on the keyboard.
     */
    fun fold(text: String): String =
        Normalizer.normalize(text.trim(), Normalizer.Form.NFC)
            .lowercase(TURKISH)
            .replace('ı', 'i')
            // Turkish lower-casing of a decomposed "İ" (I + U+0307) leaves the combining dot behind.
            .replace("̇", "")

    fun matches(status: StatusFilter, bookStatus: ShelfStatus): Boolean = when (status) {
        StatusFilter.ALL -> true
        StatusFilter.READING -> bookStatus == ShelfStatus.READING
        StatusFilter.UNREAD -> bookStatus == ShelfStatus.UNREAD
        StatusFilter.FINISHED -> bookStatus == ShelfStatus.FINISHED
    }

    /** True when every whitespace-separated word of [query] occurs in the title or the author. */
    fun matchesText(query: String, title: String, author: String?): Boolean {
        val words = fold(query).split(' ', '\t', '\n').filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val haystack = fold(title) + "\u001F" + fold(author.orEmpty())
        return words.all { it in haystack }
    }

    /** Keeps the order of [items]; status, shelf and text conditions all have to hold. */
    fun <T> apply(
        items: List<T>,
        query: ShelfQuery,
        title: (T) -> String,
        author: (T) -> String?,
        status: (T) -> ShelfStatus,
        shelfIds: (T) -> Set<Long>,
    ): List<T> = items.filter { item ->
        matches(query.status, status(item)) &&
            (query.shelfId == null || query.shelfId in shelfIds(item)) &&
            matchesText(query.text, title(item), author(item))
    }
}
