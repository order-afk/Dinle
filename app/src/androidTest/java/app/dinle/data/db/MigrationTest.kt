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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v1.1 spec §3.3: a database written by v1.0.0 (DB 1, exact SQL from schemas/…/1.json) opens under v1.1 through
 * MIGRATION_1_2. Room validates every table on open, so a mismatch fails here; the rows must all survive.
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
        val room = Room.databaseBuilder(context, DinleDatabase::class.java, name).addMigrations(MIGRATION_1_2).build()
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
        val room = Room.databaseBuilder(context, DinleDatabase::class.java, name).addMigrations(MIGRATION_1_2).build()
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

    private companion object {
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
