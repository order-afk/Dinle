package app.dinle.backup

import app.dinle.core.backup.BackupBook
import app.dinle.core.backup.BackupBookCast
import app.dinle.core.backup.BackupCastCharacter
import app.dinle.core.backup.BackupCastFormat
import app.dinle.core.backup.BackupBookShelf
import app.dinle.core.backup.BackupBookmark
import app.dinle.core.backup.BackupChapter
import app.dinle.core.backup.BackupCustomFont
import app.dinle.core.backup.BackupData
import app.dinle.core.backup.BackupPreferences
import app.dinle.core.backup.BackupPronunciationRule
import app.dinle.core.backup.BackupReaderPreferences
import app.dinle.core.backup.BackupReadingSession
import app.dinle.core.backup.BackupShelf
import app.dinle.core.backup.Local
import app.dinle.core.backup.LocalSnapshot
import app.dinle.data.cast.CastAliases
import app.dinle.data.db.BackupDao
import app.dinle.data.db.BookCharacterEntity
import app.dinle.data.db.CastRole
import app.dinle.data.db.BookEntity
import app.dinle.data.db.BookShelfCrossRef
import app.dinle.data.db.BookmarkEntity
import app.dinle.data.db.BookmarkKind
import app.dinle.data.db.ChapterEntity
import app.dinle.data.db.PositionEntity
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.data.db.ReadingSessionEntity
import app.dinle.data.db.ShelfEntity

/** Every row a backup is made from, read in one go so the mappers below stay pure. */
data class RoomRows(
    val books: List<BookEntity> = emptyList(),
    val chapters: List<ChapterEntity> = emptyList(),
    val positions: List<PositionEntity> = emptyList(),
    val shelves: List<ShelfEntity> = emptyList(),
    val bookShelves: List<BookShelfCrossRef> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val sessions: List<ReadingSessionEntity> = emptyList(),
    val rules: List<PronunciationRuleEntity> = emptyList(),
    /** v1.5: locked cast rows only (the detected cast is rebuilt from the EPUB, never exported). */
    val lockedCharacters: List<BookCharacterEntity> = emptyList(),
)

suspend fun BackupDao.readRows(): RoomRows = RoomRows(
    books = books(),
    chapters = chapters(),
    positions = positions(),
    shelves = shelves(),
    bookShelves = bookShelves(),
    bookmarks = bookmarks(),
    sessions = sessions(),
    rules = rules(),
    lockedCharacters = lockedCharacters(),
)

/** The export payload plus how many books were left out for want of a hash. */
data class SnapshotResult(val data: BackupData, val skippedBooks: Int)

/**
 * Room rows → backup DTOs (plan §2). The same mapping serves export ([toBackupData]) and the merge's view of this
 * phone ([toLocalSnapshot]), so a file exported here and restored here plans to nothing.
 */
object BackupSnapshot {

    /**
     * [readerPreferences] and [customFonts] are v1.4's (spec §7.1); left at their defaults the payload is exactly
     * v1.3's, byte for byte.
     */
    fun toBackupData(
        rows: RoomRows,
        preferences: BackupPreferences?,
        readerPreferences: BackupReaderPreferences? = null,
        customFonts: List<BackupCustomFont> = emptyList(),
    ): SnapshotResult {
        val m = Mapped(rows)
        return SnapshotResult(
            data = BackupData(
                books = m.books,
                shelves = m.shelves.map { it.value },
                bookShelves = m.bookShelves,
                bookmarks = m.bookmarks.map { it.value },
                readingSessions = m.sessions.map { it.value },
                pronunciationRules = m.rules.map { it.value },
                preferences = preferences,
                readerPreferences = readerPreferences,
                customFonts = customFonts,
                bookCasts = m.bookCasts,
            ),
            skippedBooks = rows.books.count { it.contentHash == null },
        )
    }

    fun toLocalSnapshot(rows: RoomRows): LocalSnapshot {
        val m = Mapped(rows)
        return LocalSnapshot(
            books = m.books,
            shelves = m.shelves,
            bookShelves = m.bookShelves,
            bookmarks = m.bookmarks,
            sessions = m.sessions,
            rules = m.rules,
        )
    }

    /** (startCharInBook + charOffset) / length, clamped to 0..1; 0 when the length or the chapter is unknown. */
    fun progressFraction(estimatedChars: Long, chapters: List<BackupChapter>, position: PositionEntity?): Double {
        if (position == null) return 0.0
        val length = estimatedChars.takeIf { it > 0 } ?: chapters.sumOf { it.charCount.toLong() }
        if (length <= 0) return 0.0
        val chapter = chapters.firstOrNull { it.index == position.chapterIndex } ?: return 0.0
        return ((chapter.startCharInBook.toLong() + position.charOffset).toDouble() / length).coerceIn(0.0, 1.0)
    }

    private class Mapped(rows: RoomRows) {
        private val hashById: Map<String, String> =
            rows.books.mapNotNull { b -> b.contentHash?.let { b.id to it } }.toMap()
        private val chaptersByBook: Map<String, List<BackupChapter>> = rows.chapters.groupBy { it.bookId }
            .mapValues { (_, list) ->
                list.sortedBy { it.index }.map { BackupChapter(it.index, it.href, it.title, it.charCount, it.startCharInBook) }
            }
        private val positionByBook: Map<String, PositionEntity> = rows.positions.associateBy { it.bookId }
        private val shelfNameById: Map<Long, String> = rows.shelves.associate { it.id to it.name }

        // Unhashed rows (a v1.0–v1.2 book whose EPUB could not be read) cannot be named in a backup: skipped.
        val books: List<BackupBook> = rows.books.filter { it.contentHash != null }.map { b ->
            val chapters = chaptersByBook[b.id].orEmpty()
            val pos = positionByBook[b.id]
            BackupBook(
                contentHash = b.contentHash!!,
                title = b.title,
                author = b.author,
                language = b.languageTag,
                textVersion = b.textVersion,
                shelfStatus = b.shelfStatus,
                finishedAtEpochMs = b.finishedAtEpochMs,
                addedAtEpochMs = b.addedAtMillis,
                estimatedChars = b.estimatedChars,
                chapterIndex = pos?.chapterIndex,
                charOffset = pos?.charOffset,
                positionSource = pos?.source,
                progressFraction = progressFraction(b.estimatedChars, chapters, pos),
                updatedAtEpochMs = pos?.updatedAtMillis ?: b.addedAtMillis,
                chapters = chapters,
            )
        }

        val shelves: List<Local<BackupShelf>> =
            rows.shelves.map { Local(it.id, BackupShelf(it.name, it.sortOrder, it.createdAtEpochMs)) }

        val bookShelves: List<BackupBookShelf> = rows.bookShelves.mapNotNull { ref ->
            val hash = hashById[ref.bookId] ?: return@mapNotNull null
            val shelf = shelfNameById[ref.shelfId] ?: return@mapNotNull null
            BackupBookShelf(hash, shelf)
        }

        val bookmarks: List<Local<BackupBookmark>> = rows.bookmarks.map { b ->
            Local(
                b.id,
                BackupBookmark(
                    // A deleted book (null) or an unhashed one: the quote travels as a Journal-only entry.
                    bookContentHash = b.bookId?.let(hashById::get),
                    bookTitleSnapshot = b.bookTitleSnapshot,
                    chapterTitleSnapshot = b.chapterTitleSnapshot,
                    chapterIndex = b.chapterIndex,
                    sentenceIndex = b.sentenceIndex,
                    charOffset = b.charOffset,
                    quoteText = b.sentenceText,
                    noteText = b.note,
                    isQuote = b.kind == BookmarkKind.QUOTE,
                    createdAtEpochMs = b.createdAtEpochMs,
                    updatedAtEpochMs = b.updatedAtEpochMs,
                ),
            )
        }

        val sessions: List<Local<BackupReadingSession>> = rows.sessions.map { s ->
            Local(
                s.id,
                BackupReadingSession(
                    bookContentHash = s.bookId?.let(hashById::get),
                    mode = s.mode,
                    startedAtEpochMs = s.startedAtEpochMs,
                    durationSeconds = s.durationSec,
                    localDate = s.localDate,
                    bookLanguage = s.bookLanguage,
                ),
            )
        }

        /** v1.5.0 spec §3.4: a book's cast travels only when the user chose something for it. */
        val bookCasts: List<BackupBookCast> = run {
            val lockedByBook = rows.lockedCharacters.groupBy { it.bookId }
            rows.books.filter { it.contentHash != null }.sortedBy { it.contentHash }.mapNotNull { b ->
                val locked = lockedByBook[b.id].orEmpty().sortedBy { it.id }
                if (b.voiceCastMode == BackupCastFormat.MODE_INHERIT && b.skipDramaSpeakerCues == null && locked.isEmpty()) {
                    return@mapNotNull null
                }
                BackupBookCast(
                    contentHash = b.contentHash!!,
                    voiceCastMode = b.voiceCastMode.takeIf { it in BackupCastFormat.MODES } ?: BackupCastFormat.MODE_INHERIT,
                    skipDramaSpeakerCues = b.skipDramaSpeakerCues,
                    characters = locked.mapNotNull { c ->
                        val voice = c.assignedVoiceId?.takeIf { it in BackupCastFormat.VOICE_IDS } ?: return@mapNotNull null
                        val narrator = c.role == CastRole.NARRATOR
                        if (!narrator && c.canonicalName.isBlank()) return@mapNotNull null
                        BackupCastCharacter(
                            canonicalName = if (narrator) "" else c.canonicalName,
                            role = if (narrator) BackupCastFormat.ROLE_NARRATOR else BackupCastFormat.ROLE_CHARACTER,
                            assignedVoiceId = voice,
                            mergedAliases = if (narrator) emptyList() else CastAliases.decode(c.aliasesJson),
                        )
                    },
                )
            }
        }

        // A book rule whose book has no hash cannot be named; it would turn global if exported with a null hash.
        val rules: List<Local<BackupPronunciationRule>> = rows.rules.mapNotNull { r ->
            val hash = r.bookId?.let { hashById[it] ?: return@mapNotNull null }
            Local(
                r.id,
                BackupPronunciationRule(
                    bookContentHash = hash,
                    language = r.language,
                    source = r.sourceText,
                    replacement = r.replacementText,
                    caseSensitive = r.caseSensitive,
                    enabled = r.enabled,
                    // Room keeps only the creation time; it doubles as the last change (plan §1).
                    updatedAtEpochMs = r.createdAtEpochMs,
                ),
            )
        }
    }
}
