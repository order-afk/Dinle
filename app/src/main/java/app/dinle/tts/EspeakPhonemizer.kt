package app.dinle.tts

import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import java.io.File
import java.util.UUID

/**
 * Text → Piper phoneme codepoints via piper-phonemize (espeak-ng). sherpa-onnx ≥ 2.0 no longer phonemizes.
 *
 * espeak-ng initialises once per process (call_once) and keeps reading its data directory afterwards, so it
 * must not point into a model directory the user can delete. The first ECO load copies the package's
 * espeak-ng-data to [sharedDataDir] once; every later load reuses it. Only called on the "tts-synth" thread:
 * espeak-ng is not thread-safe.
 */
class EspeakPhonemizer(private val sharedDataDir: File) {
    private var initialized = false

    fun ensureInitialized(packageData: File) {
        if (initialized) return
        if (sharedDataDir.listFiles().isNullOrEmpty()) install(packageData)
        val rate = piperPhonemizeInitialize(sharedDataDir.path)
        // > 0 on the first successful call; 0 means an earlier call in this process already ran it.
        check(rate >= 0) { "espeak-ng failed to initialise from ${sharedDataDir.path}" }
        initialized = true
    }

    /** One inner array per sentence, as sherpa's GenerationConfig.phonemeCodepoints expects. */
    fun phonemize(text: String, voice: String): Array<IntArray> {
        val result = piperPhonemizeText(text, voice) ?: error("espeak-ng could not phonemize for voice '$voice'")
        try {
            return Array(result.numSentences) { i -> result.getPhonemes(i) }
        } finally {
            result.close()
        }
    }

    private fun install(packageData: File) {
        val staging = File(sharedDataDir.parentFile, ".staging-espeak-${UUID.randomUUID()}")
        try {
            check(packageData.copyRecursively(staging, overwrite = true)) { "copy failed" }
            sharedDataDir.deleteRecursively()
            check(staging.renameTo(sharedDataDir)) { "rename failed" }
        } finally {
            staging.deleteRecursively()
        }
    }
}
