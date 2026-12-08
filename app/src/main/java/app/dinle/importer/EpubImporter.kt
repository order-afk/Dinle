package app.dinle.importer

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.graphics.scale
import app.dinle.core.epub.BookIndexer
import app.dinle.core.epub.EpubArchive
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.ReadingPosition
import app.dinle.core.model.TEXT_PIPELINE_VERSION
import app.dinle.data.BookRepository
import app.dinle.data.ChapterTextCache
import app.dinle.data.PositionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

sealed interface ImportResult {
    data class Imported(val id: BookId) : ImportResult
    data class Duplicate(val id: BookId) : ImportResult
    data class Failed(val reason: String) : ImportResult
}

/**
 * SAF uri → app-private copy → index → Room (Phase 2 › Files). The copy is hashed while it streams, so a
 * re-import of the same bytes is detected without reading the file twice.
 */
class EpubImporter(
    private val contentResolver: ContentResolver,
    private val booksDir: File,
    private val coversDir: File,
    private val books: BookRepository,
    private val positions: PositionRepository,
    private val cache: ChapterTextCache,
) {
    suspend fun import(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        booksDir.mkdirs()
        val tmp = File(booksDir, "import-${UUID.randomUUID()}.tmp")
        try {
            val id = copyHashing(uri, tmp) ?: return@withContext ImportResult.Failed("cannot open file")
            if (books.exists(id)) return@withContext ImportResult.Duplicate(id)
            val target = File(booksDir, "${id.value}.epub")
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
            }
            val book = try {
                indexToBook(id, target, languageOverride = null)
            } catch (e: Exception) {
                target.delete()
                return@withContext ImportResult.Failed(e.message ?: e.javaClass.simpleName)
            }
            books.upsert(book, target.path, System.currentTimeMillis())
            ImportResult.Imported(id)
        } finally {
            tmp.delete()
        }
    }

    /**
     * §3.1: if the text pipeline changed since indexing, re-index and map the saved offset proportionally
     * (`old * newLen / oldLen`), snapped to the start of the segment it lands in.
     */
    suspend fun reindexIfStale(book: Book): Book = withContext(Dispatchers.IO) {
        if (book.textVersion == TEXT_PIPELINE_VERSION) return@withContext book
        val path = books.filePath(book.id) ?: return@withContext book
        val fresh = indexToBook(book.id, File(path), languageOverride = book.language)
        books.upsert(fresh, path, books.addedAt(book.id) ?: System.currentTimeMillis())
        cache.invalidate(book.id)
        positions.observe(book.id).first()?.let { old -> remap(old, book, fresh, File(path)) }?.let(positions::saveNow)
        fresh
    }

    suspend fun delete(id: BookId) = withContext(Dispatchers.IO) {
        val path = books.filePath(id)
        books.delete(id)
        cache.invalidate(id)
        path?.let { File(it).delete() }
        coverFile(id).delete()
    }

    private fun remap(old: ReadingPosition, before: Book, after: Book, file: File): ReadingPosition? {
        val chapter = after.chapters.getOrNull(old.chapterIndex) ?: return null
        val oldLen = before.chapters.getOrNull(old.chapterIndex)?.charCount ?: return null
        val mapped = if (oldLen == 0) 0 else (old.charOffset.toLong() * chapter.charCount / oldLen).toInt()
        val text = BookIndexer.chapterText(file, chapter, after.language)
        val snapped = text.segments.getOrNull(text.segmentIndexAt(mapped))?.start ?: 0
        return old.copy(charOffset = snapped)
    }

    private fun indexToBook(id: BookId, file: File, languageOverride: BookLanguage?): Book {
        val indexed = BookIndexer.index(file)
        return Book(
            id = id,
            title = indexed.title,
            author = indexed.author,
            language = languageOverride ?: indexed.language ?: BookLanguage.EN,
            chapters = indexed.chapters,
            coverPath = indexed.coverHref?.let { writeThumbnail(file, it, id) },
            textVersion = TEXT_PIPELINE_VERSION,
        )
    }

    /** Returns the BookId: first 16 hex chars of SHA-256 over the bytes (PLAN §2.2). */
    private fun copyHashing(uri: Uri, target: File): BookId? {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = contentResolver.openInputStream(uri) ?: return null
        input.use { inp ->
            target.outputStream().buffered().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                    out.write(buf, 0, n)
                }
            }
        }
        val hex = digest.digest().joinToString("") { String.format(Locale.ROOT, "%02x", it) }
        return BookId(hex.take(16))
    }

    /** Max 400 px on the long side, JPEG. Decoded with inSampleSize first so a huge cover never sits in memory. */
    private fun writeThumbnail(epub: File, coverHref: String, id: BookId): String? {
        val bytes = EpubArchive(epub).use { it.readBytes(coverHref) } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val longSide = maxOf(bounds.outWidth, bounds.outHeight)
        if (longSide <= 0) return null
        var sample = 1
        while (longSide / (sample * 2) >= THUMB_PX) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val scale = minOf(1f, THUMB_PX.toFloat() / maxOf(decoded.width, decoded.height))
        val thumb = if (scale < 1f) {
            decoded.scale((decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1))
        } else decoded
        coversDir.mkdirs()
        val out = coverFile(id)
        out.outputStream().use { thumb.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        if (thumb !== decoded) thumb.recycle()
        decoded.recycle()
        return out.path
    }

    private fun coverFile(id: BookId) = File(coversDir, "${id.value}.jpg")

    private companion object {
        const val THUMB_PX = 400
    }
}
