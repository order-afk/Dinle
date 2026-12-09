package app.dinle.backup

import app.dinle.backup.BackupFixtures.HASH_A
import app.dinle.backup.BackupFixtures.HASH_B
import app.dinle.backup.BackupFixtures.ID_A
import app.dinle.backup.BackupFixtures.ID_B
import app.dinle.backup.BackupFixtures.book
import app.dinle.backup.BackupFixtures.bookmark
import app.dinle.backup.BackupFixtures.chapters
import app.dinle.backup.BackupFixtures.position
import app.dinle.backup.BackupFixtures.rule
import app.dinle.backup.BackupFixtures.session
import app.dinle.core.backup.BackupData
import app.dinle.core.backup.BackupMerge
import app.dinle.core.backup.MergePlan
import app.dinle.data.db.BookShelfCrossRef
import app.dinle.data.db.BookmarkKind
import app.dinle.data.db.PositionEntity
import app.dinle.data.db.ShelfEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanApplierTest {

    /** Phone B's state, exported as a backup. */
    private val source = RoomRows(
        books = listOf(book(HASH_A, addedAt = 100, status = "FINISHED"), book(HASH_B, addedAt = 200)),
        chapters = chapters(ID_A) + chapters(ID_B),
        positions = listOf(position(ID_A, chapter = 1, offset = 20, updatedAt = 9_000)),
        shelves = listOf(ShelfEntity(1, "Klasikler", 0, 10)),
        bookShelves = listOf(BookShelfCrossRef(ID_A, 1), BookShelfCrossRef(ID_B, 1)),
        bookmarks = listOf(bookmark(ID_A, id = 1, note = "yeni", updatedAt = 8_000), bookmark(null, id = 2)),
        sessions = listOf(session(ID_A, id = 1, duration = 300), session(null, id = 2, started = 7)),
        rules = listOf(rule(null, id = 1, createdAt = 8_000), rule(ID_B, id = 2, source = "Bey")),
    )
    private val incoming: BackupData = BackupSnapshot.toBackupData(source, null).data

    /** This phone: has book A (older state), an existing shelf in another case, and older copies of some rows. */
    private fun local(): RoomRows = RoomRows(
        books = listOf(book(HASH_A, addedAt = 500, status = "READING")),
        chapters = chapters(ID_A),
        positions = listOf(position(ID_A, chapter = 0, offset = 5, updatedAt = 1_000)),
        shelves = listOf(ShelfEntity(4, "KLASIKLER", 3, 50), ShelfEntity(5, "Other", 6, 50)),
        bookmarks = listOf(bookmark(ID_A, id = 11, note = "eski", updatedAt = 2_000)),
        sessions = listOf(session(ID_A, id = 21, duration = 60)),
        rules = listOf(rule(null, id = 31, createdAt = 4_000)),
    )

    private suspend fun planAndApply(writer: FakeRestoreWriter): Pair<MergePlan, AppliedCounts> {
        val plan = BackupMerge.plan(BackupSnapshot.toLocalSnapshot(writer.rows()), incoming)
        return plan to PlanApplier.apply(plan, writer)
    }

    /**
     * Audit regression: a paused session on a book whose saved place the restore replaced would write its own, older
     * place back on Resume. BackupRepository ends such a session; this names the books it applies to.
     */
    @Test
    fun replacedPlacesAreTheBooksWhosePlaceTheBackupWins() = runTest {
        val (plan, _) = planAndApply(FakeRestoreWriter(local()))
        assertEquals(setOf(HASH_A), PlanApplier.replacedPlaces(plan))
    }

    @Test
    fun anOlderBackupReplacesNoPlace() {
        val newer = local().copy(positions = listOf(position(ID_A, chapter = 2, offset = 0, updatedAt = 99_000)))
        val plan = BackupMerge.plan(BackupSnapshot.toLocalSnapshot(newer), incoming)
        assertEquals(emptySet<String>(), PlanApplier.replacedPlaces(plan))
    }

    @Test
    fun pendingBookInsertFields() = runTest {
        val writer = FakeRestoreWriter(local())
        planAndApply(writer)
        val pending = writer.books.single { it.contentHash == HASH_B }
        assertEquals(HASH_B.take(16), pending.id)
        assertEquals("", pending.filePath)
        assertTrue(pending.epubMissing)
        assertNull(pending.coverPath)
        assertEquals(200L, pending.addedAtMillis)
        assertEquals(3, pending.textVersion)
        assertEquals(150L, pending.estimatedChars)
        assertEquals("tr", pending.languageTag)
        assertEquals(chapters(ID_B), writer.chapters.filter { it.bookId == ID_B })
        // B had no saved place: no position row.
        assertNull(writer.positions[ID_B])
    }

    @Test
    fun pendingBookPositionUsesBookUpdatedAt() = runTest {
        val writer = FakeRestoreWriter(RoomRows())
        planAndApply(writer)
        assertEquals(PositionEntity(ID_A, 1, 20, "TTS", 9_000), writer.positions[ID_A])
    }

    @Test
    fun matchedBookTakesNewerStateAndEarlierAddedAt() = runTest {
        val writer = FakeRestoreWriter(local())
        planAndApply(writer)
        val a = writer.books.single { it.id == ID_A }
        assertEquals(100L, a.addedAtMillis)
        assertEquals("FINISHED", a.shelfStatus)
        assertEquals("/books/$ID_A.epub", a.filePath)
        assertEquals(PositionEntity(ID_A, 1, 20, "TTS", 9_000), writer.positions[ID_A])
    }

    @Test
    fun shelvesMatchByKeyAndLinksResolveIds() = runTest {
        val writer = FakeRestoreWriter(local())
        planAndApply(writer)
        // "Klasikler" matched the local "KLASIKLER": no new shelf.
        assertEquals(listOf(4L, 5L), writer.shelves.map { it.id })
        assertEquals(setOf(BookShelfCrossRef(ID_A, 4), BookShelfCrossRef(ID_B, 4)), writer.bookShelves)
    }

    @Test
    fun newShelfIsAppendedAfterTheCurrentMaxSortOrder() = runTest {
        val writer = FakeRestoreWriter(local().copy(shelves = listOf(ShelfEntity(5, "Other", 6, 50))))
        planAndApply(writer)
        val added = writer.shelves.single { it.name == "Klasikler" }
        assertEquals(7, added.sortOrder)
        assertEquals(10L, added.createdAtEpochMs)
    }

    @Test
    fun bookmarksSessionsRulesInsertAndUpdate() = runTest {
        val writer = FakeRestoreWriter(local())
        val (_, counts) = planAndApply(writer)

        assertEquals("yeni", writer.bookmarks.single { it.id == 11L }.note)
        assertEquals(8_000L, writer.bookmarks.single { it.id == 11L }.updatedAtEpochMs)
        val archived = writer.bookmarks.single { it.bookId == null }
        assertEquals(BookmarkKind.QUOTE, archived.kind)
        assertEquals("Yusuf ırmağa baktı.", archived.sentenceText)
        assertEquals(4, archived.sentenceIndex)
        assertEquals(1, counts.bookmarksAdded)

        assertEquals(300, writer.sessions.single { it.id == 21L }.durationSec)
        assertEquals(1, counts.sessionsAdded)
        assertNull(writer.sessions.single { it.id != 21L }.bookId)

        assertEquals(8_000L, writer.rules.single { it.id == 31L }.createdAtEpochMs)
        val bookRule = writer.rules.single { it.bookId == ID_B }
        assertEquals("Bey", bookRule.sourceText)
        assertEquals(4_000L, bookRule.createdAtEpochMs)
        assertEquals(1, counts.rulesAdded)
    }

    @Test
    fun restoringTwiceIsANoOp() = runTest {
        val writer = FakeRestoreWriter(local())
        planAndApply(writer)
        val after = writer.rows()
        val (second, counts) = planAndApply(writer)
        assertEquals(AppliedCounts(0, 0, 0, 0), counts)
        assertTrue(second.pendingBooks.isEmpty() && second.bookUpdates.isEmpty() && second.bookShelfLinks.isEmpty())
        assertEquals(after, writer.rows())
    }

    @Test
    fun idCollisionWithUnhashedRowSkipsTheBookAndItsRows() = runTest {
        // An old row holds B's id but could not be hashed (its file is gone).
        val squatter = book(hash = null, id = ID_B, title = "Squatter")
        val writer = FakeRestoreWriter(local().copy(books = local().books + squatter))
        val (_, counts) = planAndApply(writer)
        assertEquals(0, counts.pendingBooksAdded)
        assertEquals(squatter, writer.books.single { it.id == ID_B })
        assertTrue(writer.chapters.none { it.bookId == ID_B })
        assertTrue(writer.bookShelves.none { it.bookId == ID_B })
        assertTrue(writer.rules.none { it.bookId == ID_B })
        assertEquals(0, counts.rulesAdded)
        // A second run does the same thing and adds nothing.
        val before = writer.rows()
        planAndApply(writer)
        assertEquals(before, writer.rows())
    }

    @Test
    fun unknownPositionSourceBecomesManual() {
        val b = incoming.books.first { it.contentHash == HASH_A }.copy(positionSource = "TELEPATHY")
        assertEquals("MANUAL", PlanApplier.positionFor("x", b)!!.source)
        assertNull(PlanApplier.positionFor("x", b.copy(chapterIndex = null)))
    }

    @Test
    fun pendingEntityIdIsTheHashPrefix() {
        val e = PlanApplier.pendingBookEntity(incoming.books.first { it.contentHash == HASH_B })
        assertEquals(ID_B, e.id)
        assertEquals(16, e.id.length)
        assertEquals(HASH_B, e.contentHash)
    }
}
