package app.dinle.data

import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.Chapter
import app.dinle.data.db.BookDao
import app.dinle.data.db.BookEntity
import app.dinle.data.db.BookWithChapters
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.Proxy
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * §13.4: `read` serves a search without disturbing the reader's LRU. Every load asks the DAO for the book's file, so
 * the DAO call count tells a cache hit (no call) from a load (one call).
 */
class ChapterTextCacheTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private var loads = 0

    private fun epub(chapters: Int): File {
        val file = tmp.newFile("book.epub")
        ZipOutputStream(file.outputStream()).use { zip ->
            repeat(chapters) { i ->
                zip.putNextEntry(ZipEntry("c$i.xhtml"))
                val xhtml = """<?xml version="1.0" encoding="utf-8"?>
<html xmlns="http://www.w3.org/1999/xhtml"><head><title>c$i</title></head>
<body><p>Chapter $i has one sentence.</p></body></html>"""
                zip.write(xhtml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return file
    }

    /** A DAO whose only answer is the book row; anything else would mean the cache touched more than it should. */
    private fun dao(file: File): BookDao = Proxy.newProxyInstance(BookDao::class.java.classLoader, arrayOf(BookDao::class.java)) { _, m, _ ->
        if (m.name != "get") throw AssertionError("unexpected ${m.name}")
        loads++
        BookWithChapters(
            book = BookEntity(
                id = "book",
                title = "Book",
                author = null,
                languageTag = "en",
                coverPath = null,
                textVersion = 1,
                filePath = file.absolutePath,
                addedAtMillis = 0L,
            ),
            chapters = emptyList(),
        )
    } as BookDao

    private fun setUp(capacity: Int, chapters: Int = 4): Pair<ChapterTextCache, Book> {
        val book = Book(
            id = BookId("book"),
            title = "Book",
            author = null,
            language = BookLanguage.EN,
            chapters = List(chapters) { Chapter(it, "c$it.xhtml", "Chapter $it", 0, 0) },
            coverPath = null,
            textVersion = 1,
        )
        return ChapterTextCache(BookRepository(dao(epub(chapters))), capacity) to book
    }

    @Test
    fun aMissLoadsTheChapterButDoesNotCacheIt() = runTest {
        val (cache, book) = setUp(capacity = 3)
        val text = cache.read(book, 2)
        assertTrue(text.text, text.text.contains("Chapter 2 has one sentence."))
        assertEquals(1, loads)
        cache.get(book, 2)
        assertEquals("get still had to load: read cached nothing", 2, loads)
    }

    @Test
    fun aHitReturnsTheCachedChapterWithoutLoading() = runTest {
        val (cache, book) = setUp(capacity = 3)
        val cached = cache.get(book, 1)
        assertSame(cached, cache.read(book, 1))
        assertEquals(1, loads)
    }

    @Test
    fun readingOtherChaptersEvictsNothing() = runTest {
        val (cache, book) = setUp(capacity = 2)
        cache.get(book, 0)
        cache.get(book, 1)
        cache.read(book, 2)
        cache.read(book, 3)
        assertEquals(4, loads)
        cache.get(book, 0)
        cache.get(book, 1)
        assertEquals("both chapters being read are still cached", 4, loads)
    }

    @Test
    fun aHitDoesNotCountAsARecentUse() = runTest {
        val (cache, book) = setUp(capacity = 2)
        cache.get(book, 0)
        cache.get(book, 1) // 0 is now the eldest
        cache.read(book, 0) // must not make 0 the most recent
        cache.get(book, 2) // so this evicts 0, not 1
        assertEquals(3, loads)
        cache.get(book, 1)
        assertEquals("1 survived the eviction", 3, loads)
        cache.get(book, 0)
        assertEquals("0 was evicted", 4, loads)
    }
}
