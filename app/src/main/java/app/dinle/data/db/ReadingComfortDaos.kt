package app.dinle.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** v1.2: bookmarks and quotes, newest first. */
@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAtEpochMs DESC, id DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    /** One book's, in reading order (the reader's Bookmarks tab and its margin marks). */
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY chapterIndex, charOffset, kind")
    fun observeForBook(bookId: String): Flow<List<BookmarkEntity>>

    @Query(
        "SELECT * FROM bookmarks WHERE bookId = :bookId AND chapterIndex = :chapterIndex " +
            "AND sentenceIndex = :sentenceIndex AND kind = :kind LIMIT 1",
    )
    suspend fun find(bookId: String, chapterIndex: Int, sentenceIndex: Int, kind: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE id = :id")
    suspend fun get(id: Long): BookmarkEntity?

    @Insert
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Update
    suspend fun update(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: Long)
}

/** v1.2: pronunciation rules, global and per book. */
@Dao
interface PronunciationRuleDao {
    @Query("SELECT * FROM pronunciation_rules ORDER BY createdAtEpochMs, id")
    fun observeAll(): Flow<List<PronunciationRuleEntity>>

    @Query("SELECT * FROM pronunciation_rules")
    suspend fun all(): List<PronunciationRuleEntity>

    @Insert
    suspend fun insert(rule: PronunciationRuleEntity): Long

    @Update
    suspend fun update(rule: PronunciationRuleEntity)

    @Query("UPDATE pronunciation_rules SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM pronunciation_rules WHERE id = :id")
    suspend fun delete(id: Long)
}
