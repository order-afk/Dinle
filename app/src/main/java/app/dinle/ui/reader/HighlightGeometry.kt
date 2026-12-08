package app.dinle.ui.reader

import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.max
import kotlin.math.min

/** What highlightRects needs from a text layout; TextLayoutResult in the app, a fake in tests. LTR only (EN/TR). */
interface LineGeometry {
    fun lineForOffset(offset: Int): Int
    fun lineStart(line: Int): Int
    fun lineVisibleEnd(line: Int): Int   // exclusive; trailing whitespace excluded
    fun lineTop(line: Int): Float
    fun lineBottom(line: Int): Float
    fun lineRight(line: Int): Float
    fun x(offset: Int): Float            // caret x before [offset]
}

data class HighlightRect(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * One rect per line that [range] (inclusive) touches, clipped to the line's visible text, widened by [padX] on
 * each side and inset by [insetY] top and bottom. A line where the clipped span is empty gets no rect.
 */
fun highlightRects(range: IntRange, g: LineGeometry, padX: Float, insetY: Float): List<HighlightRect> {
    if (range.isEmpty() || range.first < 0) return emptyList()
    val firstLine = g.lineForOffset(range.first)
    val lastLine = g.lineForOffset(range.last)
    val rects = ArrayList<HighlightRect>(lastLine - firstLine + 1)
    for (l in firstLine..lastLine) {
        val visibleEnd = g.lineVisibleEnd(l)
        val s = max(range.first, g.lineStart(l))
        val e = min(range.last + 1, visibleEnd)
        if (e <= s) continue
        val right = if (e == visibleEnd) g.lineRight(l) else g.x(e)
        rects += HighlightRect(g.x(s) - padX, g.lineTop(l) + insetY, right + padX, g.lineBottom(l) - insetY)
    }
    return rects
}

/** The app's [LineGeometry]: a block Text's layout. */
class TextLayoutGeometry(private val result: TextLayoutResult) : LineGeometry {
    override fun lineForOffset(offset: Int): Int = result.getLineForOffset(offset)
    override fun lineStart(line: Int): Int = result.getLineStart(line)
    override fun lineVisibleEnd(line: Int): Int = result.getLineEnd(line, visibleEnd = true)
    override fun lineTop(line: Int): Float = result.getLineTop(line)
    override fun lineBottom(line: Int): Float = result.getLineBottom(line)
    override fun lineRight(line: Int): Float = result.getLineRight(line)
    override fun x(offset: Int): Float = result.getHorizontalPosition(offset, usePrimaryDirection = true)
}
