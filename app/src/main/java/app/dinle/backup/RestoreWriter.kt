package app.dinle.backup

import app.dinle.data.db.BackupDao
import app.dinle.data.db.BookCharacterEntity
import app.dinle.data.db.BookEntity
import app.dinle.data.db.BookShelfCrossRef
import app.dinle.data.db.BookmarkEntity
import app.dinle.data.db.CastSettingsRow
import app.dinle.data.db.ChapterEntity
import app.dinle.data.db.PositionEntity
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.data.db.ReadingSessionEntity
import app.dinle.data.db.ShelfEntity

/**
 * The writes (and the few lookups) applying a merge plan needs. Room's implementation runs inside the restore's one
 * transaction; a JVM test applies plans to an in-memory fake, and a device test to a writer that fails midway.
 */
interface RestoreWriter {
    /** False when the id is taken (insert ignored). */
    suspend fun insertBook(book: BookEntity): Boolean
    suspend fun insertChapters(chapters: List<ChapterEntity>)
    suspend fun upsertPosition(position: PositionEntity)
    suspend fun updateBookAddedAt(bookId: String, addedAtMillis: Long)
    suspend fun updateBookState(bookId: String, shelfStatus: String, finishedAtEpochMs: Long?)
    suspend fun bookIdForHash(contentHash: String): String?

    suspend fun nextShelfSortOrder(): Int

    /** False when the name is taken (insert ignored). */
    suspend fun insertShelf(shelf: ShelfEntity): Boolean
    suspend fun shelfIdForName(name: String): Long?
    suspend fun insertBookShelf(ref: BookShelfCrossRef)

    suspend fun insertBookmark(bookmark: BookmarkEntity)
    suspend fun updateBookmarkNote(id: Long, note: String?, updatedAtEpochMs: Long)
    suspend fun insertSession(session: ReadingSessionEntity)
    suspend fun updateSessionDuration(id: Long, durationSec: Int)
    suspend fun insertRule(rule: PronunciationRuleEntity)
    suspend fun updateRule(id: Long, replacement: String, enabled: Boolean, updatedAtEpochMs: Long)

    // v1.5 voice cast (spec v1.5.0 §3.4)
    suspend fun castSettings(bookId: String): CastSettingsRow?
    suspend fun lockedCharacters(bookId: String): List<BookCharacterEntity>
    suspend fun setCastMode(bookId: String, mode: String)
    suspend fun setCastSkip(bookId: String, skip: Boolean?)
    suspend fun insertCharacter(row: BookCharacterEntity)
    suspend fun markCastStale(bookId: String)
}

class RoomRestoreWriter(private val dao: BackupDao) : RestoreWriter {
    override suspend fun insertBook(book: BookEntity): Boolean = dao.insertBook(book) != -1L
    override suspend fun insertChapters(chapters: List<ChapterEntity>) = dao.insertChapters(chapters)
    override suspend fun upsertPosition(position: PositionEntity) = dao.upsertPosition(position)
    override suspend fun updateBookAddedAt(bookId: String, addedAtMillis: Long) = dao.updateBookAddedAt(bookId, addedAtMillis)
    override suspend fun updateBookState(bookId: String, shelfStatus: String, finishedAtEpochMs: Long?) =
        dao.updateBookState(bookId, shelfStatus, finishedAtEpochMs)
    override suspend fun bookIdForHash(contentHash: String): String? = dao.bookIdForHash(contentHash)
    override suspend fun nextShelfSortOrder(): Int = dao.nextShelfSortOrder()
    override suspend fun insertShelf(shelf: ShelfEntity): Boolean = dao.insertShelf(shelf) != -1L
    override suspend fun shelfIdForName(name: String): Long? = dao.shelfIdForName(name)
    override suspend fun insertBookShelf(ref: BookShelfCrossRef) = dao.insertBookShelf(ref)
    override suspend fun insertBookmark(bookmark: BookmarkEntity) {
        dao.insertBookmark(bookmark)
    }
    override suspend fun updateBookmarkNote(id: Long, note: String?, updatedAtEpochMs: Long) =
        dao.updateBookmarkNote(id, note, updatedAtEpochMs)
    override suspend fun insertSession(session: ReadingSessionEntity) {
        dao.insertSession(session)
    }
    override suspend fun updateSessionDuration(id: Long, durationSec: Int) = dao.updateSessionDuration(id, durationSec)
    override suspend fun insertRule(rule: PronunciationRuleEntity) {
        dao.insertRule(rule)
    }
    override suspend fun updateRule(id: Long, replacement: String, enabled: Boolean, updatedAtEpochMs: Long) =
        dao.updateRule(id, replacement, enabled, updatedAtEpochMs)
    override suspend fun castSettings(bookId: String): CastSettingsRow? = dao.castSettings(bookId)
    override suspend fun lockedCharacters(bookId: String): List<BookCharacterEntity> = dao.lockedCharactersOf(bookId)
    override suspend fun setCastMode(bookId: String, mode: String) = dao.setCastMode(bookId, mode)
    override suspend fun setCastSkip(bookId: String, skip: Boolean?) = dao.setCastSkip(bookId, skip)
    override suspend fun insertCharacter(row: BookCharacterEntity) {
        dao.insertCharacter(row)
    }
    override suspend fun markCastStale(bookId: String) = dao.markCastStale(bookId)
}
