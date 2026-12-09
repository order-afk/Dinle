package app.dinle.ui.pronunciation

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dinle.R
import app.dinle.core.model.BookLanguage
import app.dinle.core.text.PronunciationReplacer
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.data.repository.PronunciationRepository
import app.dinle.data.repository.RuleDraft
import app.dinle.data.repository.RuleSaveResult
import app.dinle.tts.PreviewAvailability
import app.dinle.tts.SpeechPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A one-shot "saved" message; [id] makes two equal messages in a row distinct. */
data class SaveNotice(@StringRes val message: Int, val id: Long)

/**
 * What the rule list and the rule editor need from either screen (the dictionary screen and the reader's sheet), so
 * both share one editor. Writes run in [viewModelScope] so a save outlives the sheet that started it.
 */
abstract class RuleEditingViewModel(
    protected val repository: PronunciationRepository,
    private val preview: SpeechPreview,
) : ViewModel() {
    /** Every rule: the editor's preview builds its replacer from these, as the playback seam would. */
    val allRules: StateFlow<List<PronunciationRuleEntity>> =
        repository.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private val _notice = MutableStateFlow<SaveNotice?>(null)
    val notice: StateFlow<SaveNotice?> = _notice.asStateFlow()
    private var noticeSeq: Long = 0

    fun availability(language: BookLanguage): Flow<PreviewAvailability> = preview.availability(language)

    fun listen(text: String, language: BookLanguage, replacer: PronunciationReplacer) {
        if (_speaking.value) return
        _speaking.value = true
        viewModelScope.launch {
            try {
                preview.speak(text, language, replacer)
            } finally {
                _speaking.value = false
            }
        }
    }

    fun save(draft: RuleDraft, onResult: (RuleSaveResult) -> Unit) {
        viewModelScope.launch {
            val result = repository.save(draft)
            if (result is RuleSaveResult.Saved) {
                _notice.value = SaveNotice(if (result.merged) R.string.pron_merged else R.string.pron_saved, ++noticeSeq)
            }
            onResult(result)
        }
    }

    fun noticeShown(notice: SaveNotice) {
        _notice.compareAndSet(notice, null)
    }

    fun setEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch { repository.setEnabled(id, enabled) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repository.delete(id) }
    }
}
