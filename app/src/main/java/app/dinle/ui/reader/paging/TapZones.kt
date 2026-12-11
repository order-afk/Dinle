package app.dinle.ui.reader.paging

/** What a single tap on a HORIZONTAL page does, by where it lands (spec §3.1). */
enum class TapZone { PREVIOUS_PAGE, TOGGLE_CHROME, NEXT_PAGE }

/** The left quarter of the page width turns back. */
private const val PREVIOUS_ZONE_END = 0.25f

/** The right quarter turns forward. */
private const val NEXT_ZONE_START = 0.75f

/**
 * The zone of a tap at [x] px on a page [width] px wide: left 25 % turns back, right 25 % turns forward, and the
 * middle 50 % (both boundaries included) toggles the reader chrome. A degenerate width toggles, never turns a page.
 * Left-to-right only: Dinle's books are English and Turkish.
 */
fun tapZone(x: Float, width: Float): TapZone {
    if (width <= 0f || x.isNaN()) return TapZone.TOGGLE_CHROME
    val fraction = x / width
    return when {
        fraction < PREVIOUS_ZONE_END -> TapZone.PREVIOUS_PAGE
        fraction > NEXT_ZONE_START -> TapZone.NEXT_PAGE
        else -> TapZone.TOGGLE_CHROME
    }
}
