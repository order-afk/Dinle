package app.dinle.ui.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import app.dinle.R
import app.dinle.core.model.Book
import app.dinle.playback.CoverArtwork

/**
 * v1.4.0 polish: a leading textless spine item drawn as the book's front cover, in both modes. No "Chapter 1 of N",
 * no chapter title, no "This chapter has no text.": only the picture, fitted with margins on the reader theme's own
 * surface. TalkBack reads "Cover" / "Kapak".
 */
@Composable
internal fun CoverImage(vm: ReaderViewModel, modifier: Modifier = Modifier) {
    // Decoded once per reader (the ViewModel caches it), off the main thread; nothing is drawn until it is ready.
    val image by produceState<ImageBitmap?>(null, vm) { value = vm.coverImage() }
    val description = stringResource(R.string.reader_cover)
    Box(modifier.semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        image?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
    }
}

/** HORIZONTAL: the cover filling its page, with page-like margins. */
@Composable
internal fun CoverPageContent(vm: ReaderViewModel) {
    CoverImage(
        vm,
        Modifier
            .widthIn(max = PAGE_MAX_WIDTH)
            .fillMaxSize()
            .padding(horizontal = PAGE_SIDE_PADDING, vertical = 32.dp),
    )
}

/**
 * VERTICAL: the cover, then the existing "Next chapter" card to the first real chapter. No "Previous chapter": the
 * cover is where the book starts. The list's restore has nothing to place here, so it is marked done at once.
 */
@Composable
internal fun CoverScroll(book: Book, next: Int?, vm: ReaderViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.restoreDone() }
    val shaping = rememberReaderTextShaping(book.language)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val viewport = maxHeight
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // About one screen tall, so the next-chapter card peeks below the cover.
            CoverImage(vm, Modifier.fillMaxWidth().heightIn(min = 240.dp, max = viewport * 0.8f).padding(top = 32.dp))
            val chapter = next?.let { book.chapters.getOrNull(it) }
            if (chapter != null) {
                NextChapterCard(chapter.title, ReadableChapters.displayNumber(book.chapters, chapter.index), shaping, onOpen = { vm.openChapter(chapter.index) })
            } else {
                TheEnd(onBack)
            }
        }
    }
}

/** Decoding a cover picture for full-page display: downsampled so a huge scan never sits in memory. Blocking. */
internal object CoverDecoder {
    /** The longest edge the reader keeps: sharp on a tablet, a few megabytes at most. */
    const val MAX_EDGE_PX: Int = 1600

    /** Whether [bytes] are a picture this device can decode, from the header alone. */
    fun decodable(bytes: ByteArray): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    fun decode(bytes: ByteArray, maxEdge: Int = MAX_EDGE_PX): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = CoverArtwork.sampleSize(bounds.outWidth, bounds.outHeight, maxEdge) }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val (w, h) = fittedSize(decoded.width, decoded.height, maxEdge)
        val bitmap: Bitmap = if (w != decoded.width || h != decoded.height) decoded.scale(w, h).also { decoded.recycle() } else decoded
        return bitmap.asImageBitmap()
    }

    /** [width] × [height] scaled down (never up) so the longer edge is at most [maxEdge], keeping the aspect ratio. */
    fun fittedSize(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
        val long = maxOf(width, height)
        if (long <= maxEdge || long <= 0) return width to height
        val scale = maxEdge.toFloat() / long
        return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
    }
}
