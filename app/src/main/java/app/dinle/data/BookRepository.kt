package app.dinle.data

import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.data.db.BookDao
import app.dinle.data.db.toBook
import app.dinle.data.db.toEntity
import app.dinle.data.repository.LibraryBook
import app.dinle.domain.library.ShelfStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class BookRepository(private val dao: BookDao) {
    fun observeBooks(): Flow<List<Book>> = dao.observeAll().map { rows -> rows.map { it.toBook() } }

    /** v1.1: books with their shelf state, newest first. [memberships] is ShelfRepository.observeMemberships(). */
    fun observeLibrary(memberships: Flow<Map<BookId, Set<Long>>>): Flow<List<LibraryBook>> =
        combine(dao.observeAll(), memberships) { rows, shelves ->
            rows.map { row ->
                val book = row.toBook()
                LibraryBook(
                    book = book,
                    // Lazy fallback for a row the migration or an import left at 0: the chapters already know.
                    estimatedChars = row.book.estimatedChars.takeIf { it > 0 } ?: book.totalChars.toLong(),
                    status = ShelfStatus.fromStored(row.book.shelfStatus),
                    finishedAtEpochMs = row.book.finishedAtEpochMs,
                    addedAtMillis = row.book.addedAtMillis,
                    shelfIds = shelves[book.id].orEmpty(),
                )
            }
        }

    suspend fun book(id: BookId): Book? = dao.get(id.value)?.toBook()

    /** App-private EPUB copy; every ChapterText is derived from it. */
    suspend fun filePath(id: BookId): String? = dao.get(id.value)?.book?.filePath

    suspend fun exists(id: BookId): Boolean = dao.exists(id.value)

    /**
     * Insert or replace (re-index); the chapter list is replaced atomically. The v1.1 shelf state (status, finished
     * time) is the user's, so a re-index keeps it; the length is recomputed from the new chapters.
     */
    suspend fun upsert(book: Book, filePath: String, addedAtMillis: Long) {
        val previous = dao.get(book.id.value)?.book
        val entity = book.toEntity(filePath, addedAtMillis).let { fresh ->
            if (previous == null) fresh else fresh.copy(shelfStatus = previous.shelfStatus, finishedAtEpochMs = previous.finishedAtEpochMs)
        }
        dao.upsertWithChapters(entity, book.chapters.map { it.toEntity(book.id) })
    }

    suspend fun addedAt(id: BookId): Long? = dao.get(id.value)?.book?.addedAtMillis

    suspend fun setLanguage(id: BookId, language: BookLanguage) = dao.updateLanguage(id.value, language.tag)

    /** FINISHED stamps [atMillis]; any other status clears the finished time. */
    suspend fun setStatus(id: BookId, status: ShelfStatus, atMillis: Long = System.currentTimeMillis()) =
        dao.updateStatus(id.value, status.name, if (status == ShelfStatus.FINISHED) atMillis else null)

    suspend fun status(id: BookId): ShelfStatus? = dao.get(id.value)?.book?.shelfStatus?.let(ShelfStatus::fromStored)

    suspend fun delete(id: BookId) = dao.delete(id.value)
}
