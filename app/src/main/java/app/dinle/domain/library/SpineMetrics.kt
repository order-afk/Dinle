package app.dinle.domain.library

import kotlin.math.ln

/** A spine's drawn size. [widthDp] is the visible spine; the touch target around it is at least [SpineMetrics.MIN_TOUCH_DP]. */
data class SpineSize(val widthDp: Float, val heightFactor: Float)

/** Pure mapping from a book to its spine (v1.1 spec §3.5). Same inputs, same spine, on every launch and release. */
object SpineMetrics {
    const val MIN_WIDTH_DP: Float = 36f
    const val MAX_WIDTH_DP: Float = 64f
    const val MIN_TOUCH_DP: Float = 48f
    const val MIN_HEIGHT_FACTOR: Float = 0.84f
    const val MAX_HEIGHT_FACTOR: Float = 1.0f

    /** A short story (~20k chars) gets the thinnest spine, a doorstop (~2M chars) the thickest; log scale between. */
    private const val THIN_CHARS: Double = 20_000.0
    private const val THICK_CHARS: Double = 2_000_000.0

    fun of(bookId: String, estimatedChars: Long, title: String): SpineSize {
        val hash = stableHash(bookId + "\u001F" + title)
        val width = if (estimatedChars <= 0L) {
            // Unknown length: a middling spine, varied a little per book so a shelf of new imports is not uniform.
            MIN_WIDTH_DP + 8f + (hash % 9)
        } else {
            val t = ((ln(estimatedChars.toDouble()) - ln(THIN_CHARS)) / (ln(THICK_CHARS) - ln(THIN_CHARS))).coerceIn(0.0, 1.0)
            MIN_WIDTH_DP + (MAX_WIDTH_DP - MIN_WIDTH_DP) * t.toFloat()
        }
        val heightStep = (hash / 9) % 17 // 0..16
        val height = MIN_HEIGHT_FACTOR + (MAX_HEIGHT_FACTOR - MIN_HEIGHT_FACTOR) * heightStep / 16f
        return SpineSize(width.coerceIn(MIN_WIDTH_DP, MAX_WIDTH_DP), height.coerceIn(MIN_HEIGHT_FACTOR, MAX_HEIGHT_FACTOR))
    }

    /** String.hashCode is specified by the JLS, so this never changes between runs or releases. Non-negative. */
    private fun stableHash(key: String): Int = key.hashCode() and Int.MAX_VALUE
}
