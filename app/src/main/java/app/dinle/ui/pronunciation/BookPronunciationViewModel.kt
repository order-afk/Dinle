package app.dinle.ui.pronunciation

import androidx.lifecycle.viewModelScope
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.data.repository.PronunciationRepository
import app.dinle.tts.SpeechPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The reader's sheet: the rules that apply to one book, its own first, then the global ones of its language. */
class BookPronunciationViewModel(
    repository: PronunciationRepository,
    preview: SpeechPreview,
    bookId: BookId,
    language: BookLanguage,
) : RuleEditingViewModel(repository, preview) {
    val state: StateFlow<List<PronunciationRuleEntity>> = repository.observeForBook(bookId, language)
        .map { rules -> rules.sortedBy { it.bookId == null } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}
