package app.dinle.playback

/**
 * The write cursor of [AudioTrackSink], kept free of android.* so it is unit-tested: one segment's PCM, then its
 * gap as silence, plus an optional tail pad. Every call to [Output.write] has `0 <= offset`, `size > 0` and
 * `offset + size <= buf.size`, which is everything AudioTrack checks before returning ERROR_BAD_VALUE (-2).
 *
 * Silence is never materialised: it is written from one fixed zero buffer, in pieces of at most its length, so
 * a long chapter-break pause at 44.1/48 kHz costs no allocation and no oversized write. Not thread-safe; the
 * sink calls it under its lock.
 */
class PcmFeeder(zeroFrames: Int = DEFAULT_ZERO_FRAMES) {
    /** A non-blocking write: frames accepted (0 when full), or a negative AudioTrack error code. */
    fun interface Output {
        fun write(buf: ShortArray, offset: Int, size: Int): Int
    }

    private val zeros = ShortArray(zeroFrames.coerceAtLeast(1))
    private var pcm: ShortArray = EMPTY
    private var pcmPos = 0
    private var silenceLeft = 0L

    val pendingFrames: Long get() = (pcm.size - pcmPos) + silenceLeft

    val isIdle: Boolean get() = pendingFrames == 0L

    /** Replaces whatever is pending with [pcm] followed by [silenceFrames] of silence (≤ 0 means none). */
    fun start(pcm: ShortArray, silenceFrames: Int) {
        this.pcm = pcm
        pcmPos = 0 // every new buffer starts at its own offset 0 (the -2 bug reused the previous one's)
        silenceLeft = silenceFrames.coerceAtLeast(0).toLong()
    }

    /** Adds [frames] of silence after whatever is pending; ≤ 0 is ignored. */
    fun padTail(frames: Int) {
        if (frames > 0) silenceLeft += frames
    }

    fun clear() {
        pcm = EMPTY
        pcmPos = 0
        silenceLeft = 0
    }

    /** Writes until everything pending is in or the output takes less than offered. Returns frames written. */
    fun feed(out: Output): Int {
        var total = 0
        while (true) {
            val buf: ShortArray
            val offset: Int
            val size: Int
            val fromPcm = pcmPos < pcm.size
            when {
                fromPcm -> {
                    buf = pcm
                    offset = pcmPos
                    size = pcm.size - pcmPos
                }
                silenceLeft > 0 -> {
                    buf = zeros
                    offset = 0
                    size = minOf(silenceLeft, zeros.size.toLong()).toInt()
                }
                else -> return total
            }
            val n = out.write(buf, offset, size)
            check(n in 0..size) { "AudioTrack.write failed: $n (offset=$offset size=$size length=${buf.size})" }
            if (fromPcm) pcmPos += n else silenceLeft -= n
            total += n
            if (n < size) return total // the track is full; the sink polls the clock and comes back
        }
    }

    companion object {
        /** ~0.19 s at 44.1 kHz; silence goes out in pieces of at most this. */
        const val DEFAULT_ZERO_FRAMES: Int = 8192
        private val EMPTY = ShortArray(0)
    }
}
