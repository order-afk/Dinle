package app.dinle.ui.reader

/** Why the reader shows no text. The cause itself goes to the log only; the screen words it in the UI language. */
sealed interface ReaderError {
    data object BookMissing : ReaderError
    data object ChapterUnreadable : ReaderError
}
