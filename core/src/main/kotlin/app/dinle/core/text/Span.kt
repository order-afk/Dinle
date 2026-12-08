package app.dinle.core.text

/** Half-open [start, end) range into a block's cleaned text. */
data class Span(val start: Int, val end: Int) {
    val length: Int get() = end - start
}
