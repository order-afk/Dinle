package app.dinle.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.Chapter
import app.dinle.core.model.PositionSource
import app.dinle.core.model.ReadingPosition

// Room mirrors of the locked contracts (PLAN §2.3). They stay in :app; mappers below convert.

// v1.3: contentHash is looked up on import (rehydration) and on restore (merge by hash), hence the index.
@Entity(tableName = "books", indices = [Index("contentHash")])
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String?,
    val languageTag: String,
    val coverPath: String?,
    val textVersion: Int,
    val filePath: String,            // app-private copy of the EPUB; ChapterText is derived from it
    val addedAtMillis: Long,
    // v1.1 (DB v2). Defaults match MIGRATION_1_2's ALTER TABLE statements, which Room checks on open.
    /** Book length for spines and time left; the sum of chapter lengths, 0 = unknown. */
    @ColumnInfo(defaultValue = "0") val estimatedChars: Long = 0,
    val finishedAtEpochMs: Long? = null,
    /** ShelfStatus.name. */
    @ColumnInfo(defaultValue = "UNREAD") val shelfStatus: String = "UNREAD",
    // v1.3 (DB v4). Defaults match MIGRATION_3_4's ALTER TABLE statements.
    /** Lowercase 64-hex SHA-256 of the EPUB; null until imported with v1.3 or backfilled (ContentHashBackfill). */
    @ColumnInfo(defaultValue = "NULL") val contentHash: String? = null,
    /** True for a book restored from a backup whose EPUB is not on this device yet (filePath is then ""). */
    @ColumnInfo(defaultValue = "0") val epubMissing: Boolean = false,
    // v1.5 (DB v5). Defaults match MIGRATION_4_5's ALTER TABLE statements.
    /** VoiceCastMode.name: INHERIT follows the global default. */
    @ColumnInfo(defaultValue = "INHERIT") val voiceCastMode: String = "INHERIT",
    /** CastStyle.name of the last analysis; null when none or nothing was found. */
    @ColumnInfo(defaultValue = "NULL") val castStyle: String? = null,
    /** Null follows the global default. */
    @ColumnInfo(defaultValue = "NULL") val skipDramaSpeakerCues: Boolean? = null,
    @ColumnInfo(defaultValue = "NULL") val castAnalyzedAt: Long? = null,
    /** BookCastAnalyzer.VERSION of the stored analysis; 0 = to be analysed. */
    @ColumnInfo(defaultValue = "0") val castAnalyzerVersion: Int = 0,
)

/** A book whose EPUB still has to be hashed (ContentHashBackfill). */
data class BookFileRow(val id: String, val filePath: String)

@Entity(
    tableName = "chapters",
    primaryKeys = ["bookId", "index"],
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
)
data class ChapterEntity(
    val bookId: String,
    val index: Int,
    val href: String,
    val title: String,
    val charCount: Int,
    val startCharInBook: Int,
)

@Entity(
    tableName = "positions",
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
)
data class PositionEntity(
    @PrimaryKey val bookId: String,
    val chapterIndex: Int,
    val charOffset: Int,
    val source: String,
    val updatedAtMillis: Long,
)

@Entity(tableName = "installed_models")
data class InstalledModelEntity(
    @PrimaryKey val id: String,      // directory name under filesDir/models/
    val kind: String,                // EngineKind.name
    val displayName: String,
    val dirPath: String,
    val languagesCsv: String,        // BookLanguage tags, e.g. "en,tr"
    val sizeBytes: Long,
    val sampleRate: Int,
    val voiceCount: Int,
    val licenseName: String,
    val installedAt: Long,
)

/** v1.1: one row per counted stretch of reading or listening on one local day (spec §3.3). */
@Entity(
    tableName = "reading_sessions",
    // SET NULL: removing a finished book keeps its minutes in the totals and the heatmap.
    foreignKeys = [ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("localDate"), Index("bookId")],
)
data class ReadingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String?,
    /** ISO yyyy-MM-dd in the phone's zone when the seconds were counted. */
    val localDate: String,
    val startedAtEpochMs: Long,
    val durationSec: Int,
    /** SessionMode.name: LISTEN or READ. */
    val mode: String,
    /** "tr", "en" or null. */
    val bookLanguage: String?,
)

/** v1.1: a user's custom shelf. Names are unique ignoring case (NOCASE here, Turkish-aware in ShelfRepository). */
@Entity(tableName = "shelves", indices = [Index(value = ["name"], unique = true)])
data class ShelfEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    val sortOrder: Int,
    val createdAtEpochMs: Long,
)

/** v1.1: which shelves a book is on (many to many). Deleting either side removes the link. */
@Entity(
    tableName = "book_shelf_cross_ref",
    primaryKeys = ["bookId", "shelfId"],
    foreignKeys = [
        ForeignKey(BookEntity::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ShelfEntity::class, ["id"], ["shelfId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("shelfId")],
)
data class BookShelfCrossRef(val bookId: String, val shelfId: Long)

/** Sum of seconds per local date, for the heatmap and the streak. */
data class DayTotalRow(val localDate: String, val seconds: Long)

/** Sum of seconds per mode and language over a date range, for the Journal's breakdown bars. */
data class BreakdownRow(val mode: String, val bookLanguage: String?, val seconds: Long)

data class BookWithChapters(
    @Embedded val book: BookEntity,
    @Relation(parentColumn = "id", entityColumn = "bookId") val chapters: List<ChapterEntity>,
)

fun BookWithChapters.toBook(): Book = Book(
    id = BookId(book.id),
    title = book.title,
    author = book.author,
    language = BookLanguage.fromTag(book.languageTag) ?: BookLanguage.EN,
    chapters = chapters.sortedBy { it.index }.map { it.toChapter() },
    coverPath = book.coverPath,
    textVersion = book.textVersion,
)

fun ChapterEntity.toChapter(): Chapter = Chapter(index, href, title, charCount, startCharInBook)

/** v1.1 columns other than [BookEntity.estimatedChars] are user state: the repository carries them over on re-index. */
fun Book.toEntity(filePath: String, addedAtMillis: Long): BookEntity = BookEntity(
    id.value, title, author, language.tag, coverPath, textVersion, filePath, addedAtMillis,
    estimatedChars = totalChars.toLong(),
)

fun Chapter.toEntity(bookId: BookId): ChapterEntity =
    ChapterEntity(bookId.value, index, href, title, charCount, startCharInBook)

fun PositionEntity.toPosition(): ReadingPosition = ReadingPosition(
    bookId = BookId(bookId),
    chapterIndex = chapterIndex,
    charOffset = charOffset,
    source = PositionSource.entries.firstOrNull { it.name == source } ?: PositionSource.MANUAL,
    updatedAtMillis = updatedAtMillis,
)

fun ReadingPosition.toEntity(): PositionEntity =
    PositionEntity(bookId.value, chapterIndex, charOffset, source.name, updatedAtMillis)
