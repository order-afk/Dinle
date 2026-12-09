package app.dinle.backup

import app.dinle.data.db.BackupDao
import app.dinle.data.db.BookEntity
import app.dinle.data.db.BookShelfCrossRef
import app.dinle.data.db.BookmarkEntity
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
}
