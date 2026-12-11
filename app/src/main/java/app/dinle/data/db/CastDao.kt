package app.dinle.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** A character row with the analysis key it was written under, so spans can point at its id once inserted. */
data class KeyedCharacter(val key: String, val row: BookCharacterEntity)

/** A span by character key; [CastDao.replaceAnalysis] resolves the key to a row id. */
data class KeyedSpan(
    val chapterIndex: Int,
    val sentenceIndex: Int,
    val start: Int,
    val end: Int,
    val characterKey: String,
    val isSpeakerCue: Boolean,
)

/**
 * v1.5 (DB v5) voice cast reads and writes. The multi-step writes are default methods over the primitives, so a JVM
 * test's fake gets the same orchestration; Room wraps each in one transaction.
 */
@Dao
interface CastDao {
    @Query(
        "SELECT id, languageTag, voiceCastMode, castStyle, skipDramaSpeakerCues, castAnalyzedAt, castAnalyzerVersion, " +
            "contentHash FROM books WHERE id = :bookId",
    )
    suspend fun bookCast(bookId: String): BookCastRow?

    @Query(
        "SELECT id, languageTag, voiceCastMode, castStyle, skipDramaSpeakerCues, castAnalyzedAt, castAnalyzerVersion, " +
            "contentHash FROM books WHERE id = :bookId",
    )
    fun observeBookCast(bookId: String): Flow<BookCastRow?>

    @Query("SELECT * FROM book_characters WHERE bookId = :bookId ORDER BY utteranceCount DESC, id")
    suspend fun characters(bookId: String): List<BookCharacterEntity>

    @Query("SELECT * FROM book_characters WHERE bookId = :bookId ORDER BY utteranceCount DESC, id")
    fun observeCharacters(bookId: String): Flow<List<BookCharacterEntity>>

    @Query("SELECT * FROM book_speaker_spans WHERE bookId = :bookId ORDER BY chapterIndex, sentenceIndex, spanStart")
    suspend fun spans(bookId: String): List<SpeakerSpanEntity>

    /** Books with an EPUB on this phone whose stored analysis is older than [version] (or missing). */
    @Query("SELECT id, filePath FROM books WHERE castAnalyzerVersion < :version AND epubMissing = 0 AND filePath != '' ORDER BY addedAtMillis DESC")
    suspend fun booksNeedingAnalysis(version: Int): List<CastPendingRow>

    @Insert
    suspend fun insertCharacters(rows: List<BookCharacterEntity>): List<Long>

    @Insert
    suspend fun insertCharacter(row: BookCharacterEntity): Long

    @Update
    suspend fun updateCharacter(row: BookCharacterEntity)

    @Insert
    suspend fun insertSpans(rows: List<SpeakerSpanEntity>)

    @Query("DELETE FROM book_speaker_spans WHERE bookId = :bookId")
    suspend fun deleteSpans(bookId: String)

    @Query("DELETE FROM book_characters WHERE bookId = :bookId AND isUserLocked = 0")
    suspend fun deleteDetectedCharacters(bookId: String)

    @Query("DELETE FROM book_characters WHERE bookId = :bookId")
    suspend fun deleteAllCharacters(bookId: String)

    @Query("DELETE FROM book_characters WHERE id = :id")
    suspend fun deleteCharacter(id: Long)

    @Query("UPDATE book_speaker_spans SET characterId = :to WHERE bookId = :bookId AND characterId = :from")
    suspend fun repointSpans(bookId: String, from: Long, to: Long)

    @Query("UPDATE book_characters SET assignedVoiceId = :voiceId, isUserLocked = 1 WHERE id = :id")
    suspend fun lockVoice(id: Long, voiceId: Int)

    @Query("UPDATE books SET castStyle = :style, castAnalyzedAt = :analyzedAt, castAnalyzerVersion = :version WHERE id = :bookId")
    suspend fun setAnalysis(bookId: String, style: String?, analyzedAt: Long?, version: Int)

    @Query("UPDATE books SET voiceCastMode = :mode WHERE id = :bookId")
    suspend fun setMode(bookId: String, mode: String)

    @Query("UPDATE books SET skipDramaSpeakerCues = :skip WHERE id = :bookId")
    suspend fun setSkip(bookId: String, skip: Boolean?)

    /**
     * Writes one finished analysis: the book's spans and detected characters are replaced, locked rows (id != 0 in
     * [characters]) are updated in place, and the spans point at the rows' ids.
     */
    @Transaction
    suspend fun replaceAnalysis(
        bookId: String,
        characters: List<KeyedCharacter>,
        spans: List<KeyedSpan>,
        style: String?,
        analyzedAt: Long,
        version: Int,
    ) {
        deleteSpans(bookId)
        deleteDetectedCharacters(bookId)
        val ids = HashMap<String, Long>()
        val fresh = ArrayList<KeyedCharacter>()
        for (c in characters) {
            if (c.row.id != 0L) {
                updateCharacter(c.row)
                ids[c.key] = c.row.id
            } else {
                fresh += c
            }
        }
        insertCharacters(fresh.map { it.row }).forEachIndexed { i, id -> ids[fresh[i].key] = id }
        insertSpans(
            spans.mapNotNull { s ->
                val id = ids[s.characterKey] ?: return@mapNotNull null
                SpeakerSpanEntity(0, bookId, s.chapterIndex, s.sentenceIndex, s.start, s.end, id, s.isSpeakerCue)
            },
        )
        setAnalysis(bookId, style, analyzedAt, version)
    }

    /** Folds [from] into [into]: its lines, its names and its count; [into] becomes a lock so re-analysis keeps it. */
    @Transaction
    suspend fun merge(bookId: String, from: BookCharacterEntity, into: BookCharacterEntity) {
        repointSpans(bookId, from.id, into.id)
        updateCharacter(into)
        deleteCharacter(from.id)
    }

    /** Back to a fresh book: no cast, no choices; the backfill analyses it again. */
    @Transaction
    suspend fun resetCast(bookId: String) {
        deleteSpans(bookId)
        deleteAllCharacters(bookId)
        setMode(bookId, "INHERIT")
        setSkip(bookId, null)
        setAnalysis(bookId, null, null, 0)
    }

    /** A narrator lock: one NARRATOR row per book, replaced; null voice removes it (the narrator follows the default). */
    @Transaction
    suspend fun setNarratorVoice(bookId: String, voiceId: Int?) {
        val existing = characters(bookId).filter { it.role == CastRole.NARRATOR }
        existing.forEach { deleteCharacter(it.id) }
        if (voiceId != null) {
            insertCharacter(
                BookCharacterEntity(
                    bookId = bookId, canonicalName = "", role = CastRole.NARRATOR, gender = "UNKNOWN", ageTone = "ADULT",
                    assignedVoiceId = voiceId, utteranceCount = 0, isUserLocked = true,
                ),
            )
        }
    }
}
