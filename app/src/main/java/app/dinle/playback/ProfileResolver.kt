package app.dinle.playback

import app.dinle.core.model.BookLanguage
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.EngineProfile
import app.dinle.core.tts.SynthesisParams
import app.dinle.data.InstalledModel
import app.dinle.data.Settings

/** Which model and voice play a book: the per-language choice in Settings if still installed, else the newest match. */
object ProfileResolver {
    /** The installed models that can play [language] on [kind]. */
    fun candidates(kind: EngineKind, language: BookLanguage, models: List<InstalledModel>): List<InstalledModel> =
        models.filter { it.kind == kind && language in it.languages }

    /** The model that plays [language] on [kind]; Settings, the reader's voice sheet and playback all use this. */
    fun model(kind: EngineKind, language: BookLanguage, settings: Settings, models: List<InstalledModel>): InstalledModel? {
        val candidates = candidates(kind, language, models)
        val chosen = settings.modelIdFor(kind, language)
        return candidates.firstOrNull { it.id == chosen } ?: candidates.maxByOrNull { it.installedAt }
    }

    fun profile(kind: EngineKind, language: BookLanguage, settings: Settings, models: List<InstalledModel>): EngineProfile? {
        val model = model(kind, language, settings, models) ?: return null
        return EngineProfile(kind, model.id, numThreads = if (kind == EngineKind.QUALITY) 2 else 1)
    }

    /** The persisted speaker for this engine and the book's language (EN and TR are kept apart), default 0. */
    fun params(kind: EngineKind, language: BookLanguage, settings: Settings, speed: Float): SynthesisParams =
        SynthesisParams(language = language, voiceId = settings.voiceFor(kind, language), speed = speed.coerceIn(0.5f, 2.0f))
}
