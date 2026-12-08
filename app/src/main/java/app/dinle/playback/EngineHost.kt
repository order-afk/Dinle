package app.dinle.playback

import app.dinle.core.tts.EngineProfile
import app.dinle.core.tts.SynthesisParams
import app.dinle.core.tts.TtsEngine

/**
 * What playback needs from EngineManager (the only code that touches sherpa-onnx). An interface so
 * PlaybackEngineTest can run the whole pipeline on a fake engine under runTest.
 */
interface EngineHost {
    /** Makes [profile] the one resident engine (closing any other first) and returns it, for its properties only. */
    suspend fun acquire(profile: EngineProfile): TtsEngine

    /**
     * Synthesizes [text] with [profile] on the tts-synth thread, loading it first if it was released meanwhile.
     * Returns null if [isCancelled] turned true during generation.
     */
    suspend fun synthesize(profile: EngineProfile, text: String, params: SynthesisParams, isCancelled: () -> Boolean): ShortArray?

    /** Frees the resident engine (§3.4 release triggers); the next synthesize loads it again. */
    suspend fun release()
}
