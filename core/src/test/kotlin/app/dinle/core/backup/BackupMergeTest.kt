package app.dinle.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMergeTest {

    private val h1: String = Sha256.hex("book-1")
    private val h2: String = Sha256.hex("book-2")
    private val unknown: String = Sha256.hex("never-imported")

    private fun book(
        hash: String,
        updatedAt: Long = 100,
        addedAt: Long = 10,
        status: String = "READING",
        chapter: Int? = 1,
        offset: Int? = 50,
        finishedAt: Long? = null,
    ): BackupBook = BackupBook(
        contentHash = hash, title = "T-$hash".take(10), author = null, language = "en", textVersion = 1,
        shelfStatus = status, finishedAtEpochMs = finishedAt, addedAtEpochMs = addedAt, estimatedChars = 1000,
        chapterIndex = chapter, charOffset = offset, positionSource = if (chapter == null) null else "READ",
        progressFraction = 0.1, updatedAtEpochMs = updatedAt,
    )

    private fun mark(
        hash: String? = h1,
        quote: String = "A sentence.",
        isQuote: Boolean = false,
        note: String? = null,
        updatedAt: Long = 100,
        title: String = "Book",
    ): BackupBookmark = BackupBookmark(
        bookContentHash = hash, bookTitleSnapshot = title, chapterTitleSnapshot = "Ch", chapterIndex = 2,
        sentenceIndex = 3, charOffset = 40, quoteText = quote, noteText = note, isQuote = isQuote,
        createdAtEpochMs = 50, updatedAtEpochMs = updatedAt,
    )

    private fun session(hash: String? = h1, started: Long = 1000, duration: Int = 60, mode: String = "LISTEN") =
        BackupReadingSession(hash, mode, started, duration, "2026-12-01", "en")

    private fun rule(
        hash: String? = null,
        source: String = "Dr.",
        replacement: String = "Doctor",
        caseSensitive: Boolean = false,
        enabled: Boolean = true,
        updatedAt: Long = 100,
    ) = BackupPronunciationRule(hash, "en", source, replacement, caseSensitive, enabled, updatedAt)

    private fun snapshot(
        books: List<BackupBook> = emptyList(),
        shelves: List<BackupShelf> = emptyList(),
        links: List<BackupBookShelf> = emptyList(),
        bookmarks: List<BackupBookmark> = emptyList(),
        sessions: List<BackupReadingSession> = emptyList(),
        rules: List<BackupPronunciationRule> = emptyList(),
    ): LocalSnapshot = LocalSnapshot(
        books = books,
        shelves = shelves.mapIndexed { i, s -> Local(i + 1L, s) },
        bookShelves = links,
        bookmarks = bookmarks.mapIndexed { i, b -> Local(i + 1L, b) },
        sessions = sessions.mapIndexed { i, s -> Local(i + 1L, s) },
        rules = rules.mapIndexed { i, r -> Local(i + 1L, r) },
    )

    // ---- books ----

    @Test
    fun newerIncomingStateWins() {
        val plan = BackupMerge.plan(
            snapshot(books = listOf(book(h1, updatedAt = 100))),
            BackupData(books = listOf(book(h1, updatedAt = 200, status = "FINISHED", chapter = 5, offset = 7, finishedAt = 190))),
        )
        assertEquals(setOf(h1), plan.matchedBookHashes)
        assertTrue(plan.pendingBooks.isEmpty())
        val u = plan.bookUpdates.single()
        assertTrue(u.takeIncomingState)
        assertEquals(5, u.incoming.chapterIndex)
        assertEquals("FINISHED", u.incoming.shelfStatus)
    }

    @Test
    fun tieKeepsLocalState() {
        val plan = BackupMerge.plan(
            snapshot(books = listOf(book(h1, updatedAt = 100))),
            BackupData(books = listOf(book(h1, updatedAt = 100, status = "FINISHED", chapter = 9))),
        )
        assertTrue(plan.bookUpdates.isEmpty())
        assertEquals(setOf(h1), plan.matchedBookHashes)
    }

    @Test
    fun addedAtTakesMinimumEvenWhenLocalStateWins() {
        val plan = BackupMerge.plan(
            snapshot(books = listOf(book(h1, updatedAt = 300, addedAt = 50))),
            BackupData(books = listOf(book(h1, updatedAt = 100, addedAt = 5))),
        )
        val u = plan.bookUpdates.single()
        assertEquals(5L, u.addedAtEpochMs)
        assertFalse(u.takeIncomingState)
    }

    @Test
    fun laterIncomingAddedAtIsNoUpdate() {
        val plan = BackupMerge.plan(
            snapshot(books = listOf(book(h1, addedAt = 5))),
            BackupData(books = listOf(book(h1, addedAt = 50))),
        )
        assertTrue(plan.bookUpdates.isEmpty())
    }

    @Test
    fun unmatchedBookBecomesPending() {
        val plan = BackupMerge.plan(snapshot(books = listOf(book(h1))), BackupData(books = listOf(book(h2))))
        assertEquals(listOf(h2), plan.pendingBooks.map { it.contentHash })
        assertTrue(plan.matchedBookHashes.isEmpty())
    }

    // ---- shelves and links ----

    @Test
    fun shelvesMergeByTrimmedCaseInsensitiveName() {
        val plan = BackupMerge.plan(
            snapshot(books = listOf(book(h1)), shelves = listOf(BackupShelf("Favorites", 0, 1))),
            BackupData(
                books = listOf(book(h2)),
                shelves = listOf(BackupShelf("  favorites ", 3, 2), BackupShelf("Sci-Fi", 1, 2)),
                bookShelves = listOf(BackupBookShelf(h2, " FAVORITES"), BackupBookShelf(h2, "sci-fi")),
            ),
        )
        assertEquals(listOf("Sci-Fi"), plan.shelvesToInsert.map { it.name })
        // The link resolves to the local shelf's own name, or the incoming shelf's name.
        assertEquals(listOf(BackupBookShelf(h2, "Favorites"), BackupBookShelf(h2, "Sci-Fi")), plan.bookShelfLinks)
    }

    @Test
    fun shelfKeyUsesRootLocale() {
        assertEquals("istanbul", BackupMerge.shelfKey(" ISTANBUL "))
    }

    @Test
    fun linksUnionWithoutDuplicatesAndDropInvalid() {
        val plan = BackupMerge.plan(
            snapshot(
                books = listOf(book(h1)),
                shelves = listOf(BackupShelf("Fav", 0, 1)),
                links = listOf(BackupBookShelf(h1, "Fav")),
            ),
            BackupData(
                books = listOf(book(h2)),
                bookShelves = listOf(
                    BackupBookShelf(h1, "fav"), // already linked
                    BackupBookShelf(h2, "Fav"),
                    BackupBookShelf(h2, "FAV"), // duplicate inside the file
                    BackupBookShelf(unknown, "Fav"), // unknown book
                    BackupBookShelf(h2, "Nowhere"), // unknown shelf
                ),
            ),
        )
        assertEquals(listOf(BackupBookShelf(h2, "Fav")), plan.bookShelfLinks)
    }

    // ---- bookmarks ----

    @Test
    fun bookmarkDedupNewerNoteWins() {
        val local = snapshot(books = listOf(book(h1)), bookmarks = listOf(mark(note = "old", updatedAt = 100)))
        val newer = BackupMerge.plan(local, BackupData(bookmarks = listOf(mark(note = "new", updatedAt = 200))))
        assertTrue(newer.bookmarksToInsert.isEmpty())
        assertEquals(listOf(BookmarkNoteUpdate(1, "new", 200)), newer.bookmarkUpdates)

        val older = BackupMerge.plan(local, BackupData(bookmarks = listOf(mark(note = "older", updatedAt = 50))))
        assertTrue(older.bookmarksToInsert.isEmpty())
        assertTrue(older.bookmarkUpdates.isEmpty())

        val tie = BackupMerge.plan(local, BackupData(bookmarks = listOf(mark(note = "tie", updatedAt = 100))))
        assertTrue(tie.bookmarkUpdates.isEmpty())
    }

    @Test
    fun bookmarkAndQuoteOnSameSentenceAreBothKept() {
        val plan = BackupMerge.plan(
            snapshot(books = listOf(book(h1)), bookmarks = listOf(mark(isQuote = false))),
            BackupData(bookmarks = listOf(mark(isQuote = true), mark(isQuote = false))),
        )
        assertEquals(listOf(true), plan.bookmarksToInsert.map { it.isQuote })
    }

    @Test
    fun deletedBookQuoteIsInsertedWithNullHash() {
        val plan = BackupMerge.plan(snapshot(), BackupData(bookmarks = listOf(mark(hash = null, isQuote = true))))
        assertNull(plan.bookmarksToInsert.single().bookContentHash)
    }

    @Test
    fun bookmarkWithUnknownHashBecomesNullAndMatchesArchivedTwin() {
        val incoming = BackupData(bookmarks = listOf(mark(hash = unknown, isQuote = true, title = "Gone")))
        val plan = BackupMerge.plan(snapshot(books = listOf(book(h1))), incoming)
        assertNull(plan.bookmarksToInsert.single().bookContentHash)

        val archived = snapshot(bookmarks = listOf(mark(hash = null, isQuote = true, title = "Gone")))
        assertTrue(BackupMerge.plan(archived, incoming).bookmarksToInsert.isEmpty())
    }

    // ---- sessions ----

    @Test
    fun sessionsTakeMaxDuration() {
        val local = snapshot(books = listOf(book(h1)), sessions = listOf(session(duration = 60)))
        val longer = BackupMerge.plan(local, BackupData(readingSessions = listOf(session(duration = 90))))
        assertEquals(listOf(SessionDurationUpdate(1, 90)), longer.sessionUpdates)
        assertTrue(longer.sessionsToInsert.isEmpty())

        val shorter = BackupMerge.plan(local, BackupData(readingSessions = listOf(session(duration = 30))))
        assertTrue(shorter.sessionUpdates.isEmpty())
        assertTrue(shorter.sessionsToInsert.isEmpty())

        val otherMode = BackupMerge.plan(local, BackupData(readingSessions = listOf(session(mode = "READ"))))
        assertEquals(1, otherMode.sessionsToInsert.size)
    }

    @Test
    fun sessionWithUnknownHashBecomesNull() {
        val plan = BackupMerge.plan(snapshot(), BackupData(readingSessions = listOf(session(hash = unknown))))
        assertNull(plan.sessionsToInsert.single().bookContentHash)
    }

    // ---- rules ----

    @Test
    fun ruleNewerWinsTieKeepsLocal() {
        val local = snapshot(rules = listOf(rule(replacement = "Doctor", updatedAt = 100)))
        val newer = BackupMerge.plan(local, BackupData(pronunciationRules = listOf(rule(source = " Dr. ", replacement = "Dok", enabled = false, updatedAt = 200))))
        assertEquals(listOf(RuleUpdate(1, "Dok", false, 200)), newer.ruleUpdates)
        assertTrue(newer.rulesToInsert.isEmpty())

        val tie = BackupMerge.plan(local, BackupData(pronunciationRules = listOf(rule(replacement = "Dok", updatedAt = 100))))
        assertTrue(tie.ruleUpdates.isEmpty())
        assertTrue(tie.rulesToInsert.isEmpty())
    }

    @Test
    fun caseSensitiveRuleIsDistinct() {
        val plan = BackupMerge.plan(
            snapshot(rules = listOf(rule(caseSensitive = false))),
            BackupData(pronunciationRules = listOf(rule(caseSensitive = true))),
        )
        assertEquals(1, plan.rulesToInsert.size)
    }

    @Test
    fun ruleSourceComparesInNfc() {
        val decomposed = "Café"
        val composed = "Café"
        assertEquals(BackupMerge.ruleKey(rule(source = decomposed)), BackupMerge.ruleKey(rule(source = composed)))
    }

    @Test
    fun bookRuleWithUnknownHashIsDropped() {
        val plan = BackupMerge.plan(
            snapshot(books = listOf(book(h1))),
            BackupData(pronunciationRules = listOf(rule(hash = unknown), rule(hash = h1), rule(hash = null, source = "St."))),
        )
        assertEquals(listOf(h1, null), plan.rulesToInsert.map { it.bookContentHash })
    }

    // ---- incoming duplicates, idempotence ----

    @Test
    fun incomingDuplicatesCollapse() {
        val incoming = BackupData(
            books = listOf(book(h2, updatedAt = 100, addedAt = 20, chapter = 1), book(h2, updatedAt = 300, addedAt = 30, chapter = 4)),
            shelves = listOf(BackupShelf("Fav", 0, 1), BackupShelf("fav ", 1, 1)),
            bookmarks = listOf(mark(hash = h2, note = "a", updatedAt = 100), mark(hash = h2, note = "b", updatedAt = 200), mark(hash = h2, note = "c", updatedAt = 200)),
            readingSessions = listOf(session(hash = h2, duration = 10), session(hash = h2, duration = 70), session(hash = h2, duration = 40)),
            pronunciationRules = listOf(rule(replacement = "x", updatedAt = 1), rule(replacement = "y", updatedAt = 5)),
        )
        val plan = BackupMerge.plan(snapshot(), incoming)
        val pending = plan.pendingBooks.single()
        assertEquals(4, pending.chapterIndex)
        assertEquals(20L, pending.addedAtEpochMs)
        assertEquals(listOf("Fav"), plan.shelvesToInsert.map { it.name })
        assertEquals(listOf("b"), plan.bookmarksToInsert.map { it.noteText })
        assertEquals(listOf(70), plan.sessionsToInsert.map { it.durationSeconds })
        assertEquals(listOf("y"), plan.rulesToInsert.map { it.replacement })
    }

    @Test
    fun outputFollowsIncomingOrder() {
        val h3 = Sha256.hex("book-3")
        val plan = BackupMerge.plan(snapshot(), BackupData(books = listOf(book(h3), book(h1), book(h2))))
        assertEquals(listOf(h3, h1, h2), plan.pendingBooks.map { it.contentHash })
    }

    @Test
    fun applyingPlanThenReplanningIsEmpty() {
        val local = snapshot(
            books = listOf(book(h1, updatedAt = 100, addedAt = 50), book(Sha256.hex("no-pos"), updatedAt = 10, addedAt = 10, chapter = null, offset = null)),
            shelves = listOf(BackupShelf("Fav", 0, 1)),
            links = listOf(BackupBookShelf(h1, "Fav")),
            bookmarks = listOf(mark(note = "old", updatedAt = 100)),
            sessions = listOf(session(duration = 60)),
            rules = listOf(rule(updatedAt = 100)),
        )
        val incoming = BackupData(
            books = listOf(
                book(h1, updatedAt = 200, addedAt = 5, status = "FINISHED", chapter = 8, finishedAt = 199),
                book(h2),
                book(h2, updatedAt = 150, addedAt = 1),
                // No position, newer addedAt-derived updatedAt, different status: takes state without a position.
                book(Sha256.hex("no-pos"), updatedAt = 40, addedAt = 40, status = "FINISHED", chapter = null, offset = null),
            ),
            shelves = listOf(BackupShelf("fav", 2, 2), BackupShelf("New", 1, 2), BackupShelf("NEW", 1, 2)),
            bookShelves = listOf(BackupBookShelf(h1, "FAV"), BackupBookShelf(h2, "new"), BackupBookShelf(h2, "New")),
            bookmarks = listOf(
                mark(note = "new", updatedAt = 200),
                mark(isQuote = true),
                mark(hash = unknown, title = "Gone"),
                mark(hash = h2, note = "x", updatedAt = 1),
                mark(hash = h2, note = "y", updatedAt = 2),
            ),
            readingSessions = listOf(session(duration = 90), session(hash = unknown, started = 5), session(hash = h2, started = 7), session(hash = h2, started = 7, duration = 99)),
            pronunciationRules = listOf(rule(replacement = "Dok", updatedAt = 200), rule(caseSensitive = true), rule(hash = h2, source = "Mr."), rule(hash = unknown)),
            preferences = BackupPreferences(fontScale = 1.2),
        )
        val first = BackupMerge.plan(local, incoming)
        assertFalse(isEmpty(first))
        assertEquals(BackupPreferences(fontScale = 1.2), first.preferences)

        val after = apply(local, first)
        val second = BackupMerge.plan(after, incoming)
        assertTrue("second plan should be empty: $second", isEmpty(second))
        assertEquals(after, apply(after, second))
    }

    // ---- in-memory applier: what :app does inside its transaction, enough to prove idempotence ----

    private fun isEmpty(p: MergePlan): Boolean =
        p.pendingBooks.isEmpty() && p.bookUpdates.isEmpty() && p.shelvesToInsert.isEmpty() && p.bookShelfLinks.isEmpty() &&
            p.bookmarksToInsert.isEmpty() && p.bookmarkUpdates.isEmpty() && p.sessionsToInsert.isEmpty() &&
            p.sessionUpdates.isEmpty() && p.rulesToInsert.isEmpty() && p.ruleUpdates.isEmpty()

    private fun apply(s: LocalSnapshot, p: MergePlan): LocalSnapshot {
        val updates = p.bookUpdates.associateBy { it.contentHash }
        val books = s.books.map { b ->
            val u = updates[b.contentHash] ?: return@map b
            var r = b.copy(addedAtEpochMs = u.addedAtEpochMs)
            if (u.takeIncomingState) {
                r = r.copy(shelfStatus = u.incoming.shelfStatus, finishedAtEpochMs = u.incoming.finishedAtEpochMs)
                if (u.incoming.chapterIndex != null) {
                    r = r.copy(
                        chapterIndex = u.incoming.chapterIndex, charOffset = u.incoming.charOffset,
                        positionSource = u.incoming.positionSource, updatedAtEpochMs = u.incoming.updatedAtEpochMs,
                    )
                }
            }
            // Mirrors the export rule: with no saved place, updatedAt is addedAt.
            if (r.chapterIndex == null) r.copy(updatedAtEpochMs = r.addedAtEpochMs) else r
        } + p.pendingBooks
        fun <T> next(rows: List<Local<T>>, add: List<T>): List<Local<T>> {
            var id = (rows.maxOfOrNull { it.id } ?: 0L)
            return rows + add.map { Local(++id, it) }
        }
        val bmU = p.bookmarkUpdates.associateBy { it.localId }
        val seU = p.sessionUpdates.associateBy { it.localId }
        val ruU = p.ruleUpdates.associateBy { it.localId }
        return LocalSnapshot(
            books = books,
            shelves = next(s.shelves, p.shelvesToInsert),
            bookShelves = s.bookShelves + p.bookShelfLinks,
            bookmarks = next(
                s.bookmarks.map { l -> bmU[l.id]?.let { Local(l.id, l.value.copy(noteText = it.noteText, updatedAtEpochMs = it.updatedAtEpochMs)) } ?: l },
                p.bookmarksToInsert,
            ),
            sessions = next(
                s.sessions.map { l -> seU[l.id]?.let { Local(l.id, l.value.copy(durationSeconds = it.durationSeconds)) } ?: l },
                p.sessionsToInsert,
            ),
            rules = next(
                s.rules.map { l ->
                    ruU[l.id]?.let {
                        Local(l.id, l.value.copy(replacement = it.replacement, enabled = it.enabled, updatedAtEpochMs = it.updatedAtEpochMs))
                    } ?: l
                },
                p.rulesToInsert,
            ),
        )
    }
}
