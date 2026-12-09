package app.dinle.ui.pronunciation

import androidx.lifecycle.viewModelScope
import app.dinle.core.model.Book
import app.dinle.core.model.BookLanguage
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.data.repository.PronunciationRepository
import app.dinle.tts.SpeechPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** One book's own rules, for the "By book" tab. */
data class BookRules(val book: Book, val rules: List<PronunciationRuleEntity>)

data class PronunciationState(
    val globalTr: List<PronunciationRuleEntity> = emptyList(),
    val globalEn: List<PronunciationRuleEntity> = emptyList(),
    val byBook: List<BookRules> = emptyList(),
    /** The library, by title: the editor's scope choices. */
    val books: List<Book> = emptyList(),
)

/** The dictionary screen opened from Settings: every rule, global ones by language and book ones by book. */
class PronunciationViewModel(
    repository: PronunciationRepository,
    books: Flow<List<Book>>,
    preview: SpeechPreview,
) : RuleEditingViewModel(repository, preview) {
    val state: StateFlow<PronunciationState> = combine(repository.rules, books) { rules, library ->
        val sorted = library.sortedBy { it.title.lowercase() }
        val byBookId = rules.filter { it.bookId != null }.groupBy { it.bookId }
        PronunciationState(
            globalTr = rules.filter { it.bookId == null && it.language == BookLanguage.TR.tag },
            globalEn = rules.filter { it.bookId == null && it.language == BookLanguage.EN.tag },
            // Book rules cascade with their book, so every group has a title.
            byBook = sorted.mapNotNull { book -> byBookId[book.id.value]?.let { BookRules(book, it) } },
            books = sorted,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PronunciationState())
}
