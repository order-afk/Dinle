package app.dinle.core.cast

import app.dinle.core.model.ChapterText

/** What one scanner learned about one raw name key over the book. */
internal class NameStats {
    var utterances: Int = 0
    var evidence: TraitEvidence = TraitEvidence()

    /** Spellings as printed, with how often each was seen (first seen wins a tie). */
    val surfaces: LinkedHashMap<String, Int> = LinkedHashMap()

    fun saw(surface: String) {
        surfaces[surface] = (surfaces[surface] ?: 0) + 1
    }

    fun mostUsedSurface(): String = surfaces.entries.maxByOrNull { it.value }?.key.orEmpty()
}

/** Common state of the DRAMA and PROSE scanners: raw spans keyed by the name as found, and stats per key. */
internal abstract class CastScanner {
    val spans: ArrayList<SpeakerSpan> = ArrayList()
    val names: LinkedHashMap<String, NameStats> = LinkedHashMap()

    fun stats(key: String): NameStats = names.getOrPut(key) { NameStats() }

    /** False for a name the scanner found but does not trust as a person (ProseScanner: a sentence-start word). */
    open fun acceptsName(key: String): Boolean = true

    /** Evidence for [key] gathered outside its own lines (DramaScanner: words around mentions of the name). */
    open fun contextEvidence(key: String): TraitEvidence = TraitEvidence()

    /**
     * Records [start, end) as spoken by [key], one span per segment it touches (a span never crosses a sentence), each
     * trimmed of surrounding whitespace. Empty pieces are dropped.
     */
    fun addRange(chapter: ChapterText, start: Int, end: Int, key: String, isCue: Boolean = false) {
        if (end <= start || chapter.segments.isEmpty()) return
        var i = chapter.segmentIndexAt(start)
        if (i < 0) return
        while (i < chapter.segments.size) {
            val seg = chapter.segments[i]
            if (seg.start >= end) break
            var s = maxOf(start, seg.start)
            var e = minOf(end, seg.end)
            while (s < e && chapter.text[s].isWhitespace()) s++
            while (e > s && chapter.text[e - 1].isWhitespace()) e--
            if (e > s) spans += SpeakerSpan(chapter.chapterIndex, i, s, e, key, isCue)
            i++
        }
    }
}

/** One word of a block, with its place in the chapter text. [bare] has no surrounding punctuation. */
internal data class Word(val text: String, val start: Int, val end: Int) {
    val bare: String get() = text.trim { !it.isLetterOrDigit() && it != '\'' && it != '’' && it != '-' }

    /** The word ends a sentence or clause ("John." / "John,"): a name cannot run on past it. */
    val endsPhrase: Boolean get() = text.lastOrNull()?.let { it in ".,;:!?…\"”»)" } ?: false

    val isCapitalized: Boolean get() = bare.firstOrNull()?.isUpperCase() == true

    /** The word closes a sentence ("there." / "now?” "): context stops at it. */
    val endsSentence: Boolean get() = text.trimEnd('"', '”', '»', ')', '’').lastOrNull()?.let { it in ".!?…" } ?: false
}

internal object CastText {
    private val wordPattern = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}\\p{M}'’.\\-]*[,;:!?…\"”»)]*")

    fun words(text: String, from: Int, to: Int): List<Word> =
        wordPattern.findAll(text.subSequence(from, to)).map { Word(it.value, from + it.range.first, from + it.range.last + 1) }.toList()

    fun hasLetterOrDigit(text: CharSequence, from: Int, to: Int): Boolean {
        for (i in from until to) if (text[i].isLetterOrDigit()) return true
        return false
    }

    /** [from, to) minus every `[...]` and `(...)` part: stage business inside a speech stays with the narrator. */
    fun withoutBrackets(text: String, from: Int, to: Int): List<IntRange> {
        val out = ArrayList<IntRange>()
        var pieceStart = from
        var i = from
        while (i < to) {
            val close = when (text[i]) {
                '[' -> ']'
                '(' -> ')'
                else -> null
            }
            if (close != null) {
                val j = text.indexOf(close, i + 1).takeIf { it in (i + 1) until to }
                if (j != null) {
                    if (i > pieceStart) out += pieceStart until i
                    pieceStart = j + 1
                    i = j + 1
                    continue
                }
            }
            i++
        }
        if (pieceStart < to) out += pieceStart until to
        return out.filter { hasLetterOrDigit(text, it.first, it.last + 1) }
    }
}
