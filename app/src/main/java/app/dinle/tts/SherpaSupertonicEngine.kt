// sherpa-onnx 2.0.3 Kotlin API, from Context7 (/k2-fsa/sherpa-onnx) + kotlin-api/Tts.kt. Work only from this list:
// 1. OfflineTts(assetManager = null, config: OfflineTtsConfig) → newFromFile (real paths); init throws if ptr == 0.
// 2. OfflineTtsConfig(model: OfflineTtsModelConfig, ruleFsts, ruleFars, maxNumSentences = 1, silenceScale = 0.2f).
// 3. OfflineTtsModelConfig(vits, matcha, kokoro, zipvoice, kitten, pocket, supertonic, numThreads, debug, provider = "cpu").
// 4. OfflineTtsSupertonicModelConfig(durationPredictor, textEncoder, vectorEstimator, vocoder, ttsJson, unicodeIndexer, voiceStyle).
// 5. OfflineTtsVitsModelConfig(model, lexicon, tokens, dataDir /* IGNORED since 2.0 */, dictDir, noiseScale, noiseScaleW, lengthScale).
// 6. GenerationConfig(silenceScale, speed, sid, …, numSteps = 5, extra: Map<String,String>?, phonemeCodepoints: Array<IntArray>?).
//    Supertonic extra keys: "lang" (default "en"), "seed" (−1 = random), "speed" (else config.speed, default 1.05), "num_steps".
// 7. generateWithConfigAndCallback(text, config, callback: (FloatArray) -> Int): GeneratedAudio(samples: FloatArray, sampleRate).
//    Callback returning 0 stops generation after the current chunk; non-zero continues.
//    Pass a SherpaProgressCallback, never a lambda: JNI needs invoke([F)Ljava/lang/Integer; (see that class).
// 8. sampleRate(), numSpeakers(), lang() (VITS espeak voice from metadata, "" if none); release: free() (never finalize).
package app.dinle.tts

import app.dinle.core.model.BookLanguage
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.EngineProfile
import app.dinle.core.tts.SynthesisParams
import app.dinle.core.tts.TtsEngine
import app.dinle.importer.ModelManifest
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig

/**
 * QUALITY engine (Supertonic 3, 44.1 kHz). Constructed, called and closed only on EngineManager's "tts-synth"
 * thread, which is what makes close() racing generate() impossible (PLAN §3.4).
 */
class SherpaSupertonicEngine(
    override val profile: EngineProfile,
    manifest: ModelManifest.Quality,
) : TtsEngine {
    // Before the native load, so a wrong profile never leaks a model.
    init { require(profile.kind == EngineKind.QUALITY) { "not a QUALITY profile: $profile" } }

    private val tts: OfflineTts = OfflineTts(
        config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                supertonic = OfflineTtsSupertonicModelConfig(
                    durationPredictor = manifest.durationPredictor.path,
                    textEncoder = manifest.textEncoder.path,
                    vectorEstimator = manifest.vectorEstimator.path,
                    vocoder = manifest.vocoder.path,
                    ttsJson = manifest.ttsJson.path,
                    unicodeIndexer = manifest.unicodeIndexer.path,
                    voiceStyle = manifest.voiceBin.path,
                ),
                numThreads = profile.numThreads,
                provider = "cpu",
            ),
        ),
    )
    private var closed = false

    override val sampleRate: Int = tts.sampleRate()
    override val languages: Set<BookLanguage> = manifest.languages
    override val voiceCount: Int = tts.numSpeakers().coerceAtLeast(1) // single-speaker models report 0

    override fun synthesize(text: String, params: SynthesisParams, isCancelled: () -> Boolean): ShortArray? {
        check(!closed) { "engine closed" }
        val config = GenerationConfig(
            // Supertonic's natural pace is 1.05 (its default), so our 1.0 maps onto it.
            speed = params.speed * NATURAL_SPEED,
            sid = params.voiceId.coerceIn(0, voiceCount - 1),
            numSteps = params.numSteps,
            // Fixed seed: re-listening to a sentence sounds the same (PLAN §3.5 baseline).
            extra = mapOf("lang" to params.language.tag, "seed" to SEED.toString()),
        )
        val audio = tts.generateWithConfigAndCallback(text, config, SherpaProgressCallback(isCancelled))
        if (isCancelled()) return null
        return Pcm.toTrimmedPcm16(audio.samples, audio.sampleRate)
    }

    override fun close() {
        if (closed) return
        closed = true
        tts.free()
    }

    private companion object {
        const val NATURAL_SPEED = 1.05f
        const val SEED = 42
    }
}
