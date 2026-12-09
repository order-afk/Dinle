package app.dinle.domain.library

/**
 * What the library and Now cards show as a book's progress. A FINISHED book reads 100% even when its saved
 * position stops short (a book counts as finished at 90% of its last chapter, or when marked so by hand).
 * Only the display changes: the saved position stays, so a book moved back to READING shows its real progress.
 */
object BookProgress {
    const val COMPLETE_PERCENT: Int = 100

    /** [rawPercent] is the saved position's share of the book, 0..100. */
    fun displayPercent(rawPercent: Int, status: ShelfStatus): Int =
        if (status == ShelfStatus.FINISHED) COMPLETE_PERCENT else rawPercent.coerceIn(0, COMPLETE_PERCENT)

    /** A progress bar's fill, 0f..1f, for a percent from [displayPercent]. */
    fun fraction(percent: Int): Float = percent.coerceIn(0, COMPLETE_PERCENT) / COMPLETE_PERCENT.toFloat()
}
