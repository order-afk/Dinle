package app.dinle.data.cast

import app.dinle.data.db.BookCastRow
import app.dinle.data.db.BookCharacterEntity
import app.dinle.data.db.CastDao
import app.dinle.data.db.CastPendingRow
import app.dinle.data.db.SpeakerSpanEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** In-memory `books` cast columns, `book_characters` and `book_speaker_spans`; the default methods are CastDao's own. */
class FakeCastDao : CastDao {
    data class Book(val row: BookCastRow, val filePath: String = "/b.epub", val epubMissing: Boolean = false, val addedAt: Long = 0)

    val books = MutableStateFlow<Map<String, Book>>(emptyMap())
    val characters = MutableStateFlow<List<BookCharacterEntity>>(emptyList())
    val spans = mutableListOf<SpeakerSpanEntity>()
    private var nextCharacterId = 1L
    private var nextSpanId = 1L

    fun addBook(id: String, language: String = "en", epubMissing: Boolean = false) {
        books.value = books.value + (id to Book(BookCastRow(id, language, "INHERIT", null, null, null, 0, null), epubMissing = epubMissing, filePath = if (epubMissing) "" else "/$id.epub"))
    }

    private fun updateBook(id: String, f: (BookCastRow) -> BookCastRow) {
        val b = books.value[id] ?: return
        books.value = books.value + (id to b.copy(row = f(b.row)))
    }

    override suspend fun bookCast(bookId: String): BookCastRow? = books.value[bookId]?.row
    override fun observeBookCast(bookId: String): Flow<BookCastRow?> = books.map { it[bookId]?.row }
    override suspend fun characters(bookId: String): List<BookCharacterEntity> =
        characters.value.filter { it.bookId == bookId }.sortedWith(compareByDescending<BookCharacterEntity> { it.utteranceCount }.thenBy { it.id })
    override fun observeCharacters(bookId: String): Flow<List<BookCharacterEntity>> = characters.map { all -> all.filter { it.bookId == bookId } }
    override suspend fun spans(bookId: String): List<SpeakerSpanEntity> =
        spans.filter { it.bookId == bookId }.sortedWith(compareBy({ it.chapterIndex }, { it.sentenceIndex }, { it.spanStart }))
    override suspend fun booksNeedingAnalysis(version: Int): List<CastPendingRow> =
        books.value.values.filter { it.row.castAnalyzerVersion < version && !it.epubMissing && it.filePath.isNotEmpty() }
            .sortedByDescending { it.addedAt }.map { CastPendingRow(it.row.id, it.filePath) }

    override suspend fun insertCharacters(rows: List<BookCharacterEntity>): List<Long> = rows.map { insertCharacter(it) }
    override suspend fun insertCharacter(row: BookCharacterEntity): Long {
        val id = nextCharacterId++
        characters.value = characters.value + row.copy(id = id)
        return id
    }
    override suspend fun updateCharacter(row: BookCharacterEntity) {
        characters.value = characters.value.map { if (it.id == row.id) row else it }
    }
    override suspend fun insertSpans(rows: List<SpeakerSpanEntity>) {
        rows.forEach { spans += it.copy(id = nextSpanId++) }
    }
    override suspend fun deleteSpans(bookId: String) {
        spans.removeAll { it.bookId == bookId }
    }
    override suspend fun deleteDetectedCharacters(bookId: String) {
        characters.value = characters.value.filterNot { it.bookId == bookId && !it.isUserLocked }
    }
    override suspend fun deleteAllCharacters(bookId: String) {
        characters.value = characters.value.filterNot { it.bookId == bookId }
    }
    override suspend fun deleteCharacter(id: Long) {
        characters.value = characters.value.filterNot { it.id == id }
    }
    override suspend fun repointSpans(bookId: String, from: Long, to: Long) {
        spans.replaceAll { if (it.bookId == bookId && it.characterId == from) it.copy(characterId = to) else it }
    }
    override suspend fun lockVoice(id: Long, voiceId: Int) {
        characters.value = characters.value.map { if (it.id == id) it.copy(assignedVoiceId = voiceId, isUserLocked = true) else it }
    }
    override suspend fun setAnalysis(bookId: String, style: String?, analyzedAt: Long?, version: Int) =
        updateBook(bookId) { it.copy(castStyle = style, castAnalyzedAt = analyzedAt, castAnalyzerVersion = version) }
    override suspend fun setMode(bookId: String, mode: String) = updateBook(bookId) { it.copy(voiceCastMode = mode) }
    override suspend fun setSkip(bookId: String, skip: Boolean?) = updateBook(bookId) { it.copy(skipDramaSpeakerCues = skip) }
}
