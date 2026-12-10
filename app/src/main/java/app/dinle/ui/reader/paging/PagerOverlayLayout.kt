package app.dinle.ui.reader.paging

/**
 * §13.3: where the HORIZONTAL reader's overlays sit at the bottom of the page area, in dp. Overlays only: none of
 * them changes the paginated height. Pure so the stacking (indicator, scrubber, chips row) is JVM-tested.
 */
object PagerOverlayLayout {
    /** The `Page X of Y` band under the pager; the only band that is part of the layout, never of a page. */
    const val INDICATOR_DP: Int = 32

    /** The scrubber's touch height, directly above the indicator band. */
    const val SCRUBBER_DP: Int = 48

    /** Air between the scrubber and the chips row, and between two chips. */
    const val GAP_DP: Int = 8

    /** The chips row's bottom edge without the scrubber: just above the indicator, as "Return to audio" was in v1.4. */
    const val CHIPS_BOTTOM_NO_SCRUBBER_DP: Int = 40

    /**
     * The scrubber is composed only while the chrome shows (hidden means no touches and no TalkBack focus), and only
     * when there is somewhere to scrub to: a one-page chapter has no other page.
     */
    fun scrubberShown(chromeVisible: Boolean, pageCount: Int): Boolean = chromeVisible && pageCount >= 2

    /** The chips row's bottom padding: above the scrubber while it shows, else above the indicator. */
    fun chipsBottomDp(scrubberShown: Boolean): Int =
        if (scrubberShown) INDICATOR_DP + SCRUBBER_DP + GAP_DP else CHIPS_BOTTOM_NO_SCRUBBER_DP

    /** Space between the chips: only when both show, so a lone chip stays exactly centred. */
    fun chipsGapDp(backShown: Boolean, returnShown: Boolean): Int = if (backShown && returnShown) GAP_DP else 0

    /**
     * The x (px, in the scrubber's box) of the drag label centred over the thumb, kept inside the box. The material3
     * slider insets its track by half the thumb on each side, so the thumb's centre runs from
     * `sliderLeft + thumb / 2` to `sliderLeft + sliderWidth - thumb / 2`.
     */
    fun scrubberLabelX(fraction: Float, sliderLeftPx: Int, sliderWidthPx: Int, thumbPx: Int, labelWidthPx: Int, boxWidthPx: Int): Int {
        val f = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
        val centre = sliderLeftPx + thumbPx / 2f + f * (sliderWidthPx - thumbPx).coerceAtLeast(0)
        val x = (centre - labelWidthPx / 2f).toInt()
        return x.coerceIn(0, (boxWidthPx - labelWidthPx).coerceAtLeast(0))
    }
}
