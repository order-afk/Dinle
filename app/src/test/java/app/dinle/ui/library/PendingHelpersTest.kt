package app.dinle.ui.library

import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.Chapter
import app.dinle.core.model.PositionSource
import app.dinle.core.model.ReadingPosition
import app.dinle.R
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.domain.library.ShelfStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class PendingHelpersTest {
    private val id = BookId("abc")

    // A pending book keeps the chapter skeleton from its backup: 2 chapters of 500 characters each.
    private val book = Book(
        id = id,
        title = "Kürk Mantolu Madonna",
        author = "Sabahattin Ali",
        language = BookLanguage.TR,
        chapters = listOf(Chapter(0, "", "1", 500, 0), Chapter(1, "", "2", 500, 500)),
        coverPath = null,
        textVersion = 1,
    )

    private fun at(chapter: Int, offset: Int) = ReadingPosition(id, chapter, offset, PositionSource.MANUAL, 0L)

    @Test fun percentComesFromTheSavedOffset() {
        assertEquals(0, bookPercent(book, null))
        assertEquals(37, bookPercent(book, at(0, 370)))
        assertEquals(75, bookPercent(book, at(1, 250)))
    }

    @Test fun percentIsClampedAndSafe() {
        assertEquals(100, bookPercent(book, at(1, 9_999)))
        assertEquals(0, bookPercent(book, at(5, 10)))
        assertEquals(0, bookPercent(book.copy(chapters = emptyList()), at(0, 10)))
    }

    @Test fun onlyTheBooksOwnRulesCount() {
        fun rule(bookId: String?) = PronunciationRuleEntity(
            bookId = bookId,
            language = "tr",
            sourceText = "x",
            replacementText = "y",
            createdAtEpochMs = 0L,
        )
        val rules = listOf(rule(null), rule("abc"), rule("abc"), rule("other"))
        assertEquals(2, bookRuleCount(rules, id))
        assertEquals(0, bookRuleCount(emptyList(), id))
    }

    @Test fun pendingTapOffersToLink() {
        val item = LibraryItem(book, 37, true, ShelfStatus.READING, emptySet(), 1000, epubMissing = true)
        assertEquals(R.string.pending_sheet_link, openLabel(item))
        assertEquals(R.string.action_open_book, openLabel(item.copy(epubMissing = false)))
    }
}
