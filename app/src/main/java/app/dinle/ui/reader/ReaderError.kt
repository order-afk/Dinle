package app.dinle.ui.reader

/** Why the reader shows no text. The cause itself goes to the log only; the screen words it in the UI language. */
sealed interface ReaderError {
    data object BookMissing : ReaderError
    data object ChapterUnreadable : ReaderError
}

/**
 * Only a book whose EPUB is on this phone opens ([epubMissing] false). A pending one (v1.3 spec §4: restored, its
 * EPUB not linked yet) or a missing row (null) shows [ReaderError.BookMissing]: no route should open those, and if
 * one does (a tap racing the quotes archive's pending list), nothing tries to read a file that is not there.
 */
fun opensInReader(epubMissing: Boolean?): Boolean = epubMissing == false
