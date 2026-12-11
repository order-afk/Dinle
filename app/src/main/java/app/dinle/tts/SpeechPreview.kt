package app.dinle.tts

import app.dinle.core.model.BookLanguage
import app.dinle.core.text.PronunciationReplacer
import app.dinle.core.text.SpeechNormalizer
import app.dinle.core.text.TextCleaner
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.PlaybackState
import app.dinle.core.tts.PlaybackStatus
import app.dinle.data.InstalledModel
import app.dinle.data.Settings
import app.dinle.playback.EngineHost
import app.dinle.playback.PlaybackEngine
import app.dinle.playback.ProfileResolver
import app.dinle.ui.models.PcmPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

/** Whether the pronunciation editor's "Listen" button can play a preview now. */
enum class PreviewAvailability {
    READY,

    /** No installed voice speaks the language. */
    NO_VOICE,

    /** A book is playing or paused: a preview would swap the one resident engine under it. */
    BUSY,
}

/**
 * v1.2 spec §4 (M3): speaks a short text through the same seam as a book (cleaner, rules, normalizer) with the voice
 * the book's language would use. Synthesis goes through [host] (EngineManager, the only sherpa caller) and only while
 * the player is idle; the engine is released afterwards, so a preview never keeps a model resident.
 */
class SpeechPreview(
    private val host: EngineHost,
    private val settings: Flow<Settings>,
    private val models: Flow<List<InstalledModel>>,
    private val playback: StateFlow<PlaybackState>,
) {
    fun availability(language: BookLanguage): Flow<PreviewAvailability> =
        combine(settings, models, playback) { s, installed, state -> availability(language, s, installed, state) }.distinctUntilChanged()

    /** Synthesizes and plays [text] with [replacer] applied; false when a preview is not possible now. */
    suspend fun speak(text: String, language: BookLanguage, replacer: PronunciationReplacer): Boolean {
        val s = settings.first()
        val installed = models.first()
        if (availability(language, s, installed, playback.value) != PreviewAvailability.READY) return false
        val kind = kindFor(language, s, installed) ?: return false
        val profile = ProfileResolver.profile(kind, language, s, installed) ?: return false
        val display = TextCleaner.clean(text)
        val speech = replacer.speakText(display, SpeechNormalizer.normalize(display, language))
        if (speech.isBlank()) return false
        return try {
            val sampleRate = host.acquire(profile).sampleRate
            val pcm = host.synthesize(profile, speech, ProfileResolver.params(kind, language, s, s.speed)) { false } ?: return false
            PcmPreview.play(pcm, sampleRate)
            true
        } finally {
            // Only if nothing started playing meanwhile; playback reloads its own engine anyway.
            if (playback.value.status !in BUSY_STATES) host.release()
        }
    }

    /** v1.5.0: whether a cast voice can be previewed now; casting is Quality-only, so only a Quality voice counts. */
    fun castAvailability(language: BookLanguage): Flow<PreviewAvailability> =
        combine(settings, models, playback) { s, installed, state ->
            when {
                ProfileResolver.model(EngineKind.QUALITY, language, s, installed) == null -> PreviewAvailability.NO_VOICE
                state.status in BUSY_STATES -> PreviewAvailability.BUSY
                else -> PreviewAvailability.READY
            }
        }.distinctUntilChanged()

    /**
     * v1.5.0 spec §4: [text] in Quality speaker [voiceId], the way a cast line is heard: same seam, only the speaker id
     * differs (params.copy). The engine stays loaded so comparing voices never reloads it; the Voice cast screen calls
     * [releaseIdle] when it closes.
     */
    suspend fun speakVoice(text: String, language: BookLanguage, voiceId: Int): Boolean {
        val s = settings.first()
        val installed = models.first()
        if (playback.value.status in BUSY_STATES) return false
        val profile = ProfileResolver.profile(EngineKind.QUALITY, language, s, installed) ?: return false
        val display = TextCleaner.clean(text)
        val speech = SpeechNormalizer.normalize(display, language)
        if (speech.isBlank()) return false
        val sampleRate = host.acquire(profile).sampleRate
        val params = ProfileResolver.params(EngineKind.QUALITY, language, s, s.speed).copy(voiceId = voiceId)
        val pcm = host.synthesize(profile, speech, params) { false } ?: return false
        PcmPreview.play(pcm, sampleRate)
        return true
    }

    /** Frees the engine previews loaded, unless a book started playing meanwhile (playback keeps its own). */
    suspend fun releaseIdle() {
        if (playback.value.status !in BUSY_STATES) host.release()
    }

    private fun availability(language: BookLanguage, s: Settings, installed: List<InstalledModel>, state: PlaybackState): PreviewAvailability =
        when {
            kindFor(language, s, installed) == null -> PreviewAvailability.NO_VOICE
            state.status in BUSY_STATES -> PreviewAvailability.BUSY
            else -> PreviewAvailability.READY
        }

    /** The default engine if it has a voice for [language], else the other one. */
    private fun kindFor(language: BookLanguage, s: Settings, installed: List<InstalledModel>): EngineKind? =
        listOf(s.engine, if (s.engine == EngineKind.QUALITY) EngineKind.ECO else EngineKind.QUALITY)
            .firstOrNull { ProfileResolver.model(it, language, s, installed) != null }

    private companion object {
        val BUSY_STATES: Set<PlaybackStatus> = PlaybackEngine.ACTIVE + PlaybackStatus.PAUSED
    }
}
