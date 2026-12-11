package app.dinle.ui.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import app.dinle.core.search.SearchHit

/**
 * The match's `[start, end)` inside a snippet of [snippetLength] chars, clamped into the snippet; null when nothing
 * of it is left. The searcher's indices are right by construction, but a span outside the text would crash the row,
 * so the UI never trusts them blindly.
 */
internal fun snippetMatchRange(snippetLength: Int, matchStart: Int, matchLength: Int): IntRange? {
    if (snippetLength <= 0 || matchLength <= 0) return null
    val start = matchStart.coerceIn(0, snippetLength)
    val end = (matchStart.toLong() + matchLength).coerceIn(start.toLong(), snippetLength.toLong()).toInt()
    return if (end > start) start until end else null
}

/** The hit's snippet with the match drawn in [highlight] (§13.4: primary colour, medium weight). */
internal fun highlightedSnippet(hit: SearchHit, highlight: SpanStyle): AnnotatedString {
    val snippet = hit.snippet
    val range = snippetMatchRange(snippet.length, hit.snippetMatchStart, hit.snippetMatchLength)
        ?: return AnnotatedString(snippet)
    return buildAnnotatedString {
        append(snippet, 0, range.first)
        withStyle(highlight) { append(snippet, range.first, range.last + 1) }
        append(snippet, range.last + 1, snippet.length)
    }
}
