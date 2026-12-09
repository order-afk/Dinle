package app.dinle.domain.quotes

import app.dinle.data.db.BookmarkEntity

enum class QuoteExportFormat(val extension: String, val mimeType: String) {
    PLAIN_TEXT("txt", "text/plain"),
    MARKDOWN("md", "text/markdown"),
}

/** BY_BOOK: one section per book, in order of each book's first item. CHRONOLOGICAL: the items in the given order. */
enum class QuoteExportGrouping { BY_BOOK, CHRONOLOGICAL }

/**
 * Localized words for an export (the caller reads them from resources; the formatter stays pure, v1.2 spec §2.3).
 * [chapterNumber] is "Chapter %d" for a 1-based number, used when a chapter has no title; [formatDate] renders a
 * saved time ("9 Dec 2026").
 */
data class QuoteExportLabels(
    val documentTitle: String,
    val bookmark: String,
    val quote: String,
    val note: String,
    /** Appended to the title of a book that is no longer in the library, e.g. "removed from library". */
    val removedBook: String,
    val chapterNumber: (Int) -> String,
    val formatDate: (Long) -> String,
)

/**
 * Bookmarks and quotes as a plain-text or Markdown document (v1.2 spec §2.3). Never re-sorts: the caller passes the
 * order it shows. Sentence and note text is printed in full; line breaks inside a sentence become spaces.
 *
 * Plain text (BY_BOOK):
 * ```
 * <documentTitle>
 *
 * <Book title>[ (<removedBook>)]
 *
 * “<sentence>”
 * <Quote|Bookmark> · <chapter> · <date>
 *     <note>: <note text>
 * ```
 * Markdown (BY_BOOK): `# <documentTitle>`, then per book `## <Book title>[ (<removedBook>)]`, then per item
 * `> <sentence>`, an optional `**<note>:** <note text>` line and an `*<Quote|Bookmark> · <chapter> · <date>*` line.
 * Book titles, sentences, notes and chapter titles are Markdown-escaped. CHRONOLOGICAL prints the book title on each
 * item instead of section headings (plain: a `<Book title>` line above the quote; Markdown: `### <Book title>`).
 */
object QuoteExportFormatter {
    /** Characters with Markdown meaning inline; each gets a backslash. */
    private const val MARKDOWN_SPECIAL = "\\`*_{}[]<>()#+-!|~"

    fun format(
        items: List<BookmarkEntity>,
        format: QuoteExportFormat,
        labels: QuoteExportLabels,
        grouping: QuoteExportGrouping = QuoteExportGrouping.BY_BOOK,
    ): String {
        val out = StringBuilder()
        when (format) {
            QuoteExportFormat.PLAIN_TEXT -> out.append(labels.documentTitle).append('\n')
            QuoteExportFormat.MARKDOWN -> out.append("# ").append(escapeMarkdown(labels.documentTitle)).append('\n')
        }
        when (grouping) {
            QuoteExportGrouping.BY_BOOK -> groups(items).forEach { group ->
                out.append('\n')
                val title = bookTitle(group.first(), labels)
                when (format) {
                    QuoteExportFormat.PLAIN_TEXT -> out.append(title).append('\n')
                    QuoteExportFormat.MARKDOWN -> out.append("## ").append(escapeMarkdown(title)).append('\n')
                }
                group.forEach { item(out, it, format, labels, withBook = false) }
            }
            QuoteExportGrouping.CHRONOLOGICAL -> items.forEach { item(out, it, format, labels, withBook = true) }
        }
        return out.toString()
    }

    /** Backslash-escapes Markdown punctuation and flattens line breaks, so user text can never change the structure. */
    fun escapeMarkdown(text: String): String {
        val flat = flatten(text)
        val sb = StringBuilder(flat.length + 8)
        for (c in flat) {
            if (c in MARKDOWN_SPECIAL) sb.append('\\')
            sb.append(c)
        }
        return sb.toString()
    }

    /** Same book = same id; a removed book (null id) is grouped by its title snapshot. */
    private fun groups(items: List<BookmarkEntity>): Collection<List<BookmarkEntity>> =
        items.groupByTo(LinkedHashMap()) { it.bookId ?: "\u0000" + it.bookTitleSnapshot }.values

    private fun bookTitle(item: BookmarkEntity, labels: QuoteExportLabels): String {
        val title = flatten(item.bookTitleSnapshot)
        return if (item.bookId == null) "$title (${labels.removedBook})" else title
    }

    private fun item(out: StringBuilder, item: BookmarkEntity, format: QuoteExportFormat, labels: QuoteExportLabels, withBook: Boolean) {
        val kind = if (item.isQuote) labels.quote else labels.bookmark
        val chapter = item.chapterTitleSnapshot?.let(::flatten)?.takeIf { it.isNotBlank() } ?: labels.chapterNumber(item.chapterIndex + 1)
        val date = labels.formatDate(item.createdAtEpochMs)
        val note = item.note?.trim()?.takeIf { it.isNotEmpty() }
        out.append('\n')
        when (format) {
            QuoteExportFormat.PLAIN_TEXT -> {
                if (withBook) out.append(bookTitle(item, labels)).append('\n')
                out.append('“').append(flatten(item.sentenceText)).append("”\n")
                out.append(kind).append(" · ").append(chapter).append(" · ").append(date).append('\n')
                if (note != null) out.append("    ").append(labels.note).append(": ").append(flatten(note)).append('\n')
            }
            QuoteExportFormat.MARKDOWN -> {
                if (withBook) out.append("### ").append(escapeMarkdown(bookTitle(item, labels))).append("\n\n")
                out.append("> ").append(escapeMarkdown(item.sentenceText)).append("\n\n")
                if (note != null) {
                    out.append("**").append(escapeMarkdown(labels.note)).append(":** ").append(escapeMarkdown(note)).append("\n\n")
                }
                out.append('*').append(escapeMarkdown("$kind · $chapter · $date")).append("*\n")
            }
        }
    }

    /** One line: runs of whitespace (line breaks included) become one space. */
    private fun flatten(text: String): String = text.trim().replace(Regex("\\s+"), " ")
}
