package app.dinle.playback

import app.dinle.core.model.SegmentRef

/**
 * One synthesized segment on its way to the sink. [epoch] fences restarts: the sink drops a chunk whose epoch is
 * not the current one (§3.3). [charStart] is the segment's display offset, which is what a position stores.
 */
class PcmChunk(
    val epoch: Int,
    val ref: SegmentRef,
    val charStart: Int,
    val pcm: ShortArray,
    val endsBlock: Boolean,
    val isHeading: Boolean,
)

/** §3.3: gaps come from the sink, not the model, so they stay uniform whatever the engine emits. */
object GapPolicy {
    const val SENTENCE_MS: Int = 180
    const val BLOCK_MS: Int = 450
    const val HEADING_MS: Int = 700

    fun gapMs(endsBlock: Boolean, isHeading: Boolean, pauseScale: Float): Int {
        val base = when {
            isHeading -> HEADING_MS
            endsBlock -> BLOCK_MS
            else -> SENTENCE_MS
        }
        return (base * pauseScale.coerceIn(0.5f, 2.0f)).toInt()
    }

    fun gapFrames(chunk: PcmChunk, pauseScale: Float, sampleRate: Int): Int =
        (gapMs(chunk.endsBlock, chunk.isHeading, pauseScale).toLong() * sampleRate / 1000).toInt()
}
