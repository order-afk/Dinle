package app.dinle.data.repository

import app.dinle.core.model.Book
import app.dinle.domain.library.ShelfStatus
import java.time.LocalDate

/** A book as the v1.1 screens see it: the frozen [Book] contract plus the shelf state stored beside it. */
data class LibraryBook(
    val book: Book,
    /** Characters in the whole book; 0 = unknown (RemainingTimeEstimator then returns null). */
    val estimatedChars: Long,
    val status: ShelfStatus,
    val finishedAtEpochMs: Long?,
    val addedAtMillis: Long,
    /** Custom shelves this book is on. */
    val shelfIds: Set<Long>,
    /** v1.3: restored from a backup, EPUB not on this device yet ("EPUB pending"); never opened or played. */
    val epubMissing: Boolean = false,
)

/** A user's custom shelf. */
data class Shelf(val id: Long, val name: String, val sortOrder: Int)

/** Outcome of creating or renaming a shelf; the screen maps it to a message. */
sealed interface ShelfResult {
    data class Ok(val id: Long) : ShelfResult
    /** Empty after trimming. */
    data object Blank : ShelfResult
    /** Another shelf already has this name, ignoring case (Turkish-aware). */
    data object Duplicate : ShelfResult
}

/** Active seconds on one local day (reading + listening). */
data class DayTotal(val date: LocalDate, val seconds: Long)

/** Seconds by mode and by book language over a range. */
data class StatsBreakdown(
    val listenSeconds: Long = 0,
    val readSeconds: Long = 0,
    val turkishSeconds: Long = 0,
    val englishSeconds: Long = 0,
    /** Sessions whose book language was unknown. */
    val otherSeconds: Long = 0,
) {
    val totalSeconds: Long get() = listenSeconds + readSeconds
}
