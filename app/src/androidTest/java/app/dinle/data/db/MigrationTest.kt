package app.dinle.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v1.1 spec §3.3: a database written by v1.0.0 (DB 1, exact SQL from schemas/…/1.json) opens through MIGRATION_1_2
 * (and now MIGRATION_2_3). v1.2 spec §2.1: one written by v1.1 (DB 2) opens through MIGRATION_2_3. Room validates every
 * table on open, so a mismatch fails here; the rows must all survive. v1.3 spec §3.1: one written by v1.2 (DB 3) opens
 * through MIGRATION_3_4 with contentHash NULL and epubMissing 0 on every book. v1.5.0 spec §3.1: one written by v1.3/v1.4
 * (DB 4) opens through MIGRATION_4_5 with every book at the cast defaults (INHERIT, not analysed) and empty cast tables.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val name = "migration-test.db"
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(name)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(name)
    }

    /** Every migration, as AppContainer adds them. */
    private fun open(): DinleDatabase =
        Room.databaseBuilder(context, DinleDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build()

    private fun writeVersion1() {
        val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null)
        V1_SCHEMA.forEach(db::execSQL)
        // Book a: started (position past the start). Book b: opened, still at 0/0. Book c: never opened.
        db.execSQL("INSERT INTO books VALUES ('aaaaaaaaaaaaaaaa', 'Kuyucaklı Yusuf', 'Sabahattin Ali', 'tr', NULL, 1, '/b/a.epub', 1)")
        db.execSQL("INSERT INTO books VALUES ('bbbbbbbbbbbbbbbb', 'Emma', 'Jane Austen', 'en', NULL, 1, '/b/b.epub', 2)")
        db.execSQL("INSERT INTO books VALUES ('cccccccccccccccc', 'Empty', NULL, 'en', NULL, 1, '/b/c.epub', 3)")
        db.execSQL("INSERT INTO chapters VALUES ('aaaaaaaaaaaaaaaa', 0, 'c1.xhtml', 'Bir', 100, 0)")
        db.execSQL("INSERT INTO chapters VALUES ('aaaaaaaaaaaaaaaa', 1, 'c2.xhtml', 'İki', 50, 100)")
        db.execSQL("INSERT INTO chapters VALUES ('bbbbbbbbbbbbbbbb', 0, 'c1.xhtml', 'One', 70, 0)")
        db.execSQL("INSERT INTO positions VALUES ('aaaaaaaaaaaaaaaa', 1, 10, 'TTS', 5)")
        db.execSQL("INSERT INTO positions VALUES ('bbbbbbbbbbbbbbbb', 0, 0, 'MANUAL', 6)")
        db.execSQL("INSERT INTO installed_models VALUES ('m', 'QUALITY', 'Supertonic', '/m', 'en,tr', 1, 44100, 1, 'MIT', 7)")
        db.version = 1
        db.close()
    }

    @Test
    fun version1OpensThroughMigrationWithEveryRow() = runTest {
        writeVersion1()
        val room = open()
        try {
            val a = room.bookDao().get("aaaaaaaaaaaaaaaa")!!.book
            val b = room.bookDao().get("bbbbbbbbbbbbbbbb")!!.book
            val c = room.bookDao().get("cccccccccccccccc")!!.book
            assertEquals(150L, a.estimatedChars)
            assertEquals(70L, b.estimatedChars)
            assertEquals(0L, c.estimatedChars)
            assertEquals("READING", a.shelfStatus)
            assertEquals("UNREAD", b.shelfStatus)
            assertEquals("UNREAD", c.shelfStatus)
            assertNull(a.finishedAtEpochMs)
            assertEquals(2, room.bookDao().get("aaaaaaaaaaaaaaaa")!!.chapters.size)
            assertEquals(2, room.positionDao().observeAll().first().size)
            assertNotNull(room.modelDao().get("m"))
            assertTrue(room.shelfDao().all().isEmpty())
            assertTrue(room.readingSessionDao().observeDailyTotals().first().isEmpty())
        } finally {
            room.close()
        }
    }

    @Test
    fun deletingABookKeepsItsMinutesAndDropsItsShelfLinks() = runTest {
        writeVersion1()
        val room = open()
        try {
            val shelf = room.shelfDao().insert(ShelfEntity(name = "Klasikler", sortOrder = 0, createdAtEpochMs = 1))
            room.shelfDao().setBookShelves("aaaaaaaaaaaaaaaa", setOf(shelf))
            room.readingSessionDao().insertAll(
                listOf(ReadingSessionEntity(bookId = "aaaaaaaaaaaaaaaa", localDate = "2026-12-01", startedAtEpochMs = 1, durationSec = 90, mode = "LISTEN", bookLanguage = "tr")),
            )
            assertEquals(-1L, room.shelfDao().insert(ShelfEntity(name = "KLASIKLER", sortOrder = 1, createdAtEpochMs = 2)))
            room.bookDao().delete("aaaaaaaaaaaaaaaa")
            assertEquals(listOf(DayTotalRow("2026-12-01", 90)), room.readingSessionDao().observeDailyTotals().first())
            assertTrue(room.shelfDao().observeMemberships().first().isEmpty())
            assertEquals(1, room.shelfDao().all().size)
        } finally {
            room.close()
        }
    }

    /** DB 1 rows, then v1.1's own migration and a v1.1 shelf and session: what a signed v1.1.0 leaves behind. */
    private fun writeVersion2() {
        writeVersion1()
        val db = SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE)
        MIGRATION_1_2_SQL.forEach(db::execSQL)
        db.execSQL("INSERT INTO shelves (name, sortOrder, createdAtEpochMs) VALUES ('Klasikler', 0, 8)")
        db.execSQL("INSERT INTO book_shelf_cross_ref VALUES ('aaaaaaaaaaaaaaaa', 1)")
        db.execSQL(
            "INSERT INTO reading_sessions (bookId, localDate, startedAtEpochMs, durationSec, mode, bookLanguage) " +
                "VALUES ('aaaaaaaaaaaaaaaa', '2026-12-01', 1, 90, 'LISTEN', 'tr')",
        )
        db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '$V2_IDENTITY')")
        db.version = 2
        db.close()
    }

    @Test
    fun version2OpensThroughMigrationWithEveryRow() = runTest {
        writeVersion2()
        val room = open()
        try {
            assertEquals("READING", room.bookDao().get("aaaaaaaaaaaaaaaa")!!.book.shelfStatus)
            assertEquals(3, room.bookDao().observeAll().first().size)
            assertEquals(1, room.shelfDao().all().size)
            assertEquals(1, room.shelfDao().observeMemberships().first().size)
            assertEquals(listOf(DayTotalRow("2026-12-01", 90)), room.readingSessionDao().observeDailyTotals().first())
            assertTrue(room.bookmarkDao().observeAll().first().isEmpty())
            assertTrue(room.pronunciationRuleDao().all().isEmpty())
        } finally {
            room.close()
        }
    }

    @Test
    fun deletingABookKeepsItsQuotesAndDropsItsOwnRules() = runTest {
        writeVersion2()
        val room = open()
        try {
            room.bookmarkDao().insert(
                BookmarkEntity(
                    bookId = "aaaaaaaaaaaaaaaa", bookTitleSnapshot = "Kuyucaklı Yusuf", chapterIndex = 1, sentenceIndex = 0,
                    charOffset = 0, chapterTitleSnapshot = "İki", sentenceText = "Bir cümle.", kind = BookmarkKind.QUOTE,
                    note = "not", createdAtEpochMs = 1, updatedAtEpochMs = 1,
                ),
            )
            room.pronunciationRuleDao().insert(
                PronunciationRuleEntity(bookId = "aaaaaaaaaaaaaaaa", language = "tr", sourceText = "Yusuf", replacementText = "Yu-suf", createdAtEpochMs = 1),
            )
            room.pronunciationRuleDao().insert(
                PronunciationRuleEntity(bookId = null, language = "tr", sourceText = "Dr.", replacementText = "Doktor", createdAtEpochMs = 2),
            )
            room.bookDao().delete("aaaaaaaaaaaaaaaa")
            val quote = room.bookmarkDao().observeAll().first().single()
            assertNull(quote.bookId)
            assertEquals("Kuyucaklı Yusuf", quote.bookTitleSnapshot)
            assertEquals("not", quote.note)
            val rules = room.pronunciationRuleDao().all()
            assertEquals(listOf("Dr."), rules.map { it.sourceText })
            assertTrue(rules.single().enabled)
            assertTrue(!rules.single().caseSensitive)
        } finally {
            room.close()
        }
    }

    /** DB 2 rows, then v1.2's own migration, a v1.2 quote and two rules: what a signed v1.2.0 leaves behind. */
    private fun writeVersion3() {
        writeVersion2()
        val db = SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE)
        MIGRATION_2_3_SQL.forEach(db::execSQL)
        db.execSQL(
            "INSERT INTO bookmarks (bookId, bookTitleSnapshot, chapterIndex, sentenceIndex, charOffset, chapterTitleSnapshot, " +
                "sentenceText, kind, note, createdAtEpochMs, updatedAtEpochMs) " +
                "VALUES ('aaaaaaaaaaaaaaaa', 'Kuyucaklı Yusuf', 1, 0, 10, 'İki', 'Bir cümle.', 'QUOTE', 'not', 9, 9)",
        )
        db.execSQL(
            "INSERT INTO pronunciation_rules (bookId, language, sourceText, replacementText, createdAtEpochMs) " +
                "VALUES ('aaaaaaaaaaaaaaaa', 'tr', 'Yusuf', 'Yu-suf', 10)",
        )
        db.execSQL(
            "INSERT INTO pronunciation_rules (bookId, language, sourceText, replacementText, createdAtEpochMs) " +
                "VALUES (NULL, 'tr', 'Dr.', 'Doktor', 11)",
        )
        db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '$V3_IDENTITY')")
        db.version = 3
        db.close()
    }

    @Test
    fun version3OpensThroughMigrationWithEveryRow() = runTest {
        writeVersion3()
        val room = open()
        try {
            val rows = room.bookDao().observeAll().first()
            assertEquals(3, rows.size)
            rows.forEach { row ->
                assertNull(row.book.contentHash)
                assertFalse(row.book.epubMissing)
            }
            val a = room.bookDao().get("aaaaaaaaaaaaaaaa")!!
            assertEquals("READING", a.book.shelfStatus)
            assertEquals(150L, a.book.estimatedChars)
            assertEquals("/b/a.epub", a.book.filePath)
            assertEquals(2, a.chapters.size)
            assertEquals(2, room.positionDao().observeAll().first().size)
            assertEquals(1, room.shelfDao().observeMemberships().first().size)
            assertEquals(listOf(DayTotalRow("2026-12-01", 90)), room.readingSessionDao().observeDailyTotals().first())
            assertEquals("aaaaaaaaaaaaaaaa", room.bookmarkDao().observeAll().first().single().bookId)
            assertEquals(2, room.pronunciationRuleDao().all().size)
            assertEquals(false, room.bookDao().isEpubMissing("aaaaaaaaaaaaaaaa"))
            // Every pre-v1.3 book with a file still needs its hash.
            assertEquals(3, room.bookDao().booksNeedingHash().size)
        } finally {
            room.close()
        }
    }

    /** DB 3 rows, then v1.3's own migration and a hashed, pending book: what a signed v1.4.1 leaves behind. */
    private fun writeVersion4() {
        writeVersion3()
        val db = SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READWRITE)
        MIGRATION_3_4_SQL.forEach(db::execSQL)
        db.execSQL("UPDATE books SET contentHash = 'aaaaaaaaaaaaaaaa${"0".repeat(48)}' WHERE id = 'aaaaaaaaaaaaaaaa'")
        db.execSQL(
            "INSERT INTO books (id, title, author, languageTag, coverPath, textVersion, filePath, addedAtMillis, " +
                "estimatedChars, shelfStatus, contentHash, epubMissing) " +
                "VALUES ('dddddddddddddddd', 'Hamlet', 'Shakespeare', 'en', NULL, 1, '', 4, 0, 'UNREAD', " +
                "'dddddddddddddddd${"1".repeat(48)}', 1)",
        )
        db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '$V4_IDENTITY')")
        db.version = 4
        db.close()
    }

    @Test
    fun version4OpensThroughMigrationWithEveryRowAndCastDefaults() = runTest {
        writeVersion4()
        val room = open()
        try {
            val rows = room.bookDao().observeAll().first()
            assertEquals(4, rows.size)
            rows.forEach { row ->
                assertEquals("INHERIT", row.book.voiceCastMode)
                assertNull(row.book.castStyle)
                assertNull(row.book.skipDramaSpeakerCues)
                assertNull(row.book.castAnalyzedAt)
                assertEquals(0, row.book.castAnalyzerVersion)
            }
            val a = room.bookDao().get("aaaaaaaaaaaaaaaa")!!
            assertEquals("READING", a.book.shelfStatus)
            assertEquals("aaaaaaaaaaaaaaaa" + "0".repeat(48), a.book.contentHash)
            assertEquals(2, a.chapters.size)
            assertTrue(room.bookDao().isEpubMissing("dddddddddddddddd")!!)
            assertEquals(2, room.pronunciationRuleDao().all().size)
            assertEquals(1, room.bookmarkDao().observeAll().first().size)
            // Every linked book waits for analysis; the pending one (no EPUB) does not.
            val pending = room.castDao().booksNeedingAnalysis(1).map { it.id }.toSet()
            assertEquals(setOf("aaaaaaaaaaaaaaaa", "bbbbbbbbbbbbbbbb", "cccccccccccccccc"), pending)
            assertTrue(room.castDao().characters("aaaaaaaaaaaaaaaa").isEmpty())
            assertTrue(room.castDao().spans("aaaaaaaaaaaaaaaa").isEmpty())
        } finally {
            room.close()
        }
    }

    /** The new tables take rows and go with their book. */
    @Test
    fun castRowsDieWithTheirBook() = runTest {
        writeVersion4()
        val room = open()
        try {
            val dao = room.castDao()
            dao.replaceAnalysis(
                "bbbbbbbbbbbbbbbb",
                listOf(KeyedCharacter("emma", BookCharacterEntity(0, "bbbbbbbbbbbbbbbb", "Emma", "[]", CastRole.CHARACTER, "FEMALE", "ADULT", 4, 3, false))),
                listOf(KeyedSpan(0, 0, 0, 5, "emma", false)),
                "PROSE",
                99L,
                1,
            )
            assertEquals(1, dao.characters("bbbbbbbbbbbbbbbb").size)
            assertEquals(dao.characters("bbbbbbbbbbbbbbbb").single().id, dao.spans("bbbbbbbbbbbbbbbb").single().characterId)
            assertEquals("PROSE", dao.bookCast("bbbbbbbbbbbbbbbb")!!.castStyle)
            room.bookDao().delete("bbbbbbbbbbbbbbbb")
            assertTrue(dao.characters("bbbbbbbbbbbbbbbb").isEmpty())
            assertTrue(dao.spans("bbbbbbbbbbbbbbbb").isEmpty())
        } finally {
            room.close()
        }
    }

    /** A v1.0.0 database taken through all four migrations in one open; its rows reach v5 intact. */
    @Test
    fun version1ChainsThroughEveryMigration() = runTest {
        writeVersion1()
        val room = open()
        try {
            val a = room.bookDao().get("aaaaaaaaaaaaaaaa")!!.book
            assertEquals("READING", a.shelfStatus)
            assertEquals(150L, a.estimatedChars)
            assertNull(a.contentHash)
            assertFalse(a.epubMissing)
            assertEquals(3, room.bookDao().booksNeedingHash().size)
            val hash = "aaaaaaaaaaaaaaaa" + "0".repeat(48)
            room.bookDao().setContentHash("aaaaaaaaaaaaaaaa", hash)
            assertEquals("aaaaaaaaaaaaaaaa", room.bookDao().findByContentHash(hash)!!.id)
            assertEquals(2, room.bookDao().booksNeedingHash().size)
            assertEquals(2, room.positionDao().observeAll().first().size)
            assertNotNull(room.modelDao().get("m"))
            assertEquals("INHERIT", a.voiceCastMode)
            assertEquals(0, a.castAnalyzerVersion)
            assertEquals(3, room.castDao().booksNeedingAnalysis(1).size)
        } finally {
            room.close()
        }
    }

    private companion object {
        /** schemas/…/4.json identityHash. */
        const val V4_IDENTITY = "7ab4c1f5b2d40173d15745f77f3cadb2"

        /** schemas/…/3.json identityHash. */
        const val V3_IDENTITY = "b13c054bca5a0295bc623ffd68bc49f2"

        /** schemas/…/2.json identityHash. */
        const val V2_IDENTITY = "68853be3543fdeea27c2703056a79341"

        val V1_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `books` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `author` TEXT, `languageTag` TEXT NOT NULL, `coverPath` TEXT, `textVersion` INTEGER NOT NULL, `filePath` TEXT NOT NULL, `addedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `chapters` (`bookId` TEXT NOT NULL, `index` INTEGER NOT NULL, `href` TEXT NOT NULL, `title` TEXT NOT NULL, `charCount` INTEGER NOT NULL, `startCharInBook` INTEGER NOT NULL, PRIMARY KEY(`bookId`, `index`), FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE TABLE IF NOT EXISTS `positions` (`bookId` TEXT NOT NULL, `chapterIndex` INTEGER NOT NULL, `charOffset` INTEGER NOT NULL, `source` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`bookId`), FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE TABLE IF NOT EXISTS `installed_models` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `displayName` TEXT NOT NULL, `dirPath` TEXT NOT NULL, `languagesCsv` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `sampleRate` INTEGER NOT NULL, `voiceCount` INTEGER NOT NULL, `licenseName` TEXT NOT NULL, `installedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
            "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'e6f5430d8b2a2a71dd45117758f93c62')",
        )
    }
}
