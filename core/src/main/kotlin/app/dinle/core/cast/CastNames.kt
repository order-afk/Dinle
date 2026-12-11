package app.dinle.core.cast

import app.dinle.core.model.BookLanguage
import app.dinle.core.text.RomanNumerals
import java.text.Normalizer

/** Name keys and display forms. Every case change uses the book's locale (Turkish İ/ı, CLAUDE.md). */
object CastNames {
    private val spaces = Regex("\\s+")

    /** The identity of a name within a book: NFC, trimmed, single-spaced, lowercase in [language]'s locale. */
    fun key(name: String, language: BookLanguage): String =
        Normalizer.normalize(name, Normalizer.Form.NFC).trim().replace(spaces, " ").lowercase(language.locale)

    /** Words of a key, without the periods of abbreviated titles ("mr. darcy" → [mr, darcy]). */
    fun tokens(key: String): List<String> = key.split(' ').map { it.trim('.', ',', '\'', '’') }.filter { it.isNotEmpty() }

    /** The words that are not titles: what a one-word name is compared with ("mr. darcy" → [darcy]). */
    fun coreTokens(key: String): List<String> = tokens(key).filter { it !in CastLexicon.nameTitles }

    /**
     * How a name is shown. A name printed in capitals (play cues: "KING CLAUDIUS") is title-cased word by word; any
     * other spelling is kept as the book prints it.
     */
    fun display(surface: String, language: BookLanguage): String {
        val clean = Normalizer.normalize(surface, Normalizer.Form.NFC).trim().replace(spaces, " ")
        val letters = clean.filter { it.isLetter() }
        if (letters.isEmpty() || letters.any { it.isLowerCase() }) return clean
        return clean.split(' ').joinToString(" ") { word -> titleCase(word, language) }
    }

    private fun titleCase(word: String, language: BookLanguage): String {
        val lower = word.lowercase(language.locale)
        val first = lower.indexOfFirst { it.isLetter() }
        if (first < 0) return lower
        // "i" → "İ" in Turkish: uppercase() with the locale, never Char.titlecase() (locale-blind).
        return lower.substring(0, first) + lower.substring(first, first + 1).uppercase(language.locale) + lower.substring(first + 1)
    }

    /**
     * v1.5.0 device fix: what the engine reads for a spoken cue. A word in capitals of two or more letters ("KING.",
     * "FIRST CLOWN.", "GUERNSEY-MAN") is title-cased so it is said as a word, not spelled K-I-N-G; Roman numerals
     * ("HENRY V", "II") stay. The result has the same length as [text], so nothing downstream shifts; the display text
     * itself is never changed (this runs on a copy handed to synthesis).
     */
    fun speakableCue(text: String, language: BookLanguage): String {
        val out = StringBuilder(text)
        var i = 0
        while (i < text.length) {
            if (!text[i].isLetter()) {
                i++
                continue
            }
            var j = i
            while (j < text.length && text[j].isLetter()) j++
            val word = text.substring(i, j)
            if (word.length >= 2 && word.none { it.isLowerCase() } && RomanNumerals.value(word) == null) {
                for (k in i + 1 until j) out.setCharAt(k, lowerOne(text[k], language))
            }
            i = j
        }
        return out.toString()
    }

    /**
     * v1.5.0 device fix 7: a speech part sent to the engine on its own must end like a sentence. Supertonic predicts
     * one duration for each call, and a fragment that stops mid-verse ("…this good lesson keep") or on a comma is given
     * too little time and comes out rushed. So a closing period is added to the engine's string, before any closing
     * quote or bracket, and a trailing comma or dash becomes that period. A part that already ends on `. ? ! : ; …` is
     * returned as it is. This runs on the speech string only: the page and its offsets never see it.
     */
    fun closedSpeech(text: String): String {
        var end = text.length
        while (end > 0 && (text[end - 1] in SPEECH_CLOSERS || text[end - 1].isWhitespace())) end--
        if (end == 0) return text
        val last = text[end - 1]
        if (last in SPEECH_STOPS) return text
        val body = if (last in SOFT_ENDS) text.substring(0, end - 1).trimEnd() else text.substring(0, end)
        return body + "." + text.substring(end)
    }

    /** Whether display text [start, end) ends a sentence (`.` `?` `!` `…`, then any closing quotes or brackets). */
    fun endsSentence(text: CharSequence, start: Int, end: Int): Boolean {
        var e = end
        while (e > start && (text[e - 1] in DISPLAY_CLOSERS || text[e - 1].isWhitespace())) e--
        return e > start && text[e - 1] in SENTENCE_MARKS
    }

    // Speech strings are normalized, so double quotes are already '"'. A plain ' is not a closer: it may be an elision.
    private const val SPEECH_CLOSERS = "\"”»)]"
    private const val SPEECH_STOPS = ".?!:;…"
    private const val SOFT_ENDS = ",-—–"
    private const val DISPLAY_CLOSERS = "\"”’'»)]"
    private const val SENTENCE_MARKS = ".?!…"

    /** One char lowercased in the book's locale (Turkish I → ı), kept to one char so offsets stay. */
    private fun lowerOne(c: Char, language: BookLanguage): Char {
        val lower = c.toString().lowercase(language.locale)
        return if (lower.length == 1) lower[0] else c.lowercaseChar()
    }

    /** "Ali'ye" → "Ali", "Ayşe’nin" → "Ayşe": a Turkish case suffix after an apostrophe is not part of the name. */
    fun stripSuffix(word: String): String {
        val cut = word.indexOfFirst { it == '\'' || it == '’' }
        return if (cut > 0) word.substring(0, cut) else word
    }
}
