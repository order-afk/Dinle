package app.dinle.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v1.0.0 (DB 1) → v1.1 (DB 2), spec §3.3. Never destructive: every v1 row survives. The CREATE statements are Room's
 * own (schemas/app.dinle.data.db.DinleDatabase/2.json); DinleMigrationsTest keeps the two in step.
 */
val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_1_2_SQL.forEach(db::execSQL)
    }
}

/** Exposed for DinleMigrationsTest. Order matters: columns first, then the backfills that read them. */
val MIGRATION_1_2_SQL: List<String> = listOf(
    "ALTER TABLE `books` ADD COLUMN `estimatedChars` INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE `books` ADD COLUMN `finishedAtEpochMs` INTEGER",
    "ALTER TABLE `books` ADD COLUMN `shelfStatus` TEXT NOT NULL DEFAULT 'UNREAD'",
    // Spine width and time left need a length; every v1 book already has its chapters indexed.
    "UPDATE `books` SET `estimatedChars` = " +
        "(SELECT COALESCE(SUM(`charCount`), 0) FROM `chapters` WHERE `chapters`.`bookId` = `books`.`id`)",
    // A saved place past the very start means the book was being read.
    "UPDATE `books` SET `shelfStatus` = 'READING' WHERE `id` IN " +
        "(SELECT `bookId` FROM `positions` WHERE `chapterIndex` > 0 OR `charOffset` > 0)",
    "CREATE TABLE IF NOT EXISTS `reading_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`bookId` TEXT, `localDate` TEXT NOT NULL, `startedAtEpochMs` INTEGER NOT NULL, `durationSec` INTEGER NOT NULL, " +
        "`mode` TEXT NOT NULL, `bookLanguage` TEXT, " +
        "FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
    "CREATE INDEX IF NOT EXISTS `index_reading_sessions_localDate` ON `reading_sessions` (`localDate`)",
    "CREATE INDEX IF NOT EXISTS `index_reading_sessions_bookId` ON `reading_sessions` (`bookId`)",
    "CREATE TABLE IF NOT EXISTS `shelves` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`name` TEXT NOT NULL COLLATE NOCASE, `sortOrder` INTEGER NOT NULL, `createdAtEpochMs` INTEGER NOT NULL)",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_shelves_name` ON `shelves` (`name`)",
    "CREATE TABLE IF NOT EXISTS `book_shelf_cross_ref` (`bookId` TEXT NOT NULL, `shelfId` INTEGER NOT NULL, " +
        "PRIMARY KEY(`bookId`, `shelfId`), " +
        "FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
        "FOREIGN KEY(`shelfId`) REFERENCES `shelves`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE INDEX IF NOT EXISTS `index_book_shelf_cross_ref_shelfId` ON `book_shelf_cross_ref` (`shelfId`)",
)

/**
 * v1.1 (DB 2) → v1.2 (DB 3), v1.2 spec §2.1. Only new tables: every v2 row survives untouched. The CREATE statements
 * are Room's own (schemas/app.dinle.data.db.DinleDatabase/3.json); DinleMigrations23Test keeps the two in step.
 */
val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_2_3_SQL.forEach(db::execSQL)
    }
}

/** Exposed for DinleMigrations23Test. */
val MIGRATION_2_3_SQL: List<String> = listOf(
    "CREATE TABLE IF NOT EXISTS `bookmarks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `bookId` TEXT, " +
        "`bookTitleSnapshot` TEXT NOT NULL, `chapterIndex` INTEGER NOT NULL, `sentenceIndex` INTEGER NOT NULL, " +
        "`charOffset` INTEGER NOT NULL, `chapterTitleSnapshot` TEXT, `sentenceText` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
        "`note` TEXT, `createdAtEpochMs` INTEGER NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, " +
        "FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
    "CREATE INDEX IF NOT EXISTS `index_bookmarks_bookId` ON `bookmarks` (`bookId`)",
    "CREATE INDEX IF NOT EXISTS `index_bookmarks_createdAtEpochMs` ON `bookmarks` (`createdAtEpochMs`)",
    "CREATE INDEX IF NOT EXISTS `index_bookmarks_bookId_chapterIndex_sentenceIndex` ON `bookmarks` " +
        "(`bookId`, `chapterIndex`, `sentenceIndex`)",
    "CREATE TABLE IF NOT EXISTS `pronunciation_rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `bookId` TEXT, " +
        "`language` TEXT NOT NULL, `sourceText` TEXT NOT NULL, `replacementText` TEXT NOT NULL, " +
        "`caseSensitive` INTEGER NOT NULL DEFAULT 0, `enabled` INTEGER NOT NULL DEFAULT 1, `createdAtEpochMs` INTEGER NOT NULL, " +
        "FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE INDEX IF NOT EXISTS `index_pronunciation_rules_bookId` ON `pronunciation_rules` (`bookId`)",
    "CREATE INDEX IF NOT EXISTS `index_pronunciation_rules_language` ON `pronunciation_rules` (`language`)",
)

/**
 * v1.2 (DB 3) → v1.3 (DB 4), v1.3 spec §3.1. Two columns and an index on `books`; every v3 row survives with
 * contentHash NULL (ContentHashBackfill fills it later) and epubMissing 0. The statements match Room's own
 * (schemas/app.dinle.data.db.DinleDatabase/4.json); DinleMigrations34Test keeps the two in step.
 */
val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_3_4_SQL.forEach(db::execSQL)
    }
}

/** Exposed for DinleMigrations34Test. */
val MIGRATION_3_4_SQL: List<String> = listOf(
    "ALTER TABLE `books` ADD COLUMN `contentHash` TEXT DEFAULT NULL",
    "ALTER TABLE `books` ADD COLUMN `epubMissing` INTEGER NOT NULL DEFAULT 0",
    "CREATE INDEX IF NOT EXISTS `index_books_contentHash` ON `books` (`contentHash`)",
)

/**
 * v1.4 (DB 4) → v1.5 (DB 5), v1.5.0 spec §3.1. Five `books` columns and two new tables; every v4 row survives, each
 * book with the defaults (INHERIT, not analysed), so CastAnalysisBackfill analyses it later. The statements match
 * Room's own (schemas/app.dinle.data.db.DinleDatabase/5.json); DinleMigrations45Test keeps the two in step.
 */
val MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        MIGRATION_4_5_SQL.forEach(db::execSQL)
    }
}

/** Exposed for DinleMigrations45Test. */
val MIGRATION_4_5_SQL: List<String> = listOf(
    "ALTER TABLE `books` ADD COLUMN `voiceCastMode` TEXT NOT NULL DEFAULT 'INHERIT'",
    "ALTER TABLE `books` ADD COLUMN `castStyle` TEXT DEFAULT NULL",
    "ALTER TABLE `books` ADD COLUMN `skipDramaSpeakerCues` INTEGER DEFAULT NULL",
    "ALTER TABLE `books` ADD COLUMN `castAnalyzedAt` INTEGER DEFAULT NULL",
    "ALTER TABLE `books` ADD COLUMN `castAnalyzerVersion` INTEGER NOT NULL DEFAULT 0",
    "CREATE TABLE IF NOT EXISTS `book_characters` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`bookId` TEXT NOT NULL, `canonicalName` TEXT NOT NULL, `aliasesJson` TEXT NOT NULL DEFAULT '[]', " +
        "`role` TEXT NOT NULL, `gender` TEXT NOT NULL, `ageTone` TEXT NOT NULL, `assignedVoiceId` INTEGER, " +
        "`utteranceCount` INTEGER NOT NULL, `isUserLocked` INTEGER NOT NULL, " +
        "FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE INDEX IF NOT EXISTS `index_book_characters_bookId` ON `book_characters` (`bookId`)",
    "CREATE TABLE IF NOT EXISTS `book_speaker_spans` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`bookId` TEXT NOT NULL, `chapterIndex` INTEGER NOT NULL, `sentenceIndex` INTEGER NOT NULL, " +
        "`spanStart` INTEGER NOT NULL, `spanEnd` INTEGER NOT NULL, `characterId` INTEGER NOT NULL, " +
        "`isSpeakerCue` INTEGER NOT NULL, " +
        "FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE INDEX IF NOT EXISTS `index_book_speaker_spans_bookId_chapterIndex_sentenceIndex` ON `book_speaker_spans` " +
        "(`bookId`, `chapterIndex`, `sentenceIndex`)",
)
