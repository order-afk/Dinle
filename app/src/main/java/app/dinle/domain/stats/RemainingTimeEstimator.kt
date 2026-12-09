package app.dinle.domain.stats

import kotlin.math.ceil

/** Minutes left at the current speed. [chapterMinutes] is null when the chapter's remaining length is unknown. */
data class RemainingTime(val chapterMinutes: Int?, val bookMinutes: Int)

/** Speed-adjusted listening time left (v1.1 spec §3.5). Pure; the UI formats the minutes. */
object RemainingTimeEstimator {
    /** Natural TTS pace at 1.0×: about 150 words a minute at ~6 characters a word (spaces included). */
    const val CHARS_PER_MINUTE_AT_1X: Double = 900.0
    const val MIN_SPEED: Float = 0.5f
    const val MAX_SPEED: Float = 2.5f

    /** Whole minutes, rounded up so "1 min" shows until the very end; 0 only when nothing is left. */
    fun minutes(remainingChars: Long, speed: Float): Int {
        if (remainingChars <= 0L) return 0
        val s = speed.coerceIn(MIN_SPEED, MAX_SPEED)
        return ceil(remainingChars / (CHARS_PER_MINUTE_AT_1X * s)).toInt()
    }

    /**
     * [estimatedChars]: the whole book's length; 0 means unknown, so there is nothing to estimate (null).
     * [charsRead]: characters before the current position. [chapterCharsLeft]: from the position to the chapter's end.
     */
    fun estimate(estimatedChars: Long, charsRead: Long, chapterCharsLeft: Long?, speed: Float): RemainingTime? {
        if (estimatedChars <= 0L) return null
        val bookLeft = (estimatedChars - charsRead.coerceAtLeast(0L)).coerceAtLeast(0L)
        val chapterLeft = chapterCharsLeft?.coerceIn(0L, bookLeft)
        return RemainingTime(chapterLeft?.let { minutes(it, speed) }, minutes(bookLeft, speed))
    }
}
