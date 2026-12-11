package app.dinle.core.cast

import app.dinle.core.model.BlockKind
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.ChapterText
import app.dinle.core.text.RomanNumerals

/**
 * v1.5.0 spec §2.2, DRAMA: play scripts. A block that starts with a name in capitals and a period, colon or dash is a
 * speaker cue ("HAMLET." alone, or "BERNARDO. Who's there?"); the speech runs on through the following blocks until
 * the next cue, a heading or a structural line ("ACT I", "Perde II"). Stage directions and bracketed asides stay with
 * the narrator and do not end the speech.
 */
internal class DramaScanner(private val language: BookLanguage) : CastScanner() {
    /** Speaker cues found, and blocks that held one (the DRAMA threshold compares these with all paragraphs). */
    var cues: Int = 0
        private set

    fun scan(chapter: ChapterText) {
        var active: String? = null // a speech never runs on into the next spine item
        for (block in chapter.blocks) {
            val text = chapter.text
            if (block.kind == BlockKind.HEADING || isStructural(text, block.start, block.end)) {
                active = null
                continue
            }
            val cue = parseCue(text, block.start, block.end)
            if (cue != null) {
                val key = CastNames.key(cue.name, language)
                cues++
                stats(key).also {
                    it.utterances++
                    it.saw(cue.name)
                }
                addRange(chapter, cue.start, cue.end, key, isCue = true)
                active = key
                CastText.withoutBrackets(text, cue.end, block.end).forEach { addRange(chapter, it.first, it.last + 1, key) }
                continue
            }
            if (isStageDirection(text, block.start, block.end)) continue
            val speaker = active ?: continue
            CastText.withoutBrackets(text, block.start, block.end).forEach { addRange(chapter, it.first, it.last + 1, speaker) }
        }
    }

    /** [start, end) covers the cue token with its punctuation ("HAMLET."); [name] is the name as printed. */
    data class Cue(val name: String, val start: Int, val end: Int)

    fun parseCue(text: String, from: Int, to: Int): Cue? {
        var i = from
        while (i < to && text[i].isWhitespace()) i++
        val nameStart = i
        var tokens = 0
        var letters = 0
        while (true) {
            if (i >= to || !text[i].isLetter() || !text[i].isUpperCase()) return null
            while (i < to && (text[i].isLetter() || text[i] == '\'' || text[i] == '’' || text[i] == '-')) {
                if (text[i].isLowerCase()) return null // "Hamlet." or "HAMLET's" is prose, not a cue
                if (text[i].isLetter()) letters++
                i++
            }
            tokens++
            val nextIsWord = i + 1 < to && text[i] == ' ' && text[i + 1].isLetter() && text[i + 1].isUpperCase()
            if (nextIsWord && tokens < MAX_NAME_WORDS) i++ else break
        }
        val nameEnd = i
        val cueEnd: Int = when {
            i >= to -> i // the name alone on its line
            text[i] == '.' || text[i] == ':' -> i + 1
            text[i] == ' ' && i + 1 < to && text[i + 1] in DASHES -> i + 2
            text[i] in DASHES -> i + 1
            else -> return null
        }
        if (cueEnd < to && !text[cueEnd].isWhitespace()) return null
        if (letters < 2 || nameEnd - nameStart > MAX_NAME_CHARS) return null
        val name = text.substring(nameStart, nameEnd)
        val words = CastNames.tokens(CastNames.key(name, language))
        if (words.isEmpty() || words.first() in CastLexicon.structuralWords || words.first() in CastLexicon.notNames) return null
        if (words.all { RomanNumerals.value(it.uppercase()) != null }) return null // "II." opens a list item
        return Cue(name, nameStart, cueEnd)
    }

    /**
     * "ACT I", "SCENE II. A room in the castle.", "Perde I, Sahne II", "THE END": play structure, read by the narrator.
     * A structural word must be followed by a number or stand in an all-capitals line, so a speech line such as
     * "Part of me would stay." is never taken for one.
     */
    private fun isStructural(text: String, from: Int, to: Int): Boolean {
        if (to - from > MAX_STRUCTURAL_CHARS) return false
        val words = CastText.words(text, from, to)
        val first = words.firstOrNull()?.bare?.lowercase(language.locale) ?: return false
        val allCaps = (from until to).none { text[it].isLowerCase() }
        if (allCaps && words.joinToString(" ") { it.bare.lowercase(language.locale) } in ENDINGS) return true
        val second = words.getOrNull(1)?.bare
        // "Birinci Perde", "First Act": a number word before the structural word.
        if (second != null && isNumeral(first) && second.lowercase(language.locale) in CastLexicon.structuralWords) return true
        if (first !in CastLexicon.structuralWords) return false
        return allCaps || (second != null && isNumeral(second))
    }

    private fun isNumeral(word: String): Boolean =
        word.all { it.isDigit() } || RomanNumerals.value(word.uppercase()) != null ||
            word.lowercase(language.locale) in CastLexicon.numberWords

    private fun isStageDirection(text: String, from: Int, to: Int): Boolean {
        var s = from
        var e = to
        while (s < e && text[s].isWhitespace()) s++
        while (e > s && (text[e - 1].isWhitespace() || text[e - 1] == '.')) e--
        if (e <= s) return true
        if ((text[s] == '[' && text[e - 1] == ']') || (text[s] == '(' && text[e - 1] == ')')) return true
        if (to - from > MAX_DIRECTION_CHARS) return false
        val first = CastText.words(text, s, e).firstOrNull() ?: return false
        return first.bare.lowercase(language.locale) in CastLexicon.stageDirectionStarts
    }

    private companion object {
        const val DASHES = "—–"
        const val MAX_NAME_WORDS = 4
        const val MAX_NAME_CHARS = 32
        const val MAX_STRUCTURAL_CHARS = 80
        const val MAX_DIRECTION_CHARS = 160
        val ENDINGS: Set<String> = setOf("the end", "finis", "son", "perde sonu", "oyunun sonu")
    }
}
