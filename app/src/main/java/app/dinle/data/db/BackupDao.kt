package app.dinle.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert

/**
 * v1.3 backup and restore (spec §5–§7): whole-table reads for the snapshot and the narrow writes a merge plan needs.
 * Only BackupRepository uses it, always inside one Room transaction on restore. Adds no table, so the schema is unchanged.
 */
@Dao
interface BackupDao {
    // ---- snapshot reads ----

    @Query("SELECT * FROM books")
    suspend fun books(): List<BookEntity>

    @Query("SELECT * FROM chapters")
    suspend fun chapters(): List<ChapterEntity>

    @Query("SELECT * FROM positions")
    suspend fun positions(): List<PositionEntity>

    @Query("SELECT * FROM shelves")
    suspend fun shelves(): List<ShelfEntity>

    @Query("SELECT * FROM book_shelf_cross_ref")
    suspend fun bookShelves(): List<BookShelfCrossRef>

    @Query("SELECT * FROM bookmarks")
    suspend fun bookmarks(): List<BookmarkEntity>

    @Query("SELECT * FROM reading_sessions")
    suspend fun sessions(): List<ReadingSessionEntity>

    @Query("SELECT * FROM pronunciation_rules")
    suspend fun rules(): List<PronunciationRuleEntity>

    /** Books whose EPUB is on this device (estimate and archive export). */
    @Query("SELECT * FROM books WHERE epubMissing = 0")
    suspend fun presentBooks(): List<BookEntity>

    // ---- restore writes ----

    /** -1 when the id is taken (an unhashed local row with the same first 16 hex chars). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBook(book: BookEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    @Upsert
    suspend fun upsertPosition(position: PositionEntity)

    @Query("UPDATE books SET addedAtMillis = :addedAt WHERE id = :id")
    suspend fun updateBookAddedAt(id: String, addedAt: Long)

    @Query("UPDATE books SET shelfStatus = :status, finishedAtEpochMs = :finishedAt WHERE id = :id")
    suspend fun updateBookState(id: String, status: String, finishedAt: Long?)

    @Query("SELECT id FROM books WHERE contentHash = :hash LIMIT 1")
    suspend fun bookIdForHash(hash: String): String?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM shelves")
    suspend fun nextShelfSortOrder(): Int

    /** -1 when the name is taken (the unique NOCASE index). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertShelf(shelf: ShelfEntity): Long

    /** The name column is NOCASE, so this matches the way the unique index does. */
    @Query("SELECT id FROM shelves WHERE name = :name LIMIT 1")
    suspend fun shelfIdForName(name: String): Long?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBookShelf(ref: BookShelfCrossRef)

    @Insert
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Query("UPDATE bookmarks SET note = :note, updatedAtEpochMs = :updatedAt WHERE id = :id")
    suspend fun updateBookmarkNote(id: Long, note: String?, updatedAt: Long)

    @Insert
    suspend fun insertSession(session: ReadingSessionEntity): Long

    @Query("UPDATE reading_sessions SET durationSec = :durationSec WHERE id = :id")
    suspend fun updateSessionDuration(id: Long, durationSec: Int)

    @Insert
    suspend fun insertRule(rule: PronunciationRuleEntity): Long

    @Query(
        "UPDATE pronunciation_rules SET replacementText = :replacement, enabled = :enabled, " +
            "createdAtEpochMs = :updatedAt WHERE id = :id",
    )
    suspend fun updateRule(id: Long, replacement: String, enabled: Boolean, updatedAt: Long)

    // ---- v1.5 voice cast (spec v1.5.0 §3.4): only user state travels ----

    @Query("SELECT * FROM book_characters WHERE isUserLocked = 1 ORDER BY bookId, id")
    suspend fun lockedCharacters(): List<BookCharacterEntity>

    @Query("SELECT * FROM book_characters WHERE bookId = :bookId AND isUserLocked = 1 ORDER BY id")
    suspend fun lockedCharactersOf(bookId: String): List<BookCharacterEntity>

    @Query("SELECT languageTag, voiceCastMode, skipDramaSpeakerCues FROM books WHERE id = :bookId")
    suspend fun castSettings(bookId: String): CastSettingsRow?

    @Query("UPDATE books SET voiceCastMode = :mode WHERE id = :bookId")
    suspend fun setCastMode(bookId: String, mode: String)

    @Query("UPDATE books SET skipDramaSpeakerCues = :skip WHERE id = :bookId")
    suspend fun setCastSkip(bookId: String, skip: Boolean?)

    @Insert
    suspend fun insertCharacter(row: BookCharacterEntity): Long

    /** The backfill analyses the book again, so the restored locks are reconciled with its text. */
    @Query("UPDATE books SET castAnalyzerVersion = 0 WHERE id = :bookId")
    suspend fun markCastStale(bookId: String)
}

/** A book's cast settings, as restore reads them. */
data class CastSettingsRow(val languageTag: String, val voiceCastMode: String, val skipDramaSpeakerCues: Boolean?)
