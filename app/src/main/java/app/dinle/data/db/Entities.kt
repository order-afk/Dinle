package app.dinle.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.Relation
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.Chapter
import app.dinle.core.model.PositionSource
import app.dinle.core.model.ReadingPosition

// Room mirrors of the locked contracts (PLAN §2.3). They stay in :app; mappers below convert.

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String?,
    val languageTag: String,
    val coverPath: String?,
    val textVersion: Int,
    val filePath: String,            // app-private copy of the EPUB; ChapterText is derived from it
    val addedAtMillis: Long,
)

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

fun Book.toEntity(filePath: String, addedAtMillis: Long): BookEntity =
    BookEntity(id.value, title, author, language.tag, coverPath, textVersion, filePath, addedAtMillis)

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
