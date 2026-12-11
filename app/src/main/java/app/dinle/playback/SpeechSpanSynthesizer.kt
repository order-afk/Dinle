package app.dinle.playback

import app.dinle.core.tts.EngineProfile
import app.dinle.core.tts.SynthesisParams

/**
 * v1.5.0 spec §3.3: reads a multi-voice sentence. Each span is one `synthesize` call on the SAME profile with only the
 * speaker id changed (`params.copy(voiceId = …)` is a per-call sherpa sid: no model reload, no new session). Buffers are
 * joined whole, so no span loses its tail, with [GAP_MS] of silence where the voice changes.
 */
object SpeechSpanSynthesizer {
    /** The breath between two speakers: long enough to hear a new voice start, short enough not to read as a pause. */
    const val GAP_MS: Long = 55

    /** Null as soon as one span is cancelled (a restart); an empty plan gives an empty buffer. */
    suspend fun synthesize(
        host: EngineHost,
        profile: EngineProfile,
        params: SynthesisParams,
        spans: List<SpeechSpan>,
        sampleRate: Int,
        isCancelled: () -> Boolean,
    ): ShortArray? {
        if (spans.isEmpty()) return ShortArray(0)
        val gap = (sampleRate * GAP_MS / 1000).toInt()
        val parts = ArrayList<ShortArray>(spans.size * 2)
        var lastVoice: Int? = null
        for (span in spans) {
            val pcm = host.synthesize(profile, span.text, params.copy(voiceId = span.voiceId), isCancelled) ?: return null
            if (pcm.isEmpty()) continue
            if (lastVoice != null && lastVoice != span.voiceId) parts += ShortArray(gap)
            parts += pcm
            lastVoice = span.voiceId
        }
        val out = ShortArray(parts.sumOf { it.size })
        var at = 0
        for (p in parts) {
            p.copyInto(out, at)
            at += p.size
        }
        return out
    }
}
