package app.dinle.backup

import app.dinle.core.backup.Sha256
import app.dinle.data.db.BookEntity
import app.dinle.data.db.BookmarkEntity
import app.dinle.data.db.BookmarkKind
import app.dinle.data.db.ChapterEntity
import app.dinle.data.db.PositionEntity
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.data.db.ReadingSessionEntity

/** Room rows for the backup tests. Ids follow the app's rule: the hash's first 16 hex chars. */
object BackupFixtures {
    val HASH_A: String = Sha256.hex("book-a")
    val HASH_B: String = Sha256.hex("book-b")
    val ID_A: String = HASH_A.take(16)
    val ID_B: String = HASH_B.take(16)

    fun book(
        hash: String?,
        id: String = hash?.take(16) ?: "ffffffffffffffff",
        title: String = "Kuyucaklı Yusuf",
        addedAt: Long = 1_000,
        estimatedChars: Long = 150,
        status: String = "READING",
        epubMissing: Boolean = false,
        filePath: String = "/books/$id.epub",
    ): BookEntity = BookEntity(
        id = id, title = title, author = "Sabahattin Ali", languageTag = "tr", coverPath = "/covers/$id.jpg",
        textVersion = 3, filePath = filePath, addedAtMillis = addedAt, estimatedChars = estimatedChars,
        finishedAtEpochMs = null, shelfStatus = status, contentHash = hash, epubMissing = epubMissing,
    )

    fun chapters(bookId: String): List<ChapterEntity> = listOf(
        ChapterEntity(bookId, 0, "c1.xhtml", "Bir", 100, 0),
        ChapterEntity(bookId, 1, "c2.xhtml", "İki", 50, 100),
    )

    fun position(bookId: String, chapter: Int = 1, offset: Int = 20, updatedAt: Long = 5_000): PositionEntity =
        PositionEntity(bookId, chapter, offset, "TTS", updatedAt)

    fun bookmark(
        bookId: String?,
        id: Long = 0,
        quote: Boolean = true,
        note: String? = "not",
        updatedAt: Long = 2_000,
    ): BookmarkEntity = BookmarkEntity(
        id = id, bookId = bookId, bookTitleSnapshot = "Kuyucaklı Yusuf", chapterIndex = 1, sentenceIndex = 4,
        charOffset = 20, chapterTitleSnapshot = "İki", sentenceText = "Yusuf ırmağa baktı.",
        kind = if (quote) BookmarkKind.QUOTE else BookmarkKind.BOOKMARK, note = note,
        createdAtEpochMs = 1_500, updatedAtEpochMs = updatedAt,
    )

    fun session(bookId: String?, id: Long = 0, started: Long = 3_000, duration: Int = 60): ReadingSessionEntity =
        ReadingSessionEntity(id, bookId, "2026-12-09", started, duration, "LISTEN", "tr")

    fun rule(bookId: String?, id: Long = 0, source: String = "Dr.", createdAt: Long = 4_000): PronunciationRuleEntity =
        PronunciationRuleEntity(id, bookId, "tr", source, "Doktor", caseSensitive = false, enabled = true, createdAtEpochMs = createdAt)
}
