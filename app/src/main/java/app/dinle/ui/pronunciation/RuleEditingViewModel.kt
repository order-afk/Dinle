package app.dinle.ui.pronunciation

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dinle.R
import app.dinle.core.model.BookLanguage
import app.dinle.core.text.PronunciationReplacer
import app.dinle.core.text.StarterPack
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.data.repository.PronunciationRepository
import app.dinle.data.repository.RuleDraft
import app.dinle.data.repository.RuleSaveResult
import app.dinle.data.repository.StarterPackImportResult
import app.dinle.tts.PreviewAvailability
import app.dinle.tts.SpeechPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The words of a [SaveNotice]: a plain string, or a plural chosen by [quantity] and formatted with [args]. */
sealed interface NoticeText {
    data class Plain(@StringRes val res: Int) : NoticeText
    data class Counted(@PluralsRes val res: Int, val quantity: Int, val args: List<Int>) : NoticeText

    fun resolve(resources: Resources): String = when (this) {
        is Plain -> resources.getString(res)
        is Counted -> resources.getQuantityString(res, quantity, *args.toTypedArray())
    }
}

/** A one-shot "saved" message; [id] makes two equal messages in a row distinct. */
data class SaveNotice(val text: NoticeText, val id: Long)

/** v1.4.1 §3.4: the snackbar after a starter pack import. */
fun starterPackNotice(result: StarterPackImportResult): NoticeText = when {
    result.addedCount == 0 -> NoticeText.Plain(R.string.pron_pack_all_present)
    result.skippedCount == 0 -> NoticeText.Counted(R.plurals.pron_pack_added, result.addedCount, listOf(result.addedCount))
    else -> NoticeText.Counted(
        R.plurals.pron_pack_added_kept, result.addedCount, listOf(result.addedCount, result.skippedCount),
    )
}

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
                _notice.value = SaveNotice(NoticeText.Plain(if (result.merged) R.string.pron_merged else R.string.pron_saved), ++noticeSeq)
            }
            onResult(result)
        }
    }

    private var importing = false

    /** v1.4.1 §3.3: adds a starter pack's missing rules as global rules; a second tap while one runs is ignored. */
    fun importStarterPack(pack: StarterPack) {
        if (importing) return
        importing = true
        viewModelScope.launch {
            try {
                _notice.value = SaveNotice(starterPackNotice(repository.importStarterPack(pack)), ++noticeSeq)
            } finally {
                importing = false
            }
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
