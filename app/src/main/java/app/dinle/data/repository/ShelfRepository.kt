package app.dinle.data.repository

import app.dinle.core.model.BookId
import app.dinle.data.db.ShelfDao
import app.dinle.data.db.ShelfEntity
import app.dinle.domain.library.ShelfFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Custom shelves and book membership (v1.1 spec §3.3). Names are trimmed and unique ignoring case, Turkish-aware. */
class ShelfRepository(private val dao: ShelfDao, private val clock: () -> Long = System::currentTimeMillis) {
    /** Name checks and writes are serialised, so two quick taps cannot create the same shelf twice. */
    private val lock = Mutex()

    fun observeShelves(): Flow<List<Shelf>> = dao.observeAll().map { rows -> rows.map { Shelf(it.id, it.name, it.sortOrder) } }

    /** Shelf ids per book; books on no shelf are absent. */
    fun observeMemberships(): Flow<Map<BookId, Set<Long>>> = dao.observeMemberships().map { refs ->
        refs.groupBy({ BookId(it.bookId) }, { it.shelfId }).mapValues { it.value.toSet() }
    }

    suspend fun create(name: String): ShelfResult = lock.withLock {
        val trimmed = name.trim()
        when {
            trimmed.isEmpty() -> ShelfResult.Blank
            taken(trimmed, exceptId = null) -> ShelfResult.Duplicate
            else -> {
                val id = dao.insert(ShelfEntity(name = trimmed, sortOrder = dao.nextSortOrder(), createdAtEpochMs = clock()))
                if (id == -1L) ShelfResult.Duplicate else ShelfResult.Ok(id)
            }
        }
    }

    suspend fun rename(id: Long, name: String): ShelfResult = lock.withLock {
        val trimmed = name.trim()
        when {
            trimmed.isEmpty() -> ShelfResult.Blank
            taken(trimmed, exceptId = id) -> ShelfResult.Duplicate
            else -> {
                dao.rename(id, trimmed)
                ShelfResult.Ok(id)
            }
        }
    }

    /** Books stay in the library; only the shelf and its links go (ON DELETE CASCADE). */
    suspend fun delete(id: Long) = lock.withLock { dao.delete(id) }

    suspend fun setBookShelves(bookId: BookId, shelfIds: Set<Long>) = dao.setBookShelves(bookId.value, shelfIds)

    private suspend fun taken(name: String, exceptId: Long?): Boolean {
        val key = ShelfFilter.fold(name)
        return dao.all().any { it.id != exceptId && ShelfFilter.fold(it.name) == key }
    }
}
