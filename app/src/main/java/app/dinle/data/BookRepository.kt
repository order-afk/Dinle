package app.dinle.data

import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.data.db.BookDao
import app.dinle.data.db.toBook
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class BookRepository(private val dao: BookDao) {
    fun observeBooks(): Flow<List<Book>> = dao.observeAll().map { rows -> rows.map { it.toBook() } }

    suspend fun book(id: BookId): Book? = dao.get(id.value)?.toBook()

    suspend fun delete(id: BookId) = dao.delete(id.value)
}
