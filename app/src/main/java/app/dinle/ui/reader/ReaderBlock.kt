package app.dinle.ui.reader

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.dinle.core.model.BlockKind

/** Ranges inside one block, in block-local offsets: the audible segment, the paused one, and the tap anchor. */
data class BlockMarks(val playing: IntRange? = null, val spoken: IntRange? = null, val selected: IntRange? = null) {
    companion object {
        val NONE: BlockMarks = BlockMarks()
    }
}

/**
 * One block of chapter text. Its `Text` starts at the item's top edge (no vertical padding), so a
 * LazyList scroll offset into the item equals a y coordinate in [onLayout]'s TextLayoutResult.
 */
@Composable
fun ReaderBlock(
    text: String,
    kind: BlockKind,
    marks: BlockMarks,
    baseStyle: TextStyle,
    onLayout: (TextLayoutResult) -> Unit,
    onTap: (localOffset: Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val playingStyle = SpanStyle(background = colors.primaryContainer)
    // Paused: a dim underline, so the eye finds the spoken sentence without it shouting while reading (§3.1).
    val spokenStyle = SpanStyle(textDecoration = TextDecoration.Underline, color = colors.onSurface.copy(alpha = 0.75f))
    val selectedStyle = SpanStyle(background = colors.tertiaryContainer)
    val annotated = remember(text, marks, colors) {
        buildAnnotatedString {
            append(text)
            marks.spoken?.let { addStyle(spokenStyle, it.first, it.last + 1) }
            marks.playing?.let { addStyle(playingStyle, it.first, it.last + 1) }
            marks.selected?.let { addStyle(selectedStyle, it.first, it.last + 1) }
        }
    }
    val style = remember(kind, baseStyle) {
        when (kind) {
            BlockKind.HEADING -> baseStyle.copy(fontWeight = FontWeight.Bold, fontSize = baseStyle.fontSize * 1.25f)
            BlockKind.QUOTE -> baseStyle.copy(fontStyle = FontStyle.Italic)
            BlockKind.PREFORMATTED -> baseStyle.copy(fontFamily = FontFamily.Monospace)
            BlockKind.PARAGRAPH, BlockKind.LIST_ITEM -> baseStyle
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val textModifier = Modifier
        .fillMaxWidth()
        .pointerInput(text) { detectTapGestures { pos -> layout?.let { onTap(it.getOffsetForPosition(pos)) } } }

    // Indents go on the start side only: a bullet in its own Text keeps display offsets untouched.
    Row(Modifier.fillMaxWidth().padding(start = if (kind == BlockKind.QUOTE) 24.dp else 0.dp)) {
        if (kind == BlockKind.LIST_ITEM) Text("•  ", style = style)
        Text(
            annotated,
            style = style,
            modifier = textModifier,
            onTextLayout = {
                layout = it
                onLayout(it)
            },
        )
    }
}
