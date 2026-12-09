package app.dinle.importer

import android.content.ContentResolver
import app.dinle.core.model.BookId
import app.dinle.data.BookRepository
import app.dinle.data.ChapterTextCache
import app.dinle.data.PositionRepository
import app.dinle.data.db.BookDao
import app.dinle.data.db.PositionDao
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.lang.reflect.Proxy

/**
 * Audit regression: a SAF document that cannot be read (permission revoked, file gone, storage unplugged mid-copy,
 * disk full) threw out of EpubImporter into the Library's or the pending sheet's viewModelScope: an app crash, with
 * the busy flag left on. Every such failure is now a Failed result, and the temporary copy is removed.
 */
class EpubImporterFailureTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** Nothing may reach the database when the file could not even be read. */
    private inline fun <reified T> unreachable(): T = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, m, _ ->
        throw AssertionError("unexpected ${m.name}")
    } as T

    private fun importer(): Pair<EpubImporter, java.io.File> {
        val booksDir = tmp.newFolder("books")
        val books = BookRepository(unreachable<BookDao>())
        val importer = EpubImporter(
            contentResolver = object : ContentResolver(null) {},
            booksDir = booksDir,
            coversDir = tmp.newFolder("covers"),
            books = books,
            positions = PositionRepository(unreachable<PositionDao>(), kotlinx.coroutines.GlobalScope),
            cache = ChapterTextCache(books),
        )
        return importer to booksDir
    }

    /** Reads [good] bytes, then fails as an unplugged card or a dropped cloud provider does. */
    private fun breaksAfter(good: Int): InputStream = object : InputStream() {
        var served = 0
        override fun read(): Int {
            if (served >= good) throw IOException("I/O error")
            served++
            return 0x50
        }
    }

    @Test
    fun `a revoked document is a failed import, not a crash`() = runTest {
        val (importer, booksDir) = importer()
        val result = importer.importFrom { throw SecurityException("Permission Denial: opening provider") }
        assertTrue(result.toString(), result is ImportResult.Failed)
        assertEquals(emptyList<String>(), booksDir.list()!!.toList())
    }

    @Test
    fun `a read that breaks mid-copy is a failed import and leaves no temporary file`() = runTest {
        val (importer, booksDir) = importer()
        val result = importer.importFrom { breaksAfter(good = 70_000) }
        assertTrue(result.toString(), result is ImportResult.Failed)
        assertEquals(emptyList<String>(), booksDir.list()!!.toList())
    }

    @Test
    fun `a vanished document is a failed link, not a crash`() = runTest {
        val (importer, booksDir) = importer()
        val result = importer.linkPendingFrom(BookId("0123456789abcdef")) { throw FileNotFoundException("No such document") }
        assertTrue(result.toString(), result is LinkResult.Failed)
        assertEquals(emptyList<String>(), booksDir.list()!!.toList())
    }

    @Test
    fun `the failure reason never carries a path`() = runTest {
        val (importer, _) = importer()
        val result = importer.importFrom { throw FileNotFoundException("/storage/emulated/0/Download/secret.epub: open failed") }
        assertTrue(result.toString(), (result as ImportResult.Failed).reason.none { it == '/' })
    }
}
