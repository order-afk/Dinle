package app.dinle.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** [BookCharacterEntity.role] values (v1.5.0 spec §3.1). */
object CastRole {
    const val NARRATOR: String = "NARRATOR"
    const val CHARACTER: String = "CHARACTER"
}

/**
 * v1.5 (DB v5): one voice of a book's cast. Detected characters are rewritten by every analysis; a row with
 * [isUserLocked] (a voice the user chose, a merge, a restored backup lock) survives re-analysis and re-indexing.
 * The narrator row exists only when the user locked a narrator voice; [assignedVoiceId] is null for an unlocked one.
 */
@Entity(
    tableName = "book_characters",
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")],
)
data class BookCharacterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    val canonicalName: String,
    /** A JSON array of merged names, e.g. `["darcy"]`. */
    @ColumnInfo(defaultValue = "[]") val aliasesJson: String = "[]",
    /** [CastRole]. */
    val role: String,
    /** VoiceGender.name. */
    val gender: String,
    /** VoiceAgeTone.name. */
    val ageTone: String,
    val assignedVoiceId: Int?,
    val utteranceCount: Int,
    val isUserLocked: Boolean,
)

/**
 * v1.5 (DB v5): who says [spanStart, spanEnd) of one sentence (display offsets into ChapterText.text). [characterId]
 * has no foreign key: a merge re-points spans in the same transaction, and every write replaces a book's spans whole.
 */
@Entity(
    tableName = "book_speaker_spans",
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["bookId", "chapterIndex", "sentenceIndex"])],
)
data class SpeakerSpanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    val chapterIndex: Int,
    val sentenceIndex: Int,
    val spanStart: Int,
    val spanEnd: Int,
    val characterId: Long,
    val isSpeakerCue: Boolean,
)

/** The cast columns of `books`. */
data class BookCastRow(
    val id: String,
    val languageTag: String,
    val voiceCastMode: String,
    val castStyle: String?,
    val skipDramaSpeakerCues: Boolean?,
    val castAnalyzedAt: Long?,
    val castAnalyzerVersion: Int,
    val contentHash: String?,
)

/** A book the cast backfill still has to analyse. */
data class CastPendingRow(val id: String, val filePath: String)
