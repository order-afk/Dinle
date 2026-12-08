package app.dinle.tts

import kotlin.math.abs
import kotlin.math.roundToInt

/** sherpa returns float samples in [-1, 1]; the audio sink wants trimmed mono PCM16 (TtsEngine contract). */
object Pcm {
    /** ≈ −50 dBFS. Engines emit low-level noise in "silent" stretches, so exact zero is too strict. */
    const val SILENCE_THRESHOLD: Float = 0.003f
    const val PADDING_MS: Int = 20

    fun toTrimmedPcm16(samples: FloatArray, sampleRate: Int): ShortArray = toPcm16(trimSilence(samples, sampleRate))

    /** Symmetric clamp to ±32767; NaN (a broken model) becomes silence rather than a click. */
    fun toPcm16(samples: FloatArray): ShortArray = ShortArray(samples.size) { i ->
        val s = samples[i]
        if (s.isNaN()) 0 else (s.coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt().toShort()
    }

    /**
     * Drops leading/trailing samples below [SILENCE_THRESHOLD] but keeps [PADDING_MS] on each side,
     * so consonant onsets are not clipped. Gaps between sentences are the producer's job, not the engine's.
     */
    fun trimSilence(samples: FloatArray, sampleRate: Int): FloatArray {
        val first = samples.indexOfFirst { abs(it) > SILENCE_THRESHOLD }
        if (first < 0) return FloatArray(0)
        val last = samples.indexOfLast { abs(it) > SILENCE_THRESHOLD }
        val pad = sampleRate * PADDING_MS / 1000
        val from = (first - pad).coerceAtLeast(0)
        val to = (last + 1 + pad).coerceAtMost(samples.size)
        return samples.copyOfRange(from, to)
    }
}
