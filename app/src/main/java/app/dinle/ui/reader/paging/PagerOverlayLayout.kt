package app.dinle.ui.reader.paging

/**
 * §14.3: where the HORIZONTAL reader's bottom band, its compact page row and the chips sit at the bottom of the page
 * area, in dp. The band is part of the layout (it reduces the paginated height once, never on a chrome toggle); the
 * row and the chips are overlays that never change the paginated height. Pure so the geometry is JVM-tested.
 */
object PagerOverlayLayout {
    /** The band under the pager (§14.3: 40 dp, up from rc2's 32); part of the layout, never part of a page. */
    const val BAND_DP: Int = 40

    /**
     * The compact row's touch height (the scrubber's, the `‹ X` link's and the counter's 48 dp targets). The row is
     * bottom-aligned in the band, so it overhangs the band upward by [ROW_OVERHANG_DP] and never reaches into the
     * audio bar below. The passive counter of the hidden chrome sits in the same slot, so it never moves on a toggle.
     */
    const val ROW_TOUCH_DP: Int = 48

    /** How far the row's touch height reaches above the band: §14.3 allows at most 8 dp. */
    const val ROW_OVERHANG_DP: Int = ROW_TOUCH_DP - BAND_DP

    /** Air between the band and the chips row above it. */
    const val GAP_DP: Int = 8

    /**
     * The chips row's ("Return to audio") bottom edge: centred [GAP_DP] above the band, the same in both chrome states
     * (rc2's 88 / 40 dp stacking over the scrubber is gone). The row's overhang ends exactly here, so the two never
     * overlap.
     */
    const val CHIPS_BOTTOM_DP: Int = BAND_DP + GAP_DP

    /**
     * The scrubber is composed only while the chrome shows (hidden means no touches and no TalkBack focus), and only
     * when there is somewhere to scrub to: a one-page chapter has no other page.
     */
    fun scrubberShown(chromeVisible: Boolean, pageCount: Int): Boolean = chromeVisible && pageCount >= 2

    /**
     * The x (px) of the drag bubble centred over the thumb, kept inside `0..boxWidthPx` (the caller passes the
     * window, so the bubble stays on screen). The material3 slider insets its track by half the thumb on each side,
     * so the thumb's centre runs from `sliderLeft + thumb / 2` to `sliderLeft + sliderWidth - thumb / 2`.
     */
    fun scrubberLabelX(fraction: Float, sliderLeftPx: Int, sliderWidthPx: Int, thumbPx: Int, labelWidthPx: Int, boxWidthPx: Int): Int {
        val f = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
        val centre = sliderLeftPx + thumbPx / 2f + f * (sliderWidthPx - thumbPx).coerceAtLeast(0)
        val x = (centre - labelWidthPx / 2f).toInt()
        return x.coerceIn(0, (boxWidthPx - labelWidthPx).coerceAtLeast(0))
    }
}
