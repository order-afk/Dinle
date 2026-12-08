package app.dinle.data

import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.data.db.BookDao
import app.dinle.data.db.toBook
import app.dinle.data.db.toEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class BookRepository(private val dao: BookDao) {
    fun observeBooks(): Flow<List<Book>> = dao.observeAll().map { rows -> rows.map { it.toBook() } }

    suspend fun book(id: BookId): Book? = dao.get(id.value)?.toBook()

    /** App-private EPUB copy; every ChapterText is derived from it. */
    suspend fun filePath(id: BookId): String? = dao.get(id.value)?.book?.filePath

    suspend fun exists(id: BookId): Boolean = dao.exists(id.value)

    /** Insert or replace (re-index); the chapter list is replaced atomically. */
    suspend fun upsert(book: Book, filePath: String, addedAtMillis: Long) =
        dao.upsertWithChapters(book.toEntity(filePath, addedAtMillis), book.chapters.map { it.toEntity(book.id) })

    suspend fun addedAt(id: BookId): Long? = dao.get(id.value)?.book?.addedAtMillis

    suspend fun setLanguage(id: BookId, language: BookLanguage) = dao.updateLanguage(id.value, language.tag)

    suspend fun delete(id: BookId) = dao.delete(id.value)
}
