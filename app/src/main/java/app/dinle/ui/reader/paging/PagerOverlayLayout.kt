package app.dinle.ui.reader.paging

/**
 * §14.3: where the HORIZONTAL reader's bottom band and overlays sit at the bottom of the page area, in dp. The band is
 * part of the layout (it reduces the paginated height once, never on a chrome toggle); everything else is an overlay
 * that never changes the paginated height. Pure so the geometry is JVM-tested.
 */
object PagerOverlayLayout {
    /** The band under the pager (§14.3: 40 dp, up from rc2's 32); part of the layout, never part of a page. */
    const val BAND_DP: Int = 40

    /**
     * The scrubber's touch height. Bottom-aligned in the band it overhangs the band upward by
     * `SCRUBBER_DP - BAND_DP` (8 dp, §14.3's limit), which stays inside [GAP_DP], so it never reaches the chips row.
     */
    const val SCRUBBER_DP: Int = 48

    /** Air between the band and the chips row above it. */
    const val GAP_DP: Int = 8

    /**
     * The chips row's ("Return to audio") bottom edge: centred [GAP_DP] above the band, the same in both chrome states
     * (rc2's 88 / 40 dp stacking over the scrubber is gone).
     */
    const val CHIPS_BOTTOM_DP: Int = BAND_DP + GAP_DP

    /**
     * The scrubber is composed only while the chrome shows (hidden means no touches and no TalkBack focus), and only
     * when there is somewhere to scrub to: a one-page chapter has no other page.
     */
    fun scrubberShown(chromeVisible: Boolean, pageCount: Int): Boolean = chromeVisible && pageCount >= 2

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
