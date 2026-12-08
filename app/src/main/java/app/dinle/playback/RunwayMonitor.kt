package app.dinle.playback

import kotlin.math.roundToLong

/**
 * Governor v2 §2.3: is the playback buffer really running dry? Pure logic (no android.*).
 *
 * The effective RTF divides synthesis time by the buffer a segment really adds (its audio plus the sink's gap), so
 * short dialogue cues are measured fairly instead of being excluded. The window only holds samples made at the
 * current `numSteps`, so a decision is never based on audio made at a different quality. Nothing counts as risk until
 * the run is [primed]: the fill after every restart starts from an empty buffer and says nothing about starvation.
 */
class RunwayMonitor {
    private val window = ArrayDeque<Pair<Long, Long>>() // (synthMs, addedMs)
    private var steps: Int? = null
    private var primed = false
    private var synthThisRun = 0L
    private var lastBufferedMs = 0L

    /** A producer run starts (Play, skip, speed, voice, resume, engine switch): forget the previous run. */
    fun startRun() {
        window.clear()
        steps = null
        primed = false
        synthThisRun = 0
        lastBufferedMs = 0
    }

    /** One synthesized QUALITY segment; [lowMs] is the run's low watermark. */
    fun add(sample: ResourceGovernor.Sample, lowMs: Long) {
        synthThisRun += sample.synthMs
        if (sample.bufferedMs >= lowMs || synthThisRun >= PRIME_SYNTH_MS) primed = true
        if (sample.numSteps != steps) {
            window.clear()
            steps = sample.numSteps
        }
        // The first timed segment of a run pays ORT's first-run warm-up: it primes, but is not timed.
        if (!sample.firstOfRun && sample.addedMs > 0) {
            window.addLast(sample.synthMs to sample.addedMs)
            while (window.size > WINDOW) window.removeFirst()
        }
        lastBufferedMs = sample.bufferedMs
    }

    /** Σ synthMs / Σ addedMs over the window; null with fewer than [MIN_SAMPLES]. */
    fun effectiveRtf(): Double? {
        if (window.size < MIN_SAMPLES) return null
        return window.sumOf { it.first }.toDouble() / window.sumOf { it.second }
    }

    /** How long the buffer lasts while producing flat out at the effective RTF; null when it does not drain. */
    fun timeToEmptyMs(): Long? {
        val r = effectiveRtf() ?: return null
        if (r <= 1.0) return null
        val drain = 1.0 - 1.0 / r // audio-ms lost per wall-ms
        return (lastBufferedMs / drain).roundToLong()
    }

    fun atRisk(): Boolean {
        if (!primed) return false
        if (lastBufferedMs < FLOOR_MS) return true
        val tte = timeToEmptyMs() ?: return false
        return tte < HORIZON_MS
    }

    fun samples(): Int = window.size

    fun steps(): Int? = steps

    fun primed(): Boolean = primed

    fun lastBufferedMs(): Long = lastBufferedMs

    companion object {
        /** PLAN's "last 10 segments". */
        const val WINDOW: Int = 10
        const val MIN_SAMPLES: Int = 3

        /** A run whose synthesis has taken this long is primed even if the buffer never reached low water. */
        const val PRIME_SYNTH_MS: Long = 20_000

        /** Below this an underrun is seconds away, whatever the RTF says (also covers a stalled producer). */
        const val FLOOR_MS: Long = 6_000

        /** ~3× the worst escalation chain (3 samples at 4 steps, 3 at 3 steps, then an engine switch). */
        const val HORIZON_MS: Long = 90_000

        /** Of the high watermark: a runway episode only recovers after a sample this full (54 s for QUALITY). */
        const val REFILL_FRACTION: Double = 0.9
    }
}
