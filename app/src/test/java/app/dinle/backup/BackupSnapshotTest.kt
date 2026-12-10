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
import app.dinle.core.backup.BackupBookShelf
import app.dinle.core.backup.BackupChapter
import app.dinle.core.backup.BackupCodec
import app.dinle.core.backup.BackupCustomFont
import app.dinle.core.backup.BackupDecodeResult
import app.dinle.core.backup.BackupEnvelope
import app.dinle.core.backup.BackupPreferences
import app.dinle.core.backup.BackupShelf
import app.dinle.core.backup.Local
import app.dinle.data.PageFlipMode
import app.dinle.data.Settings
import app.dinle.data.db.BookShelfCrossRef
import app.dinle.fonts.CustomFont
import app.dinle.data.db.ShelfEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupSnapshotTest {
    private val unhashed = book(hash = null, id = "0000000000000000", title = "Old")

    private val rows = RoomRows(
        books = listOf(book(HASH_A), book(HASH_B, addedAt = 900, epubMissing = true, filePath = ""), unhashed),
        chapters = chapters(ID_A) + chapters(unhashed.id),
        positions = listOf(position(ID_A, chapter = 1, offset = 20, updatedAt = 5_000)),
        shelves = listOf(ShelfEntity(7, "Klasikler", 0, 10)),
        bookShelves = listOf(BookShelfCrossRef(ID_A, 7), BookShelfCrossRef(unhashed.id, 7)),
        bookmarks = listOf(bookmark(ID_A, id = 1), bookmark(null, id = 2), bookmark(unhashed.id, id = 3, quote = false)),
        sessions = listOf(session(ID_A, id = 1), session(null, id = 2), session(unhashed.id, id = 3)),
        rules = listOf(rule(null, id = 1), rule(ID_A, id = 2, source = "Bey"), rule(unhashed.id, id = 3, source = "Efendi")),
    )

    @Test
    fun unhashedBooksAreSkippedAndCounted() {
        val result = BackupSnapshot.toBackupData(rows, preferences = null)
        assertEquals(listOf(HASH_A, HASH_B), result.data.books.map { it.contentHash })
        assertEquals(1, result.skippedBooks)
    }

    @Test
    fun bookCarriesItsPositionChaptersAndProgress() {
        val a = BackupSnapshot.toBackupData(rows, null).data.books.first { it.contentHash == HASH_A }
        assertEquals(1, a.chapterIndex)
        assertEquals(20, a.charOffset)
        assertEquals("TTS", a.positionSource)
        assertEquals(5_000L, a.updatedAtEpochMs)
        assertEquals("tr", a.language)
        assertEquals("READING", a.shelfStatus)
        assertEquals(listOf(BackupChapter(0, "c1.xhtml", "Bir", 100, 0), BackupChapter(1, "c2.xhtml", "İki", 50, 100)), a.chapters)
        // (100 + 20) / 150
        assertEquals(0.8, a.progressFraction, 1e-9)
    }

    @Test
    fun bookWithoutPositionUsesAddedAtAndZeroProgress() {
        val b = BackupSnapshot.toBackupData(rows, null).data.books.first { it.contentHash == HASH_B }
        assertNull(b.chapterIndex)
        assertNull(b.charOffset)
        assertNull(b.positionSource)
        assertEquals(900L, b.updatedAtEpochMs)
        assertEquals(0.0, b.progressFraction, 0.0)
    }

    @Test
    fun progressIsClampedAndFallsBackToChapterLengths() {
        val ch = listOf(BackupChapter(0, "a", "A", 100, 0), BackupChapter(1, "b", "B", 50, 100))
        assertEquals(1.0, BackupSnapshot.progressFraction(10, ch, position("x", 1, 40)), 0.0)
        assertEquals(140.0 / 150, BackupSnapshot.progressFraction(0, ch, position("x", 1, 40)), 1e-9)
        assertEquals(0.0, BackupSnapshot.progressFraction(0, emptyList(), position("x", 0, 40)), 0.0)
        assertEquals(0.0, BackupSnapshot.progressFraction(150, ch, position("x", 9, 40)), 0.0)
        assertEquals(0.0, BackupSnapshot.progressFraction(150, ch, null), 0.0)
    }

    @Test
    fun shelvesAndLinksByHashAndName() {
        val data = BackupSnapshot.toBackupData(rows, null).data
        assertEquals(listOf(BackupShelf("Klasikler", 0, 10)), data.shelves)
        assertEquals(listOf(BackupBookShelf(HASH_A, "Klasikler")), data.bookShelves)
    }

    @Test
    fun bookmarksOfDeletedOrUnhashedBooksHaveNullHash() {
        val marks = BackupSnapshot.toBackupData(rows, null).data.bookmarks
        assertEquals(listOf(HASH_A, null, null), marks.map { it.bookContentHash })
        val first = marks.first()
        assertEquals("Yusuf ırmağa baktı.", first.quoteText)
        assertEquals("not", first.noteText)
        assertEquals(true, first.isQuote)
        assertEquals(4, first.sentenceIndex)
        assertEquals(false, marks[2].isQuote)
    }

    @Test
    fun sessionsMapHashOrNull() {
        val sessions = BackupSnapshot.toBackupData(rows, null).data.readingSessions
        assertEquals(listOf(HASH_A, null, null), sessions.map { it.bookContentHash })
        assertEquals("2026-12-09", sessions.first().localDate)
        assertEquals(60, sessions.first().durationSeconds)
    }

    @Test
    fun rulesUseCreatedAtAsUpdatedAtAndDropUnhashedBookRules() {
        val rules = BackupSnapshot.toBackupData(rows, null).data.pronunciationRules
        assertEquals(listOf(null, HASH_A), rules.map { it.bookContentHash })
        assertEquals(listOf("Dr.", "Bey"), rules.map { it.source })
        assertEquals(4_000L, rules.first().updatedAtEpochMs)
    }

    @Test
    fun preferencesPassThrough() {
        val prefs = BackupPreferences(fontScale = 1.2)
        assertSame(prefs, BackupSnapshot.toBackupData(rows, prefs).data.preferences)
    }

    @Test
    fun v13CallsLeaveTheV14FieldsOut() {
        val data = BackupSnapshot.toBackupData(rows, null).data
        assertNull(data.readerPreferences)
        assertEquals(emptyList<BackupCustomFont>(), data.customFonts)
        // v1.3-shaped data: neither key is written, so v1.3 hashes do not move.
        val json = BackupCodec.encode(BackupEnvelope(appVersion = "1.4.0", exportedAt = "x", exportedAtEpochMs = 0, includesEpubs = false, data = data))
        assertFalse(json.contains("readerPreferences"))
        assertFalse(json.contains("customFonts"))
    }

    @Test
    fun customFontsAndReaderPreferencesAreIncludedAndSurviveTheCodec() {
        val sha = "c".repeat(64)
        val fonts = FontBackup.toBackup(listOf(CustomFont(sha, "Garamond", "otf", 1_234, addedAt = 99)))
        val reader = PreferencesBackup.toReaderBackup(
            Settings(pageFlipMode = PageFlipMode.HORIZONTAL, fontId = "custom:$sha", brightnessAuto = false, lightBrightness = 0.8f),
        )
        val data = BackupSnapshot.toBackupData(rows, BackupPreferences(), reader, fonts).data
        assertEquals(listOf(BackupCustomFont(sha, "Garamond", "otf", 1_234)), data.customFonts)
        assertSame(reader, data.readerPreferences)

        val json = BackupCodec.encode(BackupEnvelope(appVersion = "1.4.0", exportedAt = "x", exportedAtEpochMs = 0, includesEpubs = false, data = data))
        assertFalse("addedAt is device-local", json.contains("\"addedAt\""))
        val decoded = BackupCodec.decode(json)
        assertTrue(decoded is BackupDecodeResult.Ok)
        val back = (decoded as BackupDecodeResult.Ok).envelope.data
        assertEquals(data.customFonts, back.customFonts)
        assertEquals("HORIZONTAL", back.readerPreferences?.pageFlipMode)
        assertEquals("custom:$sha", back.readerPreferences?.fontId)
        assertEquals(false, back.readerPreferences?.brightnessAuto)
    }

    @Test
    fun localSnapshotKeepsRoomIds() {
        val local = BackupSnapshot.toLocalSnapshot(rows)
        assertEquals(listOf(1L, 2L, 3L), local.bookmarks.map { it.id })
        assertEquals(listOf(1L, 2L, 3L), local.sessions.map { it.id })
        assertEquals(listOf(1L, 2L), local.rules.map { it.id })
        assertEquals(listOf(Local(7, BackupShelf("Klasikler", 0, 10))), local.shelves)
        assertEquals(2, local.books.size)
    }
}
