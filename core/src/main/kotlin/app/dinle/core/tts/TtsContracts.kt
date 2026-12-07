package app.dinle.core.tts

import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.SegmentRef
import kotlinx.coroutines.flow.StateFlow

/** QUALITY = Supertonic 3 (multilingual, 44.1 kHz). ECO = Piper/VITS (one model per language, 22.05 kHz). */
enum class EngineKind { QUALITY, ECO }

/** Load-time identity of a native engine. Any field change ⇒ close() + reload. */
data class EngineProfile(
    val kind: EngineKind,
    val modelId: String,             // InstalledModel id = directory name under filesDir/models/
    val numThreads: Int,             // QUALITY default 2, ECO default 1
) {
    init { require(numThreads in 1..4) { "numThreads out of range: $numThreads" } }
}

/** Per-call knobs. Changing these never reloads a model. */
data class SynthesisParams(
    val language: BookLanguage,
    val voiceId: Int = 0,            // sherpa "sid"
    val speed: Float = 1.0f,         // 1.0 = natural pace
    val numSteps: Int = 5,           // Supertonic flow-matching steps; ignored by ECO
) {
    init {
        require(speed in 0.5f..2.0f) { "speed out of range: $speed" }
        require(numSteps in 2..10) { "numSteps out of range: $numSteps" }
    }
}

interface TtsEngine : AutoCloseable {
    val profile: EngineProfile
    val sampleRate: Int
    val languages: Set<BookLanguage>
    val voiceCount: Int

    /**
     * Blocking. Called ONLY on EngineManager's single "tts-synth" thread.
     * Returns mono PCM16 at [sampleRate], leading/trailing silence trimmed (keep 20 ms),
     * or null if [isCancelled] became true during generation.
     */
    fun synthesize(text: String, params: SynthesisParams, isCancelled: () -> Boolean): ShortArray?

    /** Idempotent. Frees native memory. Called ONLY on the "tts-synth" thread. */
    override fun close()
}

enum class PlaybackStatus { IDLE, PREPARING, PLAYING, BUFFERING, PAUSED, ENDED, ERROR }

enum class PlaybackError { NO_MODEL, MODEL_LOAD_FAILED, LOW_MEMORY, SYNTHESIS_FAILED, AUDIO_OUTPUT_FAILED }

sealed interface SleepTimer {
    data class Minutes(val minutes: Int) : SleepTimer
    data object EndOfChapter : SleepTimer
}

data class PlaybackState(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val bookId: BookId? = null,
    val current: SegmentRef? = null, // segment AUDIBLE now (PLAYING) or last audible (PAUSED)
    val engine: EngineKind? = null,
    val bufferedMs: Long = 0,
    val error: PlaybackError? = null,
    val degraded: Boolean = false,   // ResourceGovernor lowered quality (Phase 5)
    val sleepAtMillis: Long? = null,
)

/** The single command surface for UI + MediaSession. Implemented only by playback/PlaybackEngine (actor). */
interface PlaybackController {
    val state: StateFlow<PlaybackState>
    fun play(bookId: BookId, from: SegmentRef)
    fun pause()
    fun resume()
    fun skip(deltaSegments: Int)
    fun switchEngine(kind: EngineKind)
    fun setSpeed(speed: Float)
    fun setSleepTimer(timer: SleepTimer?)
    fun stop()
}
