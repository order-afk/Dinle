package app.dinle.data.db

import androidx.room.Dao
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
