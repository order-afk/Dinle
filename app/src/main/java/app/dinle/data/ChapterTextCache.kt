package app.dinle.data

import app.dinle.core.epub.BookIndexer
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.ChapterText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ChapterText is derived on demand, never persisted (PLAN §2.2). Three entries cover current ± 1 chapter,
 * which is what the reader (and later the playback prefetch) touches; a large chapter is a few MB of strings.
 */
class ChapterTextCache(private val bookRepository: BookRepository, private val capacity: Int = 3) {
    private data class Key(val bookId: BookId, val chapterIndex: Int)

    private val lru = object : LinkedHashMap<Key, ChapterText>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, ChapterText>?): Boolean = size > capacity
    }

    suspend fun get(book: Book, chapterIndex: Int): ChapterText {
        val key = Key(book.id, chapterIndex)
        synchronized(lru) { lru[key] }?.let { return it }
        val text = withContext(Dispatchers.IO) {
            val path = bookRepository.filePath(book.id) ?: error("no file for book ${book.id.value}")
            BookIndexer.chapterText(File(path), book.chapters[chapterIndex], book.language)
        }
        synchronized(lru) { lru[key] = text }
        return text
    }

    /** Segments depend on the language, so an override (or delete) drops the book's entries. */
    fun invalidate(bookId: BookId) {
        synchronized(lru) { lru.keys.removeAll { it.bookId == bookId } }
    }
}
