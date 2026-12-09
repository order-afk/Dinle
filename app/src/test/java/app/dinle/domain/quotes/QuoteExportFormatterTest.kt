package app.dinle.domain.quotes

import app.dinle.data.db.BookmarkEntity
import app.dinle.data.db.BookmarkKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuoteExportFormatterTest {
    private val labels = QuoteExportLabels(
        documentTitle = "Quotes",
        bookmark = "Bookmark",
        quote = "Quote",
        note = "Note",
        removedBook = "removed",
        chapterNumber = { "Chapter $it" },
        formatDate = { "D$it" },
    )

    private fun item(
        sentence: String = "S",
        bookId: String? = "b1",
        title: String = "Book",
        chapterTitle: String? = "Ch",
        chapterIndex: Int = 0,
        quote: Boolean = true,
        note: String? = null,
        at: Long = 5,
    ) = BookmarkEntity(
        bookId = bookId,
        bookTitleSnapshot = title,
        chapterIndex = chapterIndex,
        sentenceIndex = 0,
        charOffset = 0,
        chapterTitleSnapshot = chapterTitle,
        sentenceText = sentence,
        kind = if (quote) BookmarkKind.QUOTE else BookmarkKind.BOOKMARK,
        note = note,
        createdAtEpochMs = at,
        updatedAtEpochMs = at,
    )

    private fun plain(items: List<BookmarkEntity>, g: QuoteExportGrouping = QuoteExportGrouping.BY_BOOK) =
        QuoteExportFormatter.format(items, QuoteExportFormat.PLAIN_TEXT, labels, g)

    private fun md(items: List<BookmarkEntity>, g: QuoteExportGrouping = QuoteExportGrouping.BY_BOOK) =
        QuoteExportFormatter.format(items, QuoteExportFormat.MARKDOWN, labels, g)

    @Test fun plainTextQuoteWithNote() {
        assertEquals(
            "Quotes\n\nBook\n\n“S”\nQuote · Ch · D5\n    Note: n\n",
            plain(listOf(item(note = "n"))),
        )
    }

    @Test fun plainTextWithoutOrBlankNoteHasNoNoteLine() {
        val expected = "Quotes\n\nBook\n\n“S”\nBookmark · Ch · D5\n"
        assertEquals(expected, plain(listOf(item(quote = false))))
        assertEquals(expected, plain(listOf(item(quote = false, note = "   "))))
    }

    @Test fun chapterUsesSnapshotElseOneBasedNumber() {
        assertTrue(plain(listOf(item(chapterTitle = null, chapterIndex = 2))).contains("Quote · Chapter 3 · D5"))
        assertTrue(plain(listOf(item(chapterTitle = "Intro", chapterIndex = 2))).contains("Quote · Intro · D5"))
    }

    @Test fun byBookGroupsInOrderOfFirstAppearance() {
        val items = listOf(
            item("a1", bookId = "a", title = "A"),
            item("b1", bookId = "b", title = "B"),
            item("a2", bookId = "a", title = "A"),
        )
        assertEquals(
            "Quotes\n\nA\n\n“a1”\nQuote · Ch · D5\n\n“a2”\nQuote · Ch · D5\n\nB\n\n“b1”\nQuote · Ch · D5\n",
            plain(items),
        )
    }

    @Test fun chronologicalKeepsOrderAndPrintsTitlePerItem() {
        val items = listOf(
            item("a1", bookId = "a", title = "A"),
            item("b1", bookId = "b", title = "B"),
            item("a2", bookId = "a", title = "A"),
        )
        assertEquals(
            "Quotes\n\nA\n“a1”\nQuote · Ch · D5\n\nB\n“b1”\nQuote · Ch · D5\n\nA\n“a2”\nQuote · Ch · D5\n",
            plain(items, QuoteExportGrouping.CHRONOLOGICAL),
        )
    }

    @Test fun removedBooksGroupBySnapshotTitleApartFromExistingBook() {
        val items = listOf(
            item("r1", bookId = null, title = "T"),
            item("e1", bookId = "t", title = "T"),
            item("r2", bookId = null, title = "T"),
        )
        assertEquals(
            "Quotes\n\nT (removed)\n\n“r1”\nQuote · Ch · D5\n\n“r2”\nQuote · Ch · D5\n\nT\n\n“e1”\nQuote · Ch · D5\n",
            plain(items),
        )
    }

    @Test fun markdownQuoteWithNote() {
        assertEquals(
            "# Quotes\n\n## Book\n\n> S\n\n**Note:** n\n\n*Quote · Ch · D5*\n",
            md(listOf(item(note = "n"))),
        )
    }

    @Test fun markdownChronologicalRemovedTitleIsEscaped() {
        assertEquals(
            "# Quotes\n\n### T \\(removed\\)\n\n> S\n\n*Quote · Ch · D5*\n",
            md(listOf(item(bookId = null, title = "T")), QuoteExportGrouping.CHRONOLOGICAL),
        )
    }

    @Test fun markdownUserTextCannotChangeStructure() {
        val out = md(listOf(item(sentence = "*a* _b_\n# c", title = "[x](y)", note = "# heading\n- item", chapterTitle = "`<|~>`")))
        assertEquals(
            "# Quotes\n\n## \\[x\\]\\(y\\)\n\n> \\*a\\* \\_b\\_ \\# c\n\n**Note:** \\# heading \\- item\n\n" +
                "*Quote · \\`\\<\\|\\~\\>\\` · D5*\n",
            out,
        )
        out.lines().forEach { assertFalse(it.startsWith("- ")) }
    }

    @Test fun escapeMarkdownDirectly() {
        assertEquals("\\# heading \\- item", QuoteExportFormatter.escapeMarkdown("# heading\n- item"))
        assertEquals("a\\*b\\_c\\`d", QuoteExportFormatter.escapeMarkdown("a*b_c`d"))
        assertEquals("\\\\ \\! \\+", QuoteExportFormatter.escapeMarkdown("\\ ! +"))
        assertEquals("plain text.", QuoteExportFormatter.escapeMarkdown("  plain\r\n\ttext.  "))
    }

    @Test fun plainTextFlattensLineBreaks() {
        assertTrue(plain(listOf(item(sentence = "one\ntwo\r\n  three"))).contains("“one two three”\n"))
    }

    @Test fun formatExtensionsAndMimeTypes() {
        assertEquals("txt", QuoteExportFormat.PLAIN_TEXT.extension)
        assertEquals("text/plain", QuoteExportFormat.PLAIN_TEXT.mimeType)
        assertEquals("md", QuoteExportFormat.MARKDOWN.extension)
        assertEquals("text/markdown", QuoteExportFormat.MARKDOWN.mimeType)
    }
}
