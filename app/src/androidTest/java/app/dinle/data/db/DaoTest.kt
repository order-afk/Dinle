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
