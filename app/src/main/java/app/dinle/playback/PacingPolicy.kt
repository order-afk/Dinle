package app.dinle.playback

/**
 * Governor v2 §2.3: duty-cycles the QUALITY producer while the phone is warm, so it never runs both threads flat
 * out for a 26–35 s burst. It shaves peak power only (the work per listened minute is fixed by the model), costs no
 * audio quality and no reload, and rests only with [MIN_RUNWAY_MS] buffered, so it can never cause an underrun.
 */
object PacingPolicy {
    /** Share of wall time spent synthesizing while pacing: 0.5 means rest as long as the segment took. */
    const val DUTY: Double = 0.5

    /** No rest below this much buffered audio (above the 20 s burst floor). */
    const val MIN_RUNWAY_MS: Long = 30_000

    /** One rest never exceeds this, so a long segment does not leave the producer idle for long. */
    const val MAX_REST_MS: Long = 5_000

    /** How long the producer rests after a segment that took [synthMs] and left [bufferedMs] buffered. */
    fun restMs(active: Boolean, synthMs: Long, bufferedMs: Long, highMs: Long): Long {
        if (!active || synthMs <= 0 || bufferedMs < MIN_RUNWAY_MS || bufferedMs >= highMs) return 0
        return minOf((synthMs * (1 - DUTY) / DUTY).toLong(), MAX_REST_MS)
    }
}
