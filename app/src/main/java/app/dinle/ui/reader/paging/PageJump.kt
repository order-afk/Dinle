package app.dinle.ui.reader.paging

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * §13.3: the "Back to page X" chip's state after a scrubber or "Go to page" jump. Pages are slice indices (0-based).
 * Kept pure (no Compose) so the visibility window is JVM-tested; the UI only asks [isVisible] and waits
 * [remainingMs] in a LaunchedEffect.
 */
data class PageJumpHistory(val fromPage: Int, val toPage: Int, val atMs: Long) {
    /**
     * A one-page jump is just a page turn, so it never earns a chip. A clock that went backwards (`nowMs < atMs`)
     * hides it rather than showing it for longer than [CHIP_MS].
     */
    fun isVisible(nowMs: Long): Boolean =
        abs(toPage - fromPage) >= MIN_JUMP_PAGES && nowMs >= atMs && nowMs - atMs < CHIP_MS

    /** How long the chip still shows, for the delay that hides it; 0 once it is not visible. */
    fun remainingMs(nowMs: Long): Long = if (isVisible(nowMs)) CHIP_MS - (nowMs - atMs) else 0L

    /** The page one tap on the chip returns to: the one the user jumped away from. */
    fun back(): Int = fromPage

    companion object {
        const val MIN_JUMP_PAGES: Int = 2
        const val CHIP_MS: Long = 5_000L

        /** The history for a jump [from] → [to], or null when it is too short to need a way back. */
        fun recordJump(from: Int, to: Int, nowMs: Long): PageJumpHistory? =
            if (abs(to - from) >= MIN_JUMP_PAGES) PageJumpHistory(from, to, nowMs) else null
    }
}

/**
 * The page under the scrubber's thumb: [fraction] (clamped to 0..1, NaN as 0) mapped onto 0..pageCount-1 and rounded
 * to the nearest page, so that [scrubberFraction] round-trips exactly.
 */
fun scrubberPage(fraction: Float, pageCount: Int): Int {
    if (pageCount <= 1) return 0
    val clamped = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
    return (clamped * (pageCount - 1)).roundToInt().coerceIn(0, pageCount - 1)
}

/** The thumb position for [page]: the inverse of [scrubberPage]. A single page (or none) sits at the start. */
fun scrubberFraction(page: Int, pageCount: Int): Float {
    if (pageCount <= 1) return 0f
    return page.coerceIn(0, pageCount - 1).toFloat() / (pageCount - 1)
}

/**
 * The "Go to page" field's value as a 0-based page, or null while "Go" must stay disabled. The user types 1-based
 * page numbers. Only ASCII digits pass (after trimming): `Char.isDigit` would also accept Arabic-Indic and other
 * Unicode digits, and a sign or an exponent is never a page number. Overflow is null, not a wrapped value.
 */
fun parseGoToPage(text: String, pageCount: Int): Int? {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || !trimmed.all { it in '0'..'9' }) return null
    val page = trimmed.toIntOrNull() ?: return null
    return if (page in 1..pageCount) page - 1 else null
}
