package app.dinle.core.cast

import app.dinle.core.model.BlockKind
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.ChapterText

/**
 * v1.5.0 spec §2.2, PROSE: quoted dialogue in novels. Per paragraph block it finds the spoken parts (English quotes,
 * Turkish guillemets and dash dialogue), attributes each to a speaker from a speech verb next to a name or pronoun,
 * and fills unattributed lines only where the conversation makes the speaker certain (the paragraph's own speaker, a
 * quote continued from the last paragraph, or strict two-person alternation). Anything else stays with the narrator.
 */
internal class ProseScanner(private val language: BookLanguage) : CastScanner() {
    /** Quotes attributed through a speech verb (turn-taking does not count): the PROSE threshold. */
    var attributed: Int = 0
        private set

    /** Every spoken part found, attributed or not: the prose dialogue a play's cues are weighed against. */
    var dialogueLines: Int = 0
        private set

    /** A spoken part of a block: [start, end) is what the character says (quote marks included, a leading dash not). */
    data class Quote(val start: Int, val end: Int, val openAtEnd: Boolean)

    private class Conversation {
        val speakers: LinkedHashSet<String> = LinkedHashSet()
        var last: String? = null
        var openSpeaker: String? = null
        val recent: ArrayDeque<String> = ArrayDeque()

        fun reset() {
            speakers.clear()
            last = null
            openSpeaker = null
        }

        fun spoke(key: String) {
            speakers += key
            last = key
            recent.remove(key)
            recent.addFirst(key)
            while (recent.size > RECENT) recent.removeLast()
        }

        /** The other of exactly two speakers, if the last line was one of them. */
        fun nextInTurn(): String? {
            if (speakers.size != 2) return null
            val last = last ?: return null
            return speakers.firstOrNull { it != last }
        }
    }

    /** How often each word was seen capitalised inside a sentence, not at its start: names are, common words are not. */
    private val midSentenceCaps: HashMap<String, Int> = HashMap()

    /**
     * v1.5.0 device fix (Frankenstein, Kuyucaklı Yusuf): a name is trusted when each of its words is a known given name
     * or title, or was seen capitalised inside a sentence somewhere in the book. A word only ever capitalised at a
     * sentence start or after a dash ("Genç dedi…", "Sıra sende, dedi") is an ordinary word, not a person.
     */
    override fun acceptsName(key: String): Boolean = CastNames.coreTokens(key).all { t -> isKnownName(t) || (midSentenceCaps[t] ?: 0) > 0 }

    private fun isKnownName(word: String): Boolean =
        CastLexicon.givenNameGender(word, language) != null || word in CastLexicon.maleTitles ||
            word in CastLexicon.femaleTitles || word in CastLexicon.nameTitles

    private fun countMidSentenceCaps(text: String, from: Int, to: Int) {
        var previous: Word? = null
        for (w in CastText.words(text, from, to)) {
            val prev = previous
            previous = w
            if (prev == null) continue
            // "Mr." and "M." end in a period but not a sentence: "said M. Waldman" is mid-sentence.
            val afterTitle = isAbbreviatedTitle(prev.bare.lowercase(language.locale).trimEnd('.'))
            if ((prev.endsSentence && !afterTitle) || prev.text.last() == ':') continue
            if ((prev.end until w.start).any { text[it] in OPENERS }) continue
            if (!w.isCapitalized) continue
            val key = CastNames.stripSuffix(w.bare).lowercase(language.locale)
            midSentenceCaps[key] = (midSentenceCaps[key] ?: 0) + 1
        }
    }

    fun scan(chapter: ChapterText) {
        val text = chapter.text
        chapter.blocks.forEach { if (it.kind != BlockKind.HEADING) countMidSentenceCaps(text, it.start, it.end) }
        val useSingle = prefersSingleQuotes(chapter)
        val talk = Conversation()
        for (block in chapter.blocks) {
            if (block.kind == BlockKind.HEADING) {
                talk.reset()
                continue
            }
            val quotes = findQuotes(text, block.start, block.end, useSingle)
            if (quotes.isEmpty()) {
                if (block.end - block.start > RUN_BREAK_CHARS) talk.reset()
                talk.openSpeaker = null
                continue
            }
            dialogueLines += quotes.size
            val found: List<String?> = quotes.indices.map { attribute(text, block.start, block.end, quotes, it, talk) }
            val blockSpeakers = found.filterNotNull().toSet()
            val startsWithOpenQuote = quotes.first().start - block.start <= 1
            val resolved = quotes.indices.map { i ->
                found[i] ?: when {
                    i == 0 && startsWithOpenQuote && talk.openSpeaker != null -> talk.openSpeaker
                    blockSpeakers.size == 1 -> blockSpeakers.first()
                    blockSpeakers.isEmpty() && quotes.size == 1 -> talk.nextInTurn()
                    else -> null
                }
            }
            for (i in quotes.indices) {
                val key = resolved[i] ?: continue
                val q = quotes[i]
                stats(key).utterances++
                addRange(chapter, q.start, q.end, key)
                if (talk.speakers.size >= 2 && key !in talk.speakers) {
                    // A third voice: alternation is no longer certain until the conversation ends.
                    talk.reset()
                }
                talk.spoke(key)
            }
            talk.openSpeaker = if (quotes.last().openAtEnd) resolved.last() else null
            if (language == BookLanguage.EN) countPronouns(text, block.start, block.end, quotes, blockSpeakers)
        }
    }

    // ---- finding quotes ----

    /** ‘single quotes’ count as dialogue only in a chapter that has no double-quote or dash dialogue at all. */
    private fun prefersSingleQuotes(chapter: ChapterText): Boolean {
        var single = 0
        for (b in chapter.blocks) {
            val first = firstNonSpace(chapter.text, b.start, b.end) ?: continue
            when (chapter.text[first]) {
                '‘' -> single++
                '“', '"', '«', '—', '–' -> return false
            }
        }
        return single >= MIN_SINGLE_QUOTE_BLOCKS
    }

    fun findQuotes(text: String, from: Int, to: Int, useSingle: Boolean): List<Quote> {
        val first = firstNonSpace(text, from, to) ?: return emptyList()
        if (text[first] in DASHES) return dashQuotes(text, first, to)
        val out = ArrayList<Quote>()
        var i = from
        var openAt = -1
        var closer = ' '
        while (i < to) {
            val c = text[i]
            if (openAt < 0) {
                val expected = when {
                    c == '“' -> '”'
                    c == '«' -> '»'
                    c == '"' && opensHere(text, i, from) -> '"'
                    useSingle && c == '‘' && opensHere(text, i, from) -> '’'
                    else -> null
                }
                if (expected != null) {
                    openAt = i
                    closer = expected
                }
            } else if (c == closer && (closer != '’' || i + 1 >= to || !text[i + 1].isLetter())) {
                if (CastText.hasLetterOrDigit(text, openAt, i)) out += Quote(openAt, i + 1, openAtEnd = false)
                openAt = -1
            }
            i++
        }
        if (openAt >= 0 && CastText.hasLetterOrDigit(text, openAt, to)) out += Quote(openAt, trimEnd(text, openAt, to), openAtEnd = true)
        return out
    }

    private fun opensHere(text: String, i: Int, from: Int): Boolean =
        i == from || text[i - 1].isWhitespace() || text[i - 1] in "([—–-:;,"

    /**
     * Dash dialogue ("— Gel, — dedi Ali. — Otur."): the parts between spaced dashes alternate speech and narration,
     * starting with speech. A speech part that runs into "dedi Ali" without a closing dash is cut before the verb.
     */
    private fun dashQuotes(text: String, first: Int, to: Int): List<Quote> {
        val dashes = (first until to).filter { i -> text[i] in DASHES && (i == first || text[i - 1].isWhitespace()) }
        val out = ArrayList<Quote>()
        // A dash either opens speech or, mid-line, closes it ("— Gel, — dedi Ali. — Hemen."). When a speech verb has
        // already ended the speech without a dash ("— Peki, dedi Ali. — Yarın…"), the next dash opens speech again.
        var speaking = true
        for (k in dashes.indices) {
            if (!speaking) {
                speaking = true
                continue
            }
            var s = dashes[k] + 1
            val e = if (k + 1 < dashes.size) dashes[k + 1] else to
            while (s < e && text[s].isWhitespace()) s++
            val trimmed = trimEnd(text, s, e)
            val end = cutBeforeSpeechVerb(text, s, trimmed)
            if (end > s && CastText.hasLetterOrDigit(text, s, end)) out += Quote(s, end, openAtEnd = false)
            speaking = end < trimmed
        }
        return out
    }

    /** "Gel, dedi Ali." → "Gel,": the first speech verb after `, . ! ? …` ends the spoken part. */
    private fun cutBeforeSpeechVerb(text: String, from: Int, to: Int): Int {
        val words = CastText.words(text, from, to)
        for (w in 1 until words.size) {
            if (!words[w - 1].endsPhrase) continue
            if (isSpeechVerb(words[w])) return words[w - 1].end
        }
        return to
    }

    // ---- attribution ----

    /** The speaker key of quote [index] from the narration right after it, else right before it; null when unsure. */
    private fun attribute(text: String, from: Int, to: Int, quotes: List<Quote>, index: Int, talk: Conversation): String? {
        val q = quotes[index]
        val afterEnd = minOf(quotes.getOrNull(index + 1)?.start ?: to, q.end + WINDOW_CHARS)
        val beforeStart = maxOf(quotes.getOrNull(index - 1)?.end ?: from, q.start - WINDOW_CHARS)
        val found = speakerIn(CastText.words(text, q.end, afterEnd), after = true, talk)
            ?: speakerIn(CastText.words(text, beforeStart, q.start), after = false, talk)
            ?: return null
        attributed++
        return found
    }

    /** Finds "said John" / "John said" / "he said" / "dedi Ali" / "Ali … dedi" in [words]. */
    private fun speakerIn(words: List<Word>, after: Boolean, talk: Conversation): String? {
        if (words.isEmpty()) return null
        // After a quote the verb comes early ("said John."); before one it comes last ("John said, ").
        val verbs = words.indices.filter { isSpeechVerb(words[it]) }
        val v = (if (after) verbs.firstOrNull() else verbs.lastOrNull()) ?: return null
        if (after && words.subList(0, v).any { it.endsPhrase && it.text.last() in ".!?" }) return null // another sentence
        // "said the Captain": an English article may stand between the verb and a capitalised title.
        val next = if (language == BookLanguage.EN && words.getOrNull(v + 1)?.bare?.lowercase(language.locale) == "the") v + 2 else v + 1
        nameAt(words, next, forward = true)?.let { return it }
        pronounAt(words, v + 1, talk)?.let { return it }
        // "dedi sonunda Ali", "said softly Anne": one or two lowercase words may stand between the verb and the name.
        var n = v + 1
        while (n < words.size && n - v <= MAX_SKIPPED_WORDS && !words[n].isCapitalized && !words[n].endsPhrase &&
            pronounGender(words[n]) == null && !isSpeechVerb(words[n])
        ) {
            n++
            if (n < words.size && words[n].isCapitalized) {
                nameAt(words, n, forward = true)?.let { return it }
                break
            }
        }
        var p = v - 1
        // Skip one or two lowercase words between name and verb ("John quietly said", "Ali gülerek dedi").
        var skipped = 0
        while (p >= 0 && skipped < MAX_SKIPPED_WORDS && !words[p].isCapitalized && pronounGender(words[p]) == null &&
            !words[p].endsPhrase
        ) {
            p--
            skipped++
        }
        if (p < 0) return null
        pronounAt(words, p, talk)?.let { return it }
        return nameAt(words, p, forward = false)
    }

    private fun isSpeechVerb(word: Word): Boolean = word.bare.lowercase(language.locale) in CastLexicon.speechVerbs(language)

    private fun pronounGender(word: Word): VoiceGender? {
        if (language != BookLanguage.EN) return null
        return when (word.bare.lowercase(language.locale)) {
            "he" -> VoiceGender.MALE
            "she" -> VoiceGender.FEMALE
            else -> null
        }
    }

    /** "he said": the most recent speaker of this chapter whose name reads as that gender. */
    private fun pronounAt(words: List<Word>, i: Int, talk: Conversation): String? {
        val gender = words.getOrNull(i)?.let(::pronounGender) ?: return null
        return talk.recent.firstOrNull { key ->
            val stats = names[key] ?: return@firstOrNull false
            CharacterTraitInferrer.infer(stats.mostUsedSurface(), language, stats.evidence).gender == gender
        }?.also { key -> stats(key).evidence += pronounVote(gender) }
    }

    /**
     * A name of up to three capitalised words, with titles ("Mr. Darcy", "Ali Bey", "the Captain"), starting at [i] and
     * read [forward] or backwards. Records the surface spelling and an age word right before it ("old Jolyon").
     */
    private fun nameAt(words: List<Word>, i: Int, forward: Boolean): String? {
        val picked = ArrayList<Word>()
        var j = i
        while (j in words.indices && picked.size < MAX_NAME_WORDS + 1) {
            val w = words[j]
            if (!w.isCapitalized) break
            val bare = CastNames.stripSuffix(w.bare)
            val lower = bare.lowercase(language.locale).trimEnd('.')
            val isTitle = lower in CastLexicon.nameTitles || lower in CastLexicon.maleTitles || lower in CastLexicon.femaleTitles
            if (!isTitle && lower in CastLexicon.notNames) break
            if (!isTitle && language == BookLanguage.TR && (lower in CastLexicon.turkishProseStopWords || hasTurkishCaseEnding(lower))) break
            if (forward) picked += w else picked.add(0, w)
            // A name ends at punctuation: "said John. Then Mary…" stops after John; backwards, punctuation before ends it.
            if (forward && w.endsPhrase && !isAbbreviatedTitle(lower)) break
            j += if (forward) 1 else -1
            if (!forward && j >= 0 && words[j].endsPhrase && !isAbbreviatedTitle(words[j].bare.lowercase(language.locale).trimEnd('.'))) break
        }
        if (picked.isEmpty()) return null
        val parts = picked.map { CastNames.stripSuffix(it.bare) }
        val lowers = parts.map { it.lowercase(language.locale) }
        // A lone abbreviation ("Mr.") is not a name; a lone title word ("Captain", "King") is.
        if (lowers.all { isAbbreviatedTitle(it) }) return null
        // A single letter is an initial, never a whole name ("M" of "M. Waldman" read on its own).
        if (lowers.filterNot { isAbbreviatedTitle(it) }.all { it.trimEnd('.').length < 2 }) return null
        val surface = parts.indices.joinToString(" ") { k -> if (isAbbreviatedTitle(lowers[k])) parts[k] + "." else parts[k] }
        val key = CastNames.key(surface, language)
        val stats = stats(key)
        stats.saw(surface)
        val before = if (forward) i - 1 else j
        words.getOrNull(before)?.bare?.lowercase(language.locale)?.let { w ->
            if (w in CastLexicon.youngWords) stats.evidence += TraitEvidence(youngHints = 1)
            if (w in CastLexicon.matureWords) stats.evidence += TraitEvidence(matureHints = 1)
        }
        return key
    }

    private fun isAbbreviatedTitle(lower: String): Boolean =
        lower in ABBREVIATED_TITLES || (language == BookLanguage.EN && lower == MONSIEUR)

    /**
     * "Köylere", "Evdeki", "Kasabadan": a Turkish plural or case ending glued on without an apostrophe marks an
     * ordinary noun (a name takes its suffix after an apostrophe: "Ali'den"). Known names are exempt ("Gülten").
     */
    private fun hasTurkishCaseEnding(lower: String): Boolean =
        !isKnownName(lower) && TURKISH_CASE_ENDINGS.any { lower.length - it.length >= 3 && lower.endsWith(it) }

    /**
     * Subject pronouns in a paragraph's narration vote for its one speaker's gender (English only). Object forms are
     * left out: "she looked at him" is about the speaker, the "him" is usually the listener.
     */
    private fun countPronouns(text: String, from: Int, to: Int, quotes: List<Quote>, speakers: Set<String>) {
        val speaker = speakers.singleOrNull() ?: return
        var male = 0
        var female = 0
        var cursor = from
        for (q in quotes + Quote(to, to, false)) {
            for (w in CastText.words(text, cursor, q.start)) {
                val lower = w.bare.lowercase(language.locale)
                if (lower == "he") male++
                if (lower == "she") female++
            }
            cursor = q.end
        }
        if (male > 0 || female > 0) stats(speaker).evidence += TraitEvidence(maleVotes = male, femaleVotes = female)
    }

    private fun pronounVote(gender: VoiceGender): TraitEvidence =
        if (gender == VoiceGender.MALE) TraitEvidence(maleVotes = 1) else TraitEvidence(femaleVotes = 1)

    private fun firstNonSpace(text: String, from: Int, to: Int): Int? = (from until to).firstOrNull { !text[it].isWhitespace() }

    private fun trimEnd(text: String, from: Int, to: Int): Int {
        var e = to
        while (e > from && text[e - 1].isWhitespace()) e--
        return e
    }

    private companion object {
        const val DASHES = "—–"
        const val WINDOW_CHARS = 90
        const val RUN_BREAK_CHARS = 160
        const val MIN_SINGLE_QUOTE_BLOCKS = 3
        const val MAX_NAME_WORDS = 3
        const val MAX_SKIPPED_WORDS = 2
        const val RECENT = 6
        val ABBREVIATED_TITLES: Set<String> = setOf("mr", "mrs", "ms", "dr", "st")

        /** "M. Waldman": in English books M. before a surname is Monsieur and joins the name. */
        const val MONSIEUR = "m"
        const val OPENERS = "“\"«‘—–("
        val TURKISH_CASE_ENDINGS: List<String> = listOf("lere", "lara", "leri", "ları", "deki", "daki", "den", "dan", "ten", "tan")
    }
}
