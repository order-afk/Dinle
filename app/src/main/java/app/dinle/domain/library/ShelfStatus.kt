package app.dinle.domain.library

/** A book's place on the shelf (v1.1 spec §3.4). Stored by [name] in `books.shelfStatus`. */
enum class ShelfStatus {
    /** Shown as "Up Next": imported, not started. */
    UNREAD,
    READING,
    FINISHED;

    companion object {
        /** Unknown or missing values read as [UNREAD], so a bad row never hides a book. */
        fun fromStored(value: String?): ShelfStatus = entries.firstOrNull { it.name == value } ?: UNREAD
    }
}
