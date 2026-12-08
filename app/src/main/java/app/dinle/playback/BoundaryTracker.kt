package app.dinle.playback

import app.dinle.core.model.SegmentRef

/**
 * §3.1 audible-time truth: remembers at which output frame each segment starts and reports a segment once the
 * played-frame count reaches it. Pure, so the sink's timing logic is unit-tested without an AudioTrack.
 */
class BoundaryTracker {
    data class Boundary(val startFrame: Long, val epoch: Int, val ref: SegmentRef, val charStart: Int)

    private val pending = ArrayDeque<Boundary>()

    fun add(boundary: Boundary) {
        pending.addLast(boundary)
    }

    fun clear() = pending.clear()

    /** Removes and returns, in order, every boundary whose first frame is at or before [playedFrames]. */
    fun reached(playedFrames: Long): List<Boundary> {
        if (pending.isEmpty() || pending.first().startFrame > playedFrames) return emptyList()
        val out = ArrayList<Boundary>(2)
        while (pending.isNotEmpty() && pending.first().startFrame <= playedFrames) out += pending.removeFirst()
        return out
    }

    companion object {
        /**
         * Frames heard so far, relative to [baseFrame] (the head position right after the last flush).
         * A fresh `AudioTrack.getTimestamp` (taken after the flush) is extrapolated to [nowNanos] while playing; it
         * includes output latency, Bluetooth included. Without one, the head position stands in. The result never
         * exceeds the head, which keeps a stale or differently based timestamp from running ahead.
         */
        fun playedFrames(
            headFrames: Long,
            baseFrame: Long,
            timestampFrame: Long?,
            timestampNanos: Long?,
            flushNanos: Long,
            nowNanos: Long,
            sampleRate: Int,
            playing: Boolean,
        ): Long {
            val fresh = timestampFrame != null && timestampNanos != null && timestampNanos >= flushNanos && timestampFrame >= baseFrame
            val absolute = if (fresh) {
                val extra = if (playing) (nowNanos - timestampNanos!!).coerceAtLeast(0) * sampleRate / 1_000_000_000L else 0L
                (timestampFrame!! + extra).coerceAtMost(headFrames)
            } else {
                headFrames
            }
            return (absolute - baseFrame).coerceAtLeast(0)
        }
    }
}
