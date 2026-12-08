package app.dinle.ui.common

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.dinle.core.model.Book
import app.dinle.ui.theme.CoverShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The book's own cover when it decodes, otherwise a cloth one. Decorative: callers size it and carry the text. */
@Composable
fun BookCover(book: Book, modifier: Modifier = Modifier) {
    val path = book.coverPath
    val bitmap by produceState<ImageBitmap?>(null, path) {
        value = path?.let { withContext(Dispatchers.IO) { BitmapFactory.decodeFile(it)?.asImageBitmap() } }
    }
    Box(modifier.clip(CoverShape)) {
        val image = bitmap
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        } else {
            GeneratedCover(book.title, book.author.orEmpty(), book.language, Modifier.matchParentSize())
        }
        // A hairline edge on both kinds, drawn on top, so a pale cover still has a border on Paper.
        Box(Modifier.matchParentSize().border(1.dp, MaterialTheme.colorScheme.outlineVariant, CoverShape))
    }
}
