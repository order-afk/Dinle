package app.dinle.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Transaction
    @Query("SELECT * FROM books ORDER BY addedAtMillis DESC")
    fun observeAll(): Flow<List<BookWithChapters>>

    @Transaction
    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun get(id: String): BookWithChapters?

    @Upsert
    suspend fun upsertBook(book: BookEntity)

    @Upsert
    suspend fun upsertChapters(chapters: List<ChapterEntity>)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChapters(bookId: String)

    /** Replaces the chapter list too, so a re-index never leaves stale chapters behind. */
    @Transaction
    suspend fun upsertWithChapters(book: BookEntity, chapters: List<ChapterEntity>) {
        upsertBook(book)
        deleteChapters(book.id)
        upsertChapters(chapters)
    }

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT EXISTS(SELECT 1 FROM books WHERE id = :id)")
    suspend fun exists(id: String): Boolean

    @Query("UPDATE books SET languageTag = :languageTag WHERE id = :id")
    suspend fun updateLanguage(id: String, languageTag: String)

    @Query("UPDATE books SET shelfStatus = :status, finishedAtEpochMs = :finishedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, finishedAt: Long?)

    // v1.3 (spec §3.2–§3.3): content hash, pending books and rehydration.

    /** Books whose EPUB is on the device but not hashed yet (rows from before v1.3). */
    @Query("SELECT id, filePath FROM books WHERE contentHash IS NULL AND epubMissing = 0")
    suspend fun booksNeedingHash(): List<BookFileRow>

    @Query("UPDATE books SET contentHash = :hash WHERE id = :id")
    suspend fun setContentHash(id: String, hash: String)

    @Query("SELECT * FROM books WHERE contentHash = :hash LIMIT 1")
    suspend fun findByContentHash(hash: String): BookEntity?

    /** Null when there is no such book. */
    @Query("SELECT epubMissing FROM books WHERE id = :id")
    suspend fun isEpubMissing(id: String): Boolean?

    @Query(
        "UPDATE books SET filePath = :filePath, coverPath = :coverPath, textVersion = :textVersion, " +
            "estimatedChars = :estimatedChars, contentHash = :contentHash, epubMissing = 0 WHERE id = :id",
    )
    suspend fun updateRehydrated(
        id: String,
        filePath: String,
        coverPath: String?,
        textVersion: Int,
        estimatedChars: Long,
        contentHash: String,
    )

    /**
     * In-place rehydration of a pending book: only the file-derived columns change, so the id and everything keyed
     * on it (position, shelves, bookmarks, rules) and the user's title, language and shelf state stay as they are.
     */
    @Transaction
    suspend fun rehydrate(
        id: String,
        filePath: String,
        coverPath: String?,
        textVersion: Int,
        estimatedChars: Long,
        contentHash: String,
        chapters: List<ChapterEntity>,
    ) {
        updateRehydrated(id, filePath, coverPath, textVersion, estimatedChars, contentHash)
        deleteChapters(id)
        upsertChapters(chapters)
    }
}

@Dao
interface ShelfDao {
    @Query("SELECT * FROM shelves ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<ShelfEntity>>

    @Query("SELECT * FROM shelves ORDER BY sortOrder, id")
    suspend fun all(): List<ShelfEntity>

    /** -1 when the name is taken (the unique NOCASE index). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(shelf: ShelfEntity): Long

    @Query("UPDATE shelves SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM shelves WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM shelves")
    suspend fun nextSortOrder(): Int

    @Query("SELECT * FROM book_shelf_cross_ref")
    fun observeMemberships(): Flow<List<BookShelfCrossRef>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addToShelves(refs: List<BookShelfCrossRef>)

    @Query("DELETE FROM book_shelf_cross_ref WHERE bookId = :bookId")
    suspend fun clearBook(bookId: String)

    /** Replaces a book's shelves in one transaction. */
    @Transaction
    suspend fun setBookShelves(bookId: String, shelfIds: Set<Long>) {
        clearBook(bookId)
        addToShelves(shelfIds.map { BookShelfCrossRef(bookId, it) })
    }
}

@Dao
interface ReadingSessionDao {
    @Insert
    suspend fun insertAll(sessions: List<ReadingSessionEntity>)

    @Query("SELECT localDate, SUM(durationSec) AS seconds FROM reading_sessions GROUP BY localDate ORDER BY localDate")
    fun observeDailyTotals(): Flow<List<DayTotalRow>>

    /** [from] and [to] are inclusive ISO dates; ISO strings sort like dates. */
    @Query(
        "SELECT mode, bookLanguage, SUM(durationSec) AS seconds FROM reading_sessions " +
            "WHERE localDate BETWEEN :from AND :to GROUP BY mode, bookLanguage",
    )
    fun observeBreakdown(from: String, to: String): Flow<List<BreakdownRow>>

    @Query("SELECT mode, bookLanguage, SUM(durationSec) AS seconds FROM reading_sessions GROUP BY mode, bookLanguage")
    fun observeAllTimeBreakdown(): Flow<List<BreakdownRow>>

    /** Which of [ids] still have a book row: a session for any other one would fail the foreign key. */
    @Query("SELECT id FROM books WHERE id IN (:ids)")
    suspend fun existingBookIds(ids: List<String>): List<String>
}

@Dao
interface PositionDao {
    @Query("SELECT * FROM positions WHERE bookId = :bookId")
    fun observe(bookId: String): Flow<PositionEntity?>

    @Query("SELECT * FROM positions")
    fun observeAll(): Flow<List<PositionEntity>>

    @Upsert
    suspend fun upsert(position: PositionEntity)
}

@Dao
interface ModelDao {
    @Query("SELECT * FROM installed_models ORDER BY displayName")
    fun observeAll(): Flow<List<InstalledModelEntity>>

    @Query("SELECT * FROM installed_models WHERE id = :id")
    suspend fun get(id: String): InstalledModelEntity?

    @Upsert
    suspend fun upsert(model: InstalledModelEntity)

    @Query("DELETE FROM installed_models WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE installed_models SET voiceCount = :voiceCount WHERE id = :id")
    suspend fun updateVoiceCount(id: String, voiceCount: Int)
}
