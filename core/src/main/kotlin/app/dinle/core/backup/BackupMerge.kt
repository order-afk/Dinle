package app.dinle.core.backup

import java.text.Normalizer
import java.util.Locale

/*
 * Pure merge planner (docs/specs/v1-3-implementation-plan.md §3). It only decides; :app applies the plan inside one
 * Room transaction. Every rule is chosen so that applying a plan and planning the same file again yields an empty
 * plan: restoring a backup twice adds nothing.
 */

/** A local row with its Room id, so the plan can address updates. */
data class Local<T>(val id: Long, val value: T)

data class LocalSnapshot(
    /** Local books that have a contentHash (pending ones included). */
    val books: List<BackupBook>,
    val shelves: List<Local<BackupShelf>>,
    val bookShelves: List<BackupBookShelf>,
    val bookmarks: List<Local<BackupBookmark>>,
    val sessions: List<Local<BackupReadingSession>>,
    val rules: List<Local<BackupPronunciationRule>>,
)

data class BookUpdate(
    val contentHash: String,
    /** min(local, incoming). */
    val addedAtEpochMs: Long,
    /** true: write incoming position (if incoming.chapterIndex != null), shelfStatus, finishedAtEpochMs. */
    val takeIncomingState: Boolean,
    val incoming: BackupBook,
)

data class BookmarkNoteUpdate(val localId: Long, val noteText: String?, val updatedAtEpochMs: Long)

data class SessionDurationUpdate(val localId: Long, val durationSeconds: Int)

data class RuleUpdate(val localId: Long, val replacement: String, val enabled: Boolean, val updatedAtEpochMs: Long)

data class MergePlan(
    /** No local match: insert as epubMissing = 1. */
    val pendingBooks: List<BackupBook>,
    /** Incoming books that matched a local book. */
    val matchedBookHashes: Set<String>,
    /** Only entries where something actually changes. */
    val bookUpdates: List<BookUpdate>,
    val shelvesToInsert: List<BackupShelf>,
    /**
     * Links not already present locally. shelfName is the name to resolve: the LOCAL shelf's name when the incoming
     * shelf matched one by key, else the incoming name.
     */
    val bookShelfLinks: List<BackupBookShelf>,
    val bookmarksToInsert: List<BackupBookmark>,
    val bookmarkUpdates: List<BookmarkNoteUpdate>,
    val sessionsToInsert: List<BackupReadingSession>,
    val sessionUpdates: List<SessionDurationUpdate>,
    val rulesToInsert: List<BackupPronunciationRule>,
    val ruleUpdates: List<RuleUpdate>,
    /** Passthrough of incoming.preferences. */
    val preferences: BackupPreferences?,
    /** v1.5: incoming casts of books that exist after the restore; :app merges each with BackupCastMerge. */
    val bookCasts: List<BackupBookCast> = emptyList(),
)

object BackupMerge {

    fun plan(local: LocalSnapshot, incoming: BackupData): MergePlan {
        val incomingBooks = collapseBooks(incoming.books)
        // A reference counts only if it names a book that will exist after the restore (§3, first bullet).
        val validRefs: Set<String> = local.books.mapTo(HashSet()) { it.contentHash } + incomingBooks.map { it.contentHash }
        fun ref(hash: String?): String? = hash?.takeIf { it in validRefs }

        val books = planBooks(local.books, incomingBooks)
        val shelves = planShelves(local, incoming, validRefs)
        val bookmarks = planBookmarks(local.bookmarks, incoming.bookmarks.map { it.copy(bookContentHash = ref(it.bookContentHash)) })
        val sessions = planSessions(local.sessions, incoming.readingSessions.map { it.copy(bookContentHash = ref(it.bookContentHash)) })
        // Book-scoped rules die with their book (CASCADE), so an unknown book drops the rule instead of making it global.
        val rules = planRules(local.rules, incoming.pronunciationRules.filter { it.bookContentHash == null || it.bookContentHash in validRefs })

        return MergePlan(
            pendingBooks = books.pending,
            matchedBookHashes = books.matched,
            bookUpdates = books.updates,
            shelvesToInsert = shelves.inserts,
            bookShelfLinks = shelves.links,
            bookmarksToInsert = bookmarks.first,
            bookmarkUpdates = bookmarks.second,
            sessionsToInsert = sessions.first,
            sessionUpdates = sessions.second,
            rulesToInsert = rules.first,
            ruleUpdates = rules.second,
            preferences = incoming.preferences,
            bookCasts = incoming.bookCasts.filter { it.contentHash in validRefs }.distinctBy { it.contentHash },
        )
    }

    fun shelfKey(name: String): String = name.trim().lowercase(Locale.ROOT)

    /** Includes isQuote: a bookmark and a quote on the same sentence are two rows (plan §2). */
    fun bookmarkKey(b: BackupBookmark): String = joinKey(
        b.bookContentHash ?: ("title:" + b.bookTitleSnapshot),
        b.chapterIndex.toString(),
        b.charOffset.toString(),
        b.isQuote.toString(),
        Sha256.hex(b.quoteText),
    )

    fun sessionKey(s: BackupReadingSession): String =
        joinKey(s.startedAtEpochMs.toString(), s.mode, s.bookContentHash ?: "")

    /** NFC-trimmed source plus caseSensitive: the repository's v1.2 uniqueness rule. */
    fun ruleKey(r: BackupPronunciationRule): String = joinKey(
        r.bookContentHash ?: "",
        r.language,
        Normalizer.normalize(r.source.trim(), Normalizer.Form.NFC),
        r.caseSensitive.toString(),
    )

    /** Length-prefixed, so no field content (titles, sources) can make two different tuples join to the same key. */
    private fun joinKey(vararg parts: String): String = buildString {
        for (p in parts) append(p.length).append(':').append(p).append('|')
    }

    // ---- books ----

    private class BookPlan(val pending: List<BackupBook>, val matched: Set<String>, val updates: List<BookUpdate>)

    /** Same hash twice in one file: keep the newest state (first seen on ties) with the earliest addedAt. */
    private fun collapseBooks(books: List<BackupBook>): List<BackupBook> {
        val byHash = LinkedHashMap<String, BackupBook>()
        for (b in books) {
            val prev = byHash[b.contentHash]
            byHash[b.contentHash] = when {
                prev == null -> b
                b.updatedAtEpochMs > prev.updatedAtEpochMs -> b.copy(addedAtEpochMs = minOf(b.addedAtEpochMs, prev.addedAtEpochMs))
                else -> prev.copy(addedAtEpochMs = minOf(b.addedAtEpochMs, prev.addedAtEpochMs))
            }
        }
        return byHash.values.toList()
    }

    private fun planBooks(localBooks: List<BackupBook>, incoming: List<BackupBook>): BookPlan {
        val localByHash = localBooks.associateBy { it.contentHash }
        val pending = ArrayList<BackupBook>()
        val matched = LinkedHashSet<String>()
        val updates = ArrayList<BookUpdate>()
        for (inc in incoming) {
            val loc = localByHash[inc.contentHash]
            if (loc == null) {
                pending += inc
                continue
            }
            matched += inc.contentHash
            val addedAt = minOf(loc.addedAtEpochMs, inc.addedAtEpochMs)
            val take = inc.updatedAtEpochMs > loc.updatedAtEpochMs
            // A newer state equal to the local one is no change; skipping it keeps a second restore a no-op even
            // when the book has no saved position (its updatedAt then stays at addedAt and would look older forever).
            val stateChanges = take && (
                (inc.chapterIndex != null && (inc.chapterIndex != loc.chapterIndex || inc.charOffset != loc.charOffset ||
                    inc.positionSource != loc.positionSource)) ||
                    inc.shelfStatus != loc.shelfStatus ||
                    inc.finishedAtEpochMs != loc.finishedAtEpochMs
                )
            if (stateChanges || addedAt < loc.addedAtEpochMs) {
                updates += BookUpdate(inc.contentHash, addedAt, takeIncomingState = stateChanges, incoming = inc)
            }
        }
        return BookPlan(pending, matched, updates)
    }

    // ---- shelves and links ----

    private class ShelfPlan(val inserts: List<BackupShelf>, val links: List<BackupBookShelf>)

    private fun planShelves(local: LocalSnapshot, incoming: BackupData, validRefs: Set<String>): ShelfPlan {
        val localByKey = LinkedHashMap<String, BackupShelf>()
        local.shelves.forEach { localByKey.putIfAbsent(shelfKey(it.value.name), it.value) }
        val incomingByKey = LinkedHashMap<String, BackupShelf>()
        incoming.shelves.forEach { incomingByKey.putIfAbsent(shelfKey(it.name), it) }

        val inserts = incomingByKey.filterKeys { it !in localByKey }.values.toList()

        val present = local.bookShelves.mapTo(HashSet()) { it.bookContentHash to shelfKey(it.shelfName) }
        val links = ArrayList<BackupBookShelf>()
        for (link in incoming.bookShelves) {
            if (link.bookContentHash !in validRefs) continue
            val key = shelfKey(link.shelfName)
            val name = (localByKey[key] ?: incomingByKey[key])?.name ?: continue
            if (present.add(link.bookContentHash to key)) links += BackupBookShelf(link.bookContentHash, name)
        }
        return ShelfPlan(inserts, links)
    }

    // ---- bookmarks, sessions, rules ----

    /** Collapses by key: a strictly newer item replaces the kept one, so ties keep the first seen. */
    private fun <T> collapseNewest(items: List<T>, key: (T) -> String, updatedAt: (T) -> Long): Collection<T> {
        val byKey = LinkedHashMap<String, T>()
        for (item in items) {
            val k = key(item)
            val prev = byKey[k]
            if (prev == null || updatedAt(item) > updatedAt(prev)) byKey[k] = item
        }
        return byKey.values
    }

    private fun <T> indexLocal(rows: List<Local<T>>, key: (T) -> String): Map<String, Local<T>> {
        val byKey = LinkedHashMap<String, Local<T>>()
        rows.forEach { byKey.putIfAbsent(key(it.value), it) }
        return byKey
    }

    private fun planBookmarks(
        local: List<Local<BackupBookmark>>,
        incoming: List<BackupBookmark>,
    ): Pair<List<BackupBookmark>, List<BookmarkNoteUpdate>> {
        val localByKey = indexLocal(local, ::bookmarkKey)
        val inserts = ArrayList<BackupBookmark>()
        val updates = ArrayList<BookmarkNoteUpdate>()
        for (inc in collapseNewest(incoming, ::bookmarkKey) { it.updatedAtEpochMs }) {
            val loc = localByKey[bookmarkKey(inc)]
            when {
                loc == null -> inserts += inc
                inc.updatedAtEpochMs > loc.value.updatedAtEpochMs ->
                    updates += BookmarkNoteUpdate(loc.id, inc.noteText, inc.updatedAtEpochMs)
            }
        }
        return inserts to updates
    }

    private fun planSessions(
        local: List<Local<BackupReadingSession>>,
        incoming: List<BackupReadingSession>,
    ): Pair<List<BackupReadingSession>, List<SessionDurationUpdate>> {
        val localByKey = indexLocal(local, ::sessionKey)
        val collapsed = LinkedHashMap<String, BackupReadingSession>()
        for (s in incoming) {
            val k = sessionKey(s)
            val prev = collapsed[k]
            collapsed[k] = if (prev == null) s else prev.copy(durationSeconds = maxOf(prev.durationSeconds, s.durationSeconds))
        }
        val inserts = ArrayList<BackupReadingSession>()
        val updates = ArrayList<SessionDurationUpdate>()
        for ((k, inc) in collapsed) {
            val loc = localByKey[k]
            when {
                loc == null -> inserts += inc
                inc.durationSeconds > loc.value.durationSeconds -> updates += SessionDurationUpdate(loc.id, inc.durationSeconds)
            }
        }
        return inserts to updates
    }

    private fun planRules(
        local: List<Local<BackupPronunciationRule>>,
        incoming: List<BackupPronunciationRule>,
    ): Pair<List<BackupPronunciationRule>, List<RuleUpdate>> {
        val localByKey = indexLocal(local, ::ruleKey)
        val inserts = ArrayList<BackupPronunciationRule>()
        val updates = ArrayList<RuleUpdate>()
        for (inc in collapseNewest(incoming, ::ruleKey) { it.updatedAtEpochMs }) {
            val loc = localByKey[ruleKey(inc)]
            when {
                loc == null -> inserts += inc
                inc.updatedAtEpochMs > loc.value.updatedAtEpochMs ->
                    updates += RuleUpdate(loc.id, inc.replacement, inc.enabled, inc.updatedAtEpochMs)
            }
        }
        return inserts to updates
    }
}
