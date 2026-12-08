package app.dinle.playback

import app.dinle.core.model.BookLanguage
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.EngineProfile
import app.dinle.core.tts.SynthesisParams
import app.dinle.data.InstalledModel
import app.dinle.data.Settings

/** Which model and voice play a book: the per-language choice in Settings if still installed, else the newest match. */
object ProfileResolver {
    fun profile(kind: EngineKind, language: BookLanguage, settings: Settings, models: List<InstalledModel>): EngineProfile? {
        val candidates = models.filter { it.kind == kind && language in it.languages }
        val chosen = when (kind) {
            EngineKind.QUALITY -> settings.qualityModelIds[language]
            EngineKind.ECO -> settings.ecoModelIds[language]
        }
        val model = candidates.firstOrNull { it.id == chosen } ?: candidates.maxByOrNull { it.installedAt } ?: return null
        return EngineProfile(kind, model.id, numThreads = if (kind == EngineKind.QUALITY) 2 else 1)
    }

    fun params(kind: EngineKind, language: BookLanguage, settings: Settings, speed: Float): SynthesisParams {
        val voice = when (kind) {
            EngineKind.QUALITY -> settings.qualityVoiceIds[language]
            EngineKind.ECO -> settings.ecoVoiceIds[language]
        } ?: 0
        return SynthesisParams(language = language, voiceId = voice, speed = speed.coerceIn(0.5f, 2.0f))
    }
}
