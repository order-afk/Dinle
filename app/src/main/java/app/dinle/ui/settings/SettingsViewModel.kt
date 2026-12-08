package app.dinle.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dinle.core.model.BookLanguage
import app.dinle.core.tts.EngineKind
import app.dinle.data.InstalledModel
import app.dinle.data.ModelRepository
import app.dinle.data.Settings
import app.dinle.data.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One engine × language slot: the installed models that can fill it and the one in use (ProfileResolver's rule). */
data class VoiceSlot(
    val kind: EngineKind,
    val language: BookLanguage,
    val candidates: List<InstalledModel>,
    val model: InstalledModel?,
    val voiceId: Int,
)

data class SettingsUiState(val settings: Settings = Settings(), val slots: List<VoiceSlot> = emptyList())

/** Settings screen (Phase 5). Writes go straight to DataStore; playback reads them at the next play or restart. */
class SettingsViewModel(
    private val repository: SettingsRepository,
    models: ModelRepository,
) : ViewModel() {
    val state: StateFlow<SettingsUiState> = combine(repository.settings, models.observeModels()) { s, installed ->
        SettingsUiState(s, slots(s, installed))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun setEngine(kind: EngineKind) = update { it.copy(engine = kind) }

    fun setModel(slot: VoiceSlot, model: InstalledModel) = update {
        // A different model has its own voice numbering: start again at voice 0.
        when (slot.kind) {
            EngineKind.QUALITY -> it.copy(
                qualityModelIds = it.qualityModelIds + (slot.language to model.id),
                qualityVoiceIds = it.qualityVoiceIds - slot.language,
            )
            EngineKind.ECO -> it.copy(
                ecoModelIds = it.ecoModelIds + (slot.language to model.id),
                ecoVoiceIds = it.ecoVoiceIds - slot.language,
            )
        }
    }

    fun setVoice(slot: VoiceSlot, voiceId: Int) {
        val count = slot.model?.voiceCount ?: return
        val voice = voiceId.coerceIn(0, (count - 1).coerceAtLeast(0))
        update {
            when (slot.kind) {
                EngineKind.QUALITY -> it.copy(qualityVoiceIds = it.qualityVoiceIds + (slot.language to voice))
                EngineKind.ECO -> it.copy(ecoVoiceIds = it.ecoVoiceIds + (slot.language to voice))
            }
        }
    }

    fun setPauseScale(scale: Float) = update { it.copy(pauseScale = scale.coerceIn(0.5f, 2.0f)) }

    fun setAutoEco(on: Boolean) = update { it.copy(autoEco = on) }

    fun setFollowAudio(on: Boolean) = update { it.copy(followAudio = on) }

    fun setFontScale(scale: Float) = update { it.copy(fontScale = scale.coerceIn(0.7f, 2.0f)) }

    fun setLineHeight(height: Float) = update { it.copy(lineHeight = height.coerceIn(1.0f, 2.2f)) }

    private fun update(transform: (Settings) -> Settings) {
        viewModelScope.launch { repository.update(transform) }
    }

    private fun slots(s: Settings, installed: List<InstalledModel>): List<VoiceSlot> =
        EngineKind.entries.flatMap { kind ->
            BookLanguage.entries.map { language ->
                val candidates = installed.filter { it.kind == kind && language in it.languages }
                val chosen = if (kind == EngineKind.QUALITY) s.qualityModelIds[language] else s.ecoModelIds[language]
                // Same fallback as ProfileResolver: the chosen model if still installed, else the newest match.
                val model = candidates.firstOrNull { it.id == chosen } ?: candidates.maxByOrNull { it.installedAt }
                val voice = (if (kind == EngineKind.QUALITY) s.qualityVoiceIds[language] else s.ecoVoiceIds[language]) ?: 0
                VoiceSlot(kind, language, candidates, model, voice)
            }
        }
}
