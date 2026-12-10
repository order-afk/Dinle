package app.dinle.ui.reader.paging

import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import app.dinle.core.model.BlockKind
import app.dinle.ui.reader.readerBlockStyle

/**
 * The app's [BlockMeasurer]: Compose [TextMeasurer] with the exact per-kind style `ReaderBlock` draws with
 * ([readerBlockStyle]), so a measured page is the drawn page. `TextMeasurer` is not thread-safe: give each
 * pagination pass its own instance or confine it to one thread. The layout cache is skipped because pagination
 * measures many one-off substrings that would only evict the composition's own entries.
 */
class TextMeasurerBlockMeasurer(
    private val textMeasurer: TextMeasurer,
    bookStyle: TextStyle,
    private val density: Density,
) : BlockMeasurer {
    private val styles: Map<BlockKind, TextStyle> = BlockKind.entries.associateWith { readerBlockStyle(it, bookStyle) }

    override fun measure(text: String, kind: BlockKind, maxWidthPx: Int): MeasuredText {
        val result = textMeasurer.measure(
            text = text,
            style = styles.getValue(kind),
            constraints = Constraints(maxWidth = maxWidthPx.coerceAtLeast(1)),
            density = density,
            skipCache = true,
        )
        return LayoutMeasuredText(result)
    }
}

private class LayoutMeasuredText(private val result: TextLayoutResult) : MeasuredText {
    override val lineCount: Int get() = result.lineCount

    // The block's Text occupies its integer layout height, which is what the page column stacks.
    override val height: Float get() = result.size.height.toFloat()

    override fun lineStart(line: Int): Int = result.getLineStart(line)

    override fun lineBottom(line: Int): Float = result.getLineBottom(line)
}
