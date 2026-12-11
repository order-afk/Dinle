package app.dinle.ui.reader.paging

/**
 * v1.4.0 polish: the compact page scrubber's geometry, in pixels, shared by drawing, touch and the drag bubble. The 2 dp
 * track and the 10 dp thumb are drawn in one canvas on one centre line, [centreY], so they cannot drift apart the way
 * two separately measured and placed slider slots could. Pure so the alignment is JVM-tested.
 *
 * The thumb never leaves the box: its centre travels from `thumb / 2` to `width - thumb / 2`, which is also where the
 * track's ends are and what [PagerOverlayLayout.scrubberLabelX] assumes for the bubble. Right-to-left layouts mirror.
 */
object ScrubberGeometry {

    /** The one vertical centre line of the track and the thumb in a box [heightPx] tall. */
    fun centreY(heightPx: Float): Float = heightPx / 2f

    /** The track's start and end x (both ends inset by half a thumb), left to right in both layout directions. */
    fun trackSpan(widthPx: Float, thumbPx: Float): Pair<Float, Float> {
        val inset = (thumbPx / 2f).coerceAtMost(widthPx / 2f)
        return inset to widthPx - inset
    }

    /** The thumb's centre x for [fraction] of the way through the chapter. */
    fun thumbCentreX(fraction: Float, widthPx: Float, thumbPx: Float, rtl: Boolean): Float {
        val f = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)
        val (start, end) = trackSpan(widthPx, thumbPx)
        val x = start + f * (end - start)
        return if (rtl) widthPx - x else x
    }

    /** The read part of the track, from the chapter's start to the thumb, as left-to-right x. */
    fun activeSpan(fraction: Float, widthPx: Float, thumbPx: Float, rtl: Boolean): Pair<Float, Float> {
        val (start, end) = trackSpan(widthPx, thumbPx)
        val thumb = thumbCentreX(fraction, widthPx, thumbPx, rtl)
        return if (rtl) thumb to end else start to thumb
    }

    /** The fraction under a touch at [x]: the inverse of [thumbCentreX], clamped to the track. */
    fun fractionAt(x: Float, widthPx: Float, thumbPx: Float, rtl: Boolean): Float {
        val (start, end) = trackSpan(widthPx, thumbPx)
        if (end <= start) return 0f
        val local = if (rtl) widthPx - x else x
        return ((local - start) / (end - start)).coerceIn(0f, 1f)
    }
}
