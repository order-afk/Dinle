package app.dinle.ui.reader

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import app.dinle.core.model.BlockKind

/**
 * The text style of one block kind, derived from the book style. Shared by [ReaderBlock] (drawing) and the
 * paginator's measurer (spec §3.2), so a page is measured with exactly the style it is drawn with.
 */
fun readerBlockStyle(kind: BlockKind, bookStyle: TextStyle): TextStyle = when (kind) {
    // Literata stops at SemiBold (spec §5.1); other families get SemiBold or their nearest bundled weight.
    BlockKind.HEADING -> bookStyle.copy(
        fontWeight = FontWeight.SemiBold,
        fontSize = bookStyle.fontSize * 1.3f,
        lineHeight = bookStyle.lineHeight * 1.3f,
    )
    BlockKind.QUOTE -> bookStyle.copy(fontStyle = FontStyle.Italic)
    BlockKind.PREFORMATTED -> bookStyle.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = bookStyle.fontSize * 0.9f,
        lineHeight = bookStyle.lineHeight * 0.9f,
        hyphens = Hyphens.None,
    )
    BlockKind.PARAGRAPH, BlockKind.LIST_ITEM -> bookStyle
}
