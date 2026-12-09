package app.dinle.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.Chapter
import app.dinle.core.model.PositionSource
import app.dinle.core.model.ReadingPosition
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DaoTest {
    private lateinit var db: DinleDatabase

    private val book = Book(
        id = BookId("0123456789abcdef"),
        title = "Kuyucaklı Yusuf",
        author = "Sabahattin Ali",
        language = BookLanguage.TR,
        chapters = listOf(
            Chapter(0, "OEBPS/c1.xhtml", "Bir", 100, 0),
            Chapter(1, "OEBPS/c2.xhtml", "İki", 50, 100),
        ),
        coverPath = null,
        textVersion = 1,
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DinleDatabase::class.java).build()
    }

    @After
    fun tearDown() = db.close()

    private suspend fun insertBook() =
        db.bookDao().upsertWithChapters(book.toEntity("/books/x.epub", 1L), book.chapters.map { it.toEntity(book.id) })

    @Test
    fun bookRoundTripsThroughMappers() = runTest {
        insertBook()
        assertEquals(listOf(book), db.bookDao().observeAll().first().map { it.toBook() })
        assertEquals(150, db.bookDao().get(book.id.value)!!.toBook().totalChars)
    }

    @Test
    fun reindexReplacesChapters() = runTest {
        insertBook()
        db.bookDao().upsertWithChapters(book.toEntity("/books/x.epub", 1L), listOf(book.chapters[0].toEntity(book.id)))
        assertEquals(1, db.bookDao().get(book.id.value)!!.chapters.size)
    }

    @Test
    fun positionUpsertAndCascadeDelete() = runTest {
        insertBook()
        val position = ReadingPosition(book.id, 1, 42, PositionSource.TTS, 99L)
        db.positionDao().upsert(position.toEntity())
        db.positionDao().upsert(position.copy(charOffset = 43).toEntity())
        assertEquals(43, db.positionDao().observe(book.id.value).first()!!.toPosition().charOffset)

        db.bookDao().delete(book.id.value)
        assertNull(db.positionDao().observe(book.id.value).first())
        assertNull(db.bookDao().get(book.id.value))
    }

    /** v1.3 spec §3.3: linking a pending book's EPUB changes only file-derived columns; everything keyed on the id stays. */
    @Test
    fun rehydrationKeepsTheIdAndEverythingAttachedToIt() = runTest {
        val hash = book.id.value + "1".repeat(48)
        val pending = book.toEntity(filePath = "", addedAtMillis = 5L).copy(
            title = "Kuyucaklı Yusuf (yedek)", shelfStatus = "READING", contentHash = hash, epubMissing = true,
        )
        db.bookDao().upsertWithChapters(pending, book.chapters.map { it.toEntity(book.id) })
        db.positionDao().upsert(ReadingPosition(book.id, 1, 42, PositionSource.TTS, 99L).toEntity())
        val shelf = db.shelfDao().insert(ShelfEntity(name = "Klasikler", sortOrder = 0, createdAtEpochMs = 1))
        db.shelfDao().setBookShelves(book.id.value, setOf(shelf))
        db.bookmarkDao().insert(
            BookmarkEntity(
                bookId = book.id.value, bookTitleSnapshot = book.title, chapterIndex = 1, sentenceIndex = 0, charOffset = 42,
                chapterTitleSnapshot = "İki", sentenceText = "Bir cümle.", kind = BookmarkKind.QUOTE, note = null,
                createdAtEpochMs = 1, updatedAtEpochMs = 1,
            ),
        )
        db.pronunciationRuleDao().insert(
            PronunciationRuleEntity(bookId = book.id.value, language = "tr", sourceText = "Yusuf", replacementText = "Yu-suf", createdAtEpochMs = 1),
        )
        // Pending rows are in the library (with their badge) and are never hashed: they have no file.
        assertEquals(1, db.bookDao().observeAll().first().size)
        assertTrue(db.bookDao().booksNeedingHash().isEmpty())
        assertEquals(true, db.bookDao().isEpubMissing(book.id.value))

        val freshChapters = listOf(Chapter(0, "OEBPS/a.xhtml", "A", 120, 0), Chapter(1, "OEBPS/b.xhtml", "B", 80, 120), Chapter(2, "OEBPS/c.xhtml", "C", 10, 200))
        db.bookDao().rehydrate(
            id = book.id.value, filePath = "/books/x.epub", coverPath = "/covers/x.jpg", textVersion = 9,
            estimatedChars = 210, contentHash = hash, chapters = freshChapters.map { it.toEntity(book.id) },
        )

        val row = db.bookDao().get(book.id.value)!!
        assertEquals(false, row.book.epubMissing)
        assertEquals("/books/x.epub", row.book.filePath)
        assertEquals("/covers/x.jpg", row.book.coverPath)
        assertEquals(9, row.book.textVersion)
        assertEquals(210L, row.book.estimatedChars)
        assertEquals(hash, row.book.contentHash)
        assertEquals("Kuyucaklı Yusuf (yedek)", row.book.title)
        assertEquals("READING", row.book.shelfStatus)
        assertEquals(5L, row.book.addedAtMillis)
        assertEquals(3, row.chapters.size)
        assertEquals(false, db.bookDao().isEpubMissing(book.id.value))
        assertEquals(book.id.value, db.bookDao().findByContentHash(hash)!!.id)

        assertEquals(42, db.positionDao().observe(book.id.value).first()!!.charOffset)
        assertEquals(listOf(BookShelfCrossRef(book.id.value, shelf)), db.shelfDao().observeMemberships().first())
        assertEquals(book.id.value, db.bookmarkDao().observeAll().first().single().bookId)
        assertEquals(book.id.value, db.pronunciationRuleDao().all().single().bookId)
    }

    @Test
    fun hashLookupAndBackfillQuery() = runTest {
        insertBook()
        assertEquals(listOf(BookFileRow(book.id.value, "/books/x.epub")), db.bookDao().booksNeedingHash())
        assertNull(db.bookDao().isEpubMissing("ffffffffffffffff"))
        val hash = book.id.value + "2".repeat(48)
        db.bookDao().setContentHash(book.id.value, hash)
        assertTrue(db.bookDao().booksNeedingHash().isEmpty())
        assertEquals(book.id.value, db.bookDao().findByContentHash(hash)!!.id)
        assertNull(db.bookDao().findByContentHash("3".repeat(64)))
    }

    @Test
    fun modelUpsertAndDelete() = runTest {
        val model = InstalledModelEntity(
            "supertonic-3", "QUALITY", "Supertonic 3", "/models/supertonic-3", "en,tr",
            1L, 44_100, 10, "OpenRAIL-M", 2L,
        )
        db.modelDao().upsert(model)
        assertEquals(listOf(model), db.modelDao().observeAll().first())
        db.modelDao().delete(model.id)
        assertTrue(db.modelDao().observeAll().first().isEmpty())
    }
}
