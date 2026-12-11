package app.dinle.backup

import android.util.Log
import app.dinle.core.backup.BackupBook
import app.dinle.core.backup.BackupCastCharacter
import app.dinle.core.backup.BackupCastFormat
import app.dinle.core.backup.BackupCastMerge
import app.dinle.core.backup.LocalBookCast
import app.dinle.core.cast.CharacterTraitInferrer
import app.dinle.core.cast.VoiceAgeTone
import app.dinle.core.cast.VoiceGender
import app.dinle.core.model.BookLanguage
import app.dinle.data.cast.CastAliases
import app.dinle.data.db.BookCharacterEntity
import app.dinle.data.db.CastRole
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
    /** v1.5: books whose voice cast the restore changed (a mode, a skip setting or locks). */
    val castsChanged: Int = 0,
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

        val casts = applyCasts(plan, writer, ::idFor)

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

        return AppliedCounts(pendingAdded, bookmarks, sessions, rules, casts)
    }

    /**
     * v1.5.0 spec §3.4, merge-first: an incoming mode or skip setting fills only a local default, an incoming lock is
     * added unless a local one answers to its name, and a book that gained locks is analysed again (version 0), so the
     * backfill reconciles them with its text. Returns how many books changed.
     */
    private suspend fun applyCasts(plan: MergePlan, writer: RestoreWriter, idFor: suspend (String) -> String?): Int {
        var changed = 0
        for (incoming in plan.bookCasts) {
            val bookId = idFor(incoming.contentHash) ?: continue
            val settings = writer.castSettings(bookId) ?: continue
            val language = BookLanguage.fromTag(settings.languageTag) ?: BookLanguage.EN
            val locked = writer.lockedCharacters(bookId)
            val local = LocalBookCast(
                voiceCastMode = settings.voiceCastMode,
                skipDramaSpeakerCues = settings.skipDramaSpeakerCues,
                lockedNames = locked.filter { it.role == CastRole.CHARACTER }.flatMap { CastAliases.decode(it.aliasesJson) + it.canonicalName },
                hasNarratorLock = locked.any { it.role == CastRole.NARRATOR },
            )
            val restore = BackupCastMerge.merge(local, incoming, language)
            if (restore.isEmpty) continue
            restore.voiceCastMode?.let { writer.setCastMode(bookId, it) }
            restore.skipDramaSpeakerCues?.let { writer.setCastSkip(bookId, it) }
            for (c in restore.locksToAdd) writer.insertCharacter(lockedCharacterEntity(bookId, c, language))
            if (restore.locksToAdd.isNotEmpty()) writer.markCastStale(bookId)
            changed++
        }
        return changed
    }

    /** A restored lock; its traits come from its name until the backfill's analysis brings the evidence. */
    fun lockedCharacterEntity(bookId: String, c: BackupCastCharacter, language: BookLanguage): BookCharacterEntity {
        val narrator = c.role == BackupCastFormat.ROLE_NARRATOR
        val traits = CharacterTraitInferrer.infer(c.canonicalName, language)
        return BookCharacterEntity(
            bookId = bookId,
            canonicalName = if (narrator) "" else c.canonicalName,
            aliasesJson = CastAliases.encode(if (narrator) emptyList() else c.mergedAliases),
            role = if (narrator) CastRole.NARRATOR else CastRole.CHARACTER,
            gender = if (narrator) VoiceGender.UNKNOWN.name else traits.gender.name,
            ageTone = if (narrator) VoiceAgeTone.ADULT.name else traits.ageTone.name,
            assignedVoiceId = c.assignedVoiceId,
            utteranceCount = 0,
            isUserLocked = true,
        )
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
