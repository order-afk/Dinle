package app.dinle.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** [BookmarkEntity.kind] values (v1.2 spec §2.1). */
object BookmarkKind {
    const val BOOKMARK: String = "BOOKMARK"
    const val QUOTE: String = "QUOTE"
}

/**
 * v1.2 (DB v3): a bookmark or a saved quote on one sentence. SET NULL: removing the book keeps the quote and its note
 * in the Journal, under [bookTitleSnapshot]. [charOffset] is the sentence's start in ChapterText.text: positions are
 * persisted as offsets (CLAUDE.md), so a jump survives re-segmentation; [sentenceIndex] is the index when saved.
 */
@Entity(
    tableName = "bookmarks",
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.SET_NULL)],
    indices = [
        Index("bookId"),
        Index("createdAtEpochMs"),
        Index(value = ["bookId", "chapterIndex", "sentenceIndex"]),
    ],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String?,
    val bookTitleSnapshot: String,
    val chapterIndex: Int,
    val sentenceIndex: Int,
    val charOffset: Int,
    val chapterTitleSnapshot: String?,
    val sentenceText: String,
    /** [BookmarkKind]. */
    val kind: String,
    val note: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
) {
    val isQuote: Boolean get() = kind == BookmarkKind.QUOTE
}

/**
 * v1.2 (DB v3): a pronunciation rule. [bookId] null = global for [language]; CASCADE: a book's own rules leave with it.
 */
@Entity(
    tableName = "pronunciation_rules",
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId"), Index("language")],
)
data class PronunciationRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String?,
    /** "tr" or "en". */
    val language: String,
    val sourceText: String,
    val replacementText: String,
    @ColumnInfo(defaultValue = "0") val caseSensitive: Boolean = false,
    @ColumnInfo(defaultValue = "1") val enabled: Boolean = true,
    val createdAtEpochMs: Long,
)
