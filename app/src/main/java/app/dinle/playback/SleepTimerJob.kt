package app.dinle.playback

import app.dinle.core.model.SegmentRef
import app.dinle.core.tts.SleepTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Phase 5 sleep timer, owned by the playback actor.
 * - [SleepTimer.Minutes]: counts down on the clock, fades the output over the last [FADE_MS], then [onExpired].
 * - [SleepTimer.EndOfChapter]: the producer asks [stopsBefore] for every segment and stops at the first one of a
 *   later chapter; the actor pauses once that chapter's audio has drained. No fade there: a chapter already ends
 *   on a long natural pause, and fading its last sentence would swallow words.
 */
class SleepTimerJob(
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val setVolume: (Float) -> Unit,
    private val onExpired: () -> Unit,
) {
    private var job: Job? = null

    /** Read by the producer between segments. */
    @Volatile
    private var chapterLimit: Int? = null

    var timer: SleepTimer? = null
        private set

    /** When a [SleepTimer.Minutes] timer ends, for PlaybackState.sleepAtMillis; null otherwise. */
    var endsAtMillis: Long? = null
        private set

    fun set(value: SleepTimer?, current: SegmentRef?) {
        cancel()
        timer = value
        when (value) {
            null -> Unit
            is SleepTimer.Minutes -> {
                val total = value.minutes.coerceAtLeast(0) * 60_000L
                endsAtMillis = clock() + total
                job = scope.launch {
                    delay((total - FADE_MS).coerceAtLeast(0))
                    val steps = (FADE_MS / FADE_STEP_MS).toInt()
                    for (i in 1..steps) {
                        setVolume(1f - i.toFloat() / steps)
                        delay(FADE_STEP_MS)
                    }
                    expire()
                }
            }
            SleepTimer.EndOfChapter -> chapterLimit = current?.chapterIndex ?: 0
        }
    }

    /** A restart at [ref] (skip, play-from): a chapter timer follows the listener forward, never backward. */
    fun retarget(ref: SegmentRef) {
        val limit = chapterLimit ?: return
        if (ref.chapterIndex > limit) chapterLimit = ref.chapterIndex
    }

    /** True if the producer must not queue [ref]: the chapter the timer ends with is over. */
    fun stopsBefore(ref: SegmentRef): Boolean = chapterLimit?.let { ref.chapterIndex > it } ?: false

    /** The chapter timer's audio has all been heard. */
    fun chapterEnded() {
        if (timer == SleepTimer.EndOfChapter) expire()
    }

    fun cancel() {
        job?.cancel()
        job = null
        timer = null
        endsAtMillis = null
        chapterLimit = null
        setVolume(1f)
    }

    private fun expire() {
        job = null
        onExpired()
    }

    companion object {
        const val FADE_MS: Long = 5_000
        private const val FADE_STEP_MS: Long = 100
    }
}
