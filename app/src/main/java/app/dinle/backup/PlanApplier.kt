package app.dinle.backup

import android.util.Log
import app.dinle.core.backup.BackupBook
import app.dinle.core.backup.BackupFormat
import app.dinle.core.backup.MergePlan
import app.dinle.core.model.PositionSource
import app.dinle.data.db.BookEntity
import app.dinle.data.db.BookShelfCrossRef
import app.dinle.data.db.BookmarkEntity
import app.dinle.data.db.BookmarkKind
import app.dinle.data.db.ChapterEntity
import app.dinle.data.db.PositionEntity
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.data.db.ReadingSessionEntity
import app.dinle.data.db.ShelfEntity

/** What a plan actually wrote; rows that referenced a book that could not be inserted are not counted. */
data class AppliedCounts(
    val pendingBooksAdded: Int,
    val bookmarksAdded: Int,
    val sessionsAdded: Int,
    val rulesAdded: Int,
)

/**
 * Applies a [MergePlan] through a [RestoreWriter], exactly as BackupMergeTest's in-memory applier does, so that
 * planning the same file again yields an empty plan. The caller wraps this in one Room transaction.
 */
object PlanApplier {
    private const val TAG = "PlanApplier"

    suspend fun apply(plan: MergePlan, writer: RestoreWriter): AppliedCounts {
        // Hashes whose pending row could not be inserted: an unhashed local book already holds that id.
        val skipped = HashSet<String>()
        val idCache = HashMap<String, String?>()
        suspend fun idFor(hash: String): String? =
            if (hash in skipped) null else idCache.getOrPut(hash) { writer.bookIdForHash(hash) }

        var pendingAdded = 0
        for (book in plan.pendingBooks) {
            val entity = pendingBookEntity(book)
            if (!writer.insertBook(entity)) {
                Log.w(TAG, "book id ${entity.id} is taken by another row; skipping that backup book and its rows")
                skipped += book.contentHash
                continue
            }
            pendingAdded++
            writer.insertChapters(
                book.chapters.map { ChapterEntity(entity.id, it.index, it.href, it.title, it.charCount, it.startCharInBook) },
            )
            positionFor(entity.id, book)?.let { writer.upsertPosition(it) }
        }

        for (update in plan.bookUpdates) {
            val id = idFor(update.contentHash) ?: continue
            writer.updateBookAddedAt(id, update.addedAtEpochMs)
            if (update.takeIncomingState) {
                writer.updateBookState(id, update.incoming.shelfStatus, update.incoming.finishedAtEpochMs)
                positionFor(id, update.incoming)?.let { writer.upsertPosition(it) }
            }
        }

        var sortOrder = if (plan.shelvesToInsert.isEmpty()) 0 else writer.nextShelfSortOrder()
        for (shelf in plan.shelvesToInsert) {
            if (writer.insertShelf(ShelfEntity(name = shelf.name, sortOrder = sortOrder, createdAtEpochMs = shelf.createdAtEpochMs))) {
                sortOrder++
            } else {
                Log.w(TAG, "shelf name already taken; linking to the existing shelf")
            }
        }
        for (link in plan.bookShelfLinks) {
            val bookId = idFor(link.bookContentHash) ?: continue
            val shelfId = writer.shelfIdForName(link.shelfName) ?: continue
            writer.insertBookShelf(BookShelfCrossRef(bookId, shelfId))
        }

        var bookmarks = 0
        for (b in plan.bookmarksToInsert) {
            val bookId = b.bookContentHash?.let { idFor(it) ?: continue }
            writer.insertBookmark(
                BookmarkEntity(
                    bookId = bookId,
                    bookTitleSnapshot = b.bookTitleSnapshot,
                    chapterIndex = b.chapterIndex,
                    sentenceIndex = b.sentenceIndex,
                    charOffset = b.charOffset,
                    chapterTitleSnapshot = b.chapterTitleSnapshot,
                    sentenceText = b.quoteText,
                    kind = if (b.isQuote) BookmarkKind.QUOTE else BookmarkKind.BOOKMARK,
                    note = b.noteText,
                    createdAtEpochMs = b.createdAtEpochMs,
                    updatedAtEpochMs = b.updatedAtEpochMs,
                ),
            )
            bookmarks++
        }
        plan.bookmarkUpdates.forEach { writer.updateBookmarkNote(it.localId, it.noteText, it.updatedAtEpochMs) }

        var sessions = 0
        for (s in plan.sessionsToInsert) {
            val bookId = s.bookContentHash?.let { idFor(it) ?: continue }
            writer.insertSession(
                ReadingSessionEntity(
                    bookId = bookId,
                    localDate = s.localDate,
                    startedAtEpochMs = s.startedAtEpochMs,
                    durationSec = s.durationSeconds,
                    mode = s.mode,
                    bookLanguage = s.bookLanguage,
                ),
            )
            sessions++
        }
        plan.sessionUpdates.forEach { writer.updateSessionDuration(it.localId, it.durationSeconds) }

        var rules = 0
        for (r in plan.rulesToInsert) {
            val bookId = r.bookContentHash?.let { idFor(it) ?: continue }
            writer.insertRule(
                PronunciationRuleEntity(
                    bookId = bookId,
                    language = r.language,
                    sourceText = r.source,
                    replacementText = r.replacement,
                    caseSensitive = r.caseSensitive,
                    enabled = r.enabled,
                    createdAtEpochMs = r.updatedAtEpochMs,
                ),
            )
            rules++
        }
        plan.ruleUpdates.forEach { writer.updateRule(it.localId, it.replacement, it.enabled, it.updatedAtEpochMs) }

        return AppliedCounts(pendingAdded, bookmarks, sessions, rules)
    }

    /** Content hashes of the matched books whose saved place this plan replaces with the backup's newer one. */
    fun replacedPlaces(plan: MergePlan): Set<String> =
        plan.bookUpdates.filter { it.takeIncomingState && it.incoming.chapterIndex != null }.mapTo(HashSet()) { it.contentHash }

    /** A book restored without its EPUB: the id its EPUB will have, no file, no cover (spec §4, plan §1). */
    fun pendingBookEntity(b: BackupBook): BookEntity = BookEntity(
        id = BackupFormat.bookIdFor(b.contentHash),
        title = b.title,
        author = b.author,
        languageTag = b.language,
        coverPath = null,
        textVersion = b.textVersion,
        filePath = "",
        addedAtMillis = b.addedAtEpochMs,
        estimatedChars = b.estimatedChars,
        finishedAtEpochMs = b.finishedAtEpochMs,
        shelfStatus = b.shelfStatus,
        contentHash = b.contentHash,
        epubMissing = true,
    )

    /** The book's saved place, or null when it was never opened. Its time is the book's updatedAt (merge rule). */
    fun positionFor(bookId: String, b: BackupBook): PositionEntity? {
        val chapter = b.chapterIndex ?: return null
        return PositionEntity(
            bookId = bookId,
            chapterIndex = chapter,
            charOffset = b.charOffset ?: 0,
            source = PositionSource.entries.firstOrNull { it.name == b.positionSource }?.name ?: PositionSource.MANUAL.name,
            updatedAtMillis = b.updatedAtEpochMs,
        )
    }
}
