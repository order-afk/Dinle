package app.dinle.backup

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

/** In-memory tables with Room's conflict behaviour (IGNORE on ids, NOCASE shelf names, autoincrement ids). */
class FakeRestoreWriter(initial: RoomRows = RoomRows()) : RestoreWriter {
    val books = initial.books.toMutableList()
    val chapters = initial.chapters.toMutableList()
    val positions = initial.positions.associateBy { it.bookId }.toMutableMap()
    val shelves = initial.shelves.toMutableList()
    val bookShelves = initial.bookShelves.toMutableSet()
    val bookmarks = initial.bookmarks.toMutableList()
    val sessions = initial.sessions.toMutableList()
    val rules = initial.rules.toMutableList()
    val characters = initial.lockedCharacters.toMutableList()

    fun rows(): RoomRows = RoomRows(
        books.toList(), chapters.toList(), positions.values.toList(), shelves.toList(), bookShelves.toList(),
        bookmarks.toList(), sessions.toList(), rules.toList(), characters.filter { it.isUserLocked },
    )

    private fun <T> nextId(rows: List<T>, id: (T) -> Long): Long = (rows.maxOfOrNull(id) ?: 0L) + 1

    override suspend fun insertBook(book: BookEntity): Boolean {
        if (books.any { it.id == book.id }) return false
        books += book
        return true
    }

    override suspend fun insertChapters(chapters: List<ChapterEntity>) {
        chapters.filter { c -> this.chapters.none { it.bookId == c.bookId && it.index == c.index } }.forEach { this.chapters += it }
    }

    override suspend fun upsertPosition(position: PositionEntity) {
        positions[position.bookId] = position
    }

    override suspend fun updateBookAddedAt(bookId: String, addedAtMillis: Long) =
        updateBook(bookId) { it.copy(addedAtMillis = addedAtMillis) }

    override suspend fun updateBookState(bookId: String, shelfStatus: String, finishedAtEpochMs: Long?) =
        updateBook(bookId) { it.copy(shelfStatus = shelfStatus, finishedAtEpochMs = finishedAtEpochMs) }

    private fun updateBook(id: String, f: (BookEntity) -> BookEntity) {
        val i = books.indexOfFirst { it.id == id }
        if (i >= 0) books[i] = f(books[i])
    }

    override suspend fun bookIdForHash(contentHash: String): String? = books.firstOrNull { it.contentHash == contentHash }?.id

    override suspend fun nextShelfSortOrder(): Int = (shelves.maxOfOrNull { it.sortOrder } ?: -1) + 1

    override suspend fun insertShelf(shelf: ShelfEntity): Boolean {
        if (shelves.any { it.name.equals(shelf.name, ignoreCase = true) }) return false
        shelves += shelf.copy(id = nextId(shelves) { it.id })
        return true
    }

    override suspend fun shelfIdForName(name: String): Long? = shelves.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id

    override suspend fun insertBookShelf(ref: BookShelfCrossRef) {
        bookShelves += ref
    }

    override suspend fun insertBookmark(bookmark: BookmarkEntity) {
        bookmarks += bookmark.copy(id = nextId(bookmarks) { it.id })
    }

    override suspend fun updateBookmarkNote(id: Long, note: String?, updatedAtEpochMs: Long) {
        val i = bookmarks.indexOfFirst { it.id == id }
        bookmarks[i] = bookmarks[i].copy(note = note, updatedAtEpochMs = updatedAtEpochMs)
    }

    override suspend fun insertSession(session: ReadingSessionEntity) {
        sessions += session.copy(id = nextId(sessions) { it.id })
    }

    override suspend fun updateSessionDuration(id: Long, durationSec: Int) {
        val i = sessions.indexOfFirst { it.id == id }
        sessions[i] = sessions[i].copy(durationSec = durationSec)
    }

    override suspend fun insertRule(rule: PronunciationRuleEntity) {
        rules += rule.copy(id = nextId(rules) { it.id })
    }

    override suspend fun updateRule(id: Long, replacement: String, enabled: Boolean, updatedAtEpochMs: Long) {
        val i = rules.indexOfFirst { it.id == id }
        rules[i] = rules[i].copy(replacementText = replacement, enabled = enabled, createdAtEpochMs = updatedAtEpochMs)
    }

    override suspend fun castSettings(bookId: String): CastSettingsRow? =
        books.firstOrNull { it.id == bookId }?.let { CastSettingsRow(it.languageTag, it.voiceCastMode, it.skipDramaSpeakerCues) }

    override suspend fun lockedCharacters(bookId: String): List<BookCharacterEntity> =
        characters.filter { it.bookId == bookId && it.isUserLocked }

    override suspend fun setCastMode(bookId: String, mode: String) = updateBook(bookId) { it.copy(voiceCastMode = mode) }

    override suspend fun setCastSkip(bookId: String, skip: Boolean?) = updateBook(bookId) { it.copy(skipDramaSpeakerCues = skip) }

    override suspend fun insertCharacter(row: BookCharacterEntity) {
        characters += row.copy(id = nextId(characters) { it.id })
    }

    override suspend fun markCastStale(bookId: String) = updateBook(bookId) { it.copy(castAnalyzerVersion = 0) }
}
