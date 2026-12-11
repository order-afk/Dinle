package app.dinle.data

import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.data.db.BookDao
import app.dinle.data.db.BookFileRow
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
                    epubMissing = row.book.epubMissing,
                )
            }
        }

    suspend fun book(id: BookId): Book? = dao.get(id.value)?.toBook()

    /** App-private EPUB copy; every ChapterText is derived from it. */
    /** Null for a pending book too: its filePath is "" and must never be read as a file. */
    suspend fun filePath(id: BookId): String? = dao.get(id.value)?.book?.filePath?.takeIf { it.isNotEmpty() }

    suspend fun exists(id: BookId): Boolean = dao.exists(id.value)

    /**
     * Insert or replace (re-index) a book whose EPUB is at [filePath]; the chapter list is replaced atomically. The
     * v1.1 shelf state (status, finished time) is the user's, so a re-index keeps it; the length is recomputed from the
     * new chapters. v1.3: [contentHash] is set by a fresh import; null keeps the stored one (re-index). The file is
     * there, so the row is never pending afterwards. A pending row is rehydrated with [rehydrate], not this.
     */
    suspend fun upsert(book: Book, filePath: String, addedAtMillis: Long, contentHash: String? = null) {
        val previous = dao.get(book.id.value)?.book
        val entity = book.toEntity(filePath, addedAtMillis).let { fresh ->
            if (previous == null) {
                fresh.copy(contentHash = contentHash)
            } else {
                fresh.copy(
                    shelfStatus = previous.shelfStatus,
                    finishedAtEpochMs = previous.finishedAtEpochMs,
                    contentHash = contentHash ?: previous.contentHash,
                    // v1.5: the cast choices are the user's; the analysis itself is redone (upsertWithChapters).
                    voiceCastMode = previous.voiceCastMode,
                    skipDramaSpeakerCues = previous.skipDramaSpeakerCues,
                )
            }
        }
        dao.upsertWithChapters(entity, book.chapters.map { it.toEntity(book.id) })
    }

    /**
     * v1.3 spec §3.3: links a pending book to its EPUB at [filePath]. Only what comes from the file changes ([fresh]'s
     * chapters, cover, text version and length); the id, title, author, language and shelf state stay the user's.
     */
    suspend fun rehydrate(fresh: Book, filePath: String, contentHash: String) {
        require(filePath.isNotEmpty()) { "rehydrate needs a real file" }
        dao.rehydrate(
            id = fresh.id.value,
            filePath = filePath,
            coverPath = fresh.coverPath,
            textVersion = fresh.textVersion,
            estimatedChars = fresh.totalChars.toLong(),
            contentHash = contentHash,
            chapters = fresh.chapters.map { it.toEntity(fresh.id) },
        )
    }

    /** v1.3: true for a pending book (restored, EPUB not here yet); null when there is no such book. */
    suspend fun isEpubMissing(id: BookId): Boolean? = dao.isEpubMissing(id.value)

    /** v1.3: the book whose EPUB has this 64-hex SHA-256, if any. */
    suspend fun findByContentHash(contentHash: String): BookId? = dao.findByContentHash(contentHash)?.let { BookId(it.id) }

    /** v1.3: the stored 64-hex SHA-256, or null (not hashed yet, or no such book). */
    suspend fun contentHash(id: BookId): String? = dao.get(id.value)?.book?.contentHash

    /** v1.3: rows ContentHashBackfill still has to hash. */
    suspend fun booksNeedingHash(): List<BookFileRow> = dao.booksNeedingHash()

    suspend fun setContentHash(id: BookId, contentHash: String) = dao.setContentHash(id.value, contentHash)

    suspend fun addedAt(id: BookId): Long? = dao.get(id.value)?.book?.addedAtMillis

    /** v1.5: also clears the voice cast analysis (segments and name keys depend on the language); locks stay. */
    suspend fun setLanguage(id: BookId, language: BookLanguage) = dao.updateLanguageClearingCast(id.value, language.tag)

    /** FINISHED stamps [atMillis]; any other status clears the finished time. */
    suspend fun setStatus(id: BookId, status: ShelfStatus, atMillis: Long = System.currentTimeMillis()) =
        dao.updateStatus(id.value, status.name, if (status == ShelfStatus.FINISHED) atMillis else null)

    suspend fun status(id: BookId): ShelfStatus? = dao.get(id.value)?.book?.shelfStatus?.let(ShelfStatus::fromStored)

    suspend fun delete(id: BookId) = dao.delete(id.value)
}
