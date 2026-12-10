package app.dinle.ui.reader.paging

import app.dinle.core.model.BlockKind

/**
 * Line geometry of one measured string, in px from the top of its text. Compose `TextLayoutResult` in the app, a
 * fixed-grid fake in tests (the same split as `LineGeometry` in HighlightGeometry.kt).
 */
interface MeasuredText {
    /** At least 1 for any string the measurer lays out, the empty string included. */
    val lineCount: Int

    /** Height of the laid-out text, as the `Text` composable would occupy it (≥ the last line's bottom). */
    val height: Float

    /** Offset into the measured string where [line] starts; 0 for line 0, strictly increasing. */
    fun lineStart(line: Int): Int

    /** Bottom of [line], non-decreasing with the line index. */
    fun lineBottom(line: Int): Float
}

/** Measures a string as a block of [kind] would draw it, wrapped at [maxWidthPx]. */
interface BlockMeasurer {
    fun measure(text: String, kind: BlockKind, maxWidthPx: Int): MeasuredText
}
