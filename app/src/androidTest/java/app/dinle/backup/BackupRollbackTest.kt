package app.dinle.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dinle.core.backup.BackupData
import app.dinle.core.backup.Sha256
import app.dinle.data.db.BookEntity
import app.dinle.data.db.BookShelfCrossRef
import app.dinle.data.db.BookmarkEntity
import app.dinle.data.db.BookmarkKind
import app.dinle.data.db.ChapterEntity
import app.dinle.data.db.DinleDatabase
import app.dinle.data.db.PositionEntity
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.data.db.ReadingSessionEntity
import app.dinle.data.db.ShelfEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec §9.2: the restore merge runs in one Room transaction. NEEDS-DEVICE:
 * `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=app.dinle.backup.BackupRollbackTest`
 */
@RunWith(AndroidJUnit4::class)
class BackupRollbackTest {
    private lateinit var db: DinleDatabase

    private val hashA = Sha256.hex("book-a")
    private val hashB = Sha256.hex("book-b")
    private val idA = hashA.take(16)
    private val idB = hashB.take(16)

    private fun book(hash: String, addedAt: Long, status: String) = BookEntity(
        id = hash.take(16), title = "Kuyucaklı Yusuf", author = "Sabahattin Ali", languageTag = "tr", coverPath = null,
        textVersion = 3, filePath = "/books/${hash.take(16)}.epub", addedAtMillis = addedAt, estimatedChars = 150,
        shelfStatus = status, contentHash = hash,
    )

    private fun chapters(id: String) = listOf(ChapterEntity(id, 0, "c1.xhtml", "Bir", 100, 0), ChapterEntity(id, 1, "c2.xhtml", "İki", 50, 100))

    private fun bookmark(bookId: String?, note: String, updatedAt: Long) = BookmarkEntity(
        bookId = bookId, bookTitleSnapshot = "Kuyucaklı Yusuf", chapterIndex = 1, sentenceIndex = 4, charOffset = 20,
        chapterTitleSnapshot = "İki", sentenceText = "Yusuf ırmağa baktı.", kind = BookmarkKind.QUOTE, note = note,
        createdAtEpochMs = 1_500, updatedAtEpochMs = updatedAt,
    )

    /** Another phone's library: A in a newer state, B unknown here, plus Journal rows and rules. */
    private val incoming: BackupData = BackupSnapshot.toBackupData(
        RoomRows(
            books = listOf(book(hashA, 100, "FINISHED"), book(hashB, 200, "UNREAD")),
            chapters = chapters(idA) + chapters(idB),
            positions = listOf(PositionEntity(idA, 1, 20, "TTS", 9_000)),
            shelves = listOf(ShelfEntity(1, "Klasikler", 0, 10)),
            bookShelves = listOf(BookShelfCrossRef(idA, 1), BookShelfCrossRef(idB, 1)),
            bookmarks = listOf(bookmark(idA, "yeni", 8_000).copy(id = 1), bookmark(null, "arşiv", 1_000).copy(id = 2)),
            sessions = listOf(ReadingSessionEntity(1, idA, "2026-12-09", 3_000, 300, "LISTEN", "tr")),
            rules = listOf(
                PronunciationRuleEntity(1, null, "tr", "Dr.", "Doktor", createdAtEpochMs = 8_000),
                PronunciationRuleEntity(2, idB, "tr", "Bey", "Beğ", createdAtEpochMs = 4_000),
            ),
        ),
        preferences = null,
    ).data

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DinleDatabase::class.java).build()
        // This phone: A in an older state, with one older copy of each kind of row.
        db.bookDao().upsertWithChapters(book(hashA, 500, "READING"), chapters(idA))
        db.positionDao().upsert(PositionEntity(idA, 0, 5, "MANUAL", 1_000))
        val shelf = db.shelfDao().insert(ShelfEntity(name = "Diğer", sortOrder = 0, createdAtEpochMs = 50))
        db.shelfDao().addToShelves(listOf(BookShelfCrossRef(idA, shelf)))
        db.bookmarkDao().insert(bookmark(idA, "eski", 2_000))
        db.readingSessionDao().insertAll(listOf(ReadingSessionEntity(0, idA, "2026-12-09", 3_000, 60, "LISTEN", "tr")))
        db.pronunciationRuleDao().insert(PronunciationRuleEntity(0, null, "tr", "Dr.", "Dok", createdAtEpochMs = 4_000))
    }

    @After
    fun tearDown() = db.close()

    /** Fails after the book, shelf and link writes have gone through, before any Journal row. */
    private class FailingWriter(delegate: RestoreWriter) : RestoreWriter by delegate {
        override suspend fun insertBookmark(bookmark: BookmarkEntity) {
            throw IllegalStateException("disk full (simulated)")
        }
    }

    @Test
    fun failureMidwayRollsBackEveryTable() = runTest {
        val before = db.backupDao().readRows()
        try {
            RestoreTransaction(db) { FailingWriter(RoomRestoreWriter(it.backupDao())) }.merge(incoming)
            fail("the merge should have thrown")
        } catch (expected: IllegalStateException) {
            // rolled back
        }
        assertEquals(before, db.backupDao().readRows())
    }

    @Test
    fun restoreThenRestoreAgainChangesNothingTheSecondTime() = runTest {
        val before = db.backupDao().readRows()
        val first = RestoreTransaction(db).merge(incoming)
        val afterFirst = db.backupDao().readRows()
        assertNotEquals(before, afterFirst)
        assertEquals(AppliedCounts(pendingBooksAdded = 1, bookmarksAdded = 1, sessionsAdded = 0, rulesAdded = 1), first.counts)

        val pending = afterFirst.books.single { it.id == idB }
        assertTrue(pending.epubMissing)
        assertEquals("", pending.filePath)
        assertEquals(hashB, pending.contentHash)
        assertEquals(PositionEntity(idA, 1, 20, "TTS", 9_000), afterFirst.positions.single { it.bookId == idA })
        assertEquals("FINISHED", afterFirst.books.single { it.id == idA }.shelfStatus)

        val second = RestoreTransaction(db).merge(incoming)
        assertEquals(AppliedCounts(0, 0, 0, 0), second.counts)
        assertEquals(afterFirst, db.backupDao().readRows())
    }
}
