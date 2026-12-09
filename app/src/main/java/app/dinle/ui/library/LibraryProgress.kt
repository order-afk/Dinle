package app.dinle.ui.library

import app.dinle.core.model.Book
import app.dinle.core.model.ReadingPosition

/**
 * How far into [book] the saved [position] is, 0..100. A pending book (v1.3) has its chapter skeleton from the
 * backup, so the same arithmetic gives the progress it had on the other phone.
 */
fun bookPercent(book: Book, position: ReadingPosition?): Int {
    val total = book.totalChars
    val chapter = position?.let { book.chapters.getOrNull(it.chapterIndex) }
    if (total == 0 || chapter == null) return 0
    return ((chapter.startCharInBook + position.charOffset).toLong() * 100 / total).toInt().coerceIn(0, 100)
}
