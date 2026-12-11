package app.dinle.core.cast

import app.dinle.core.model.BlockKind
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.ChapterText

/**
 * v1.5.0 spec §2.2: finds a book's speakers offline, in one pass over its chapters ([add] each, in order, then
 * [finish]). Both detectors run on every chapter; [finish] keeps DRAMA when the book reads as a play script, else
 * PROSE when enough dialogue was attributed, else no cast. The segments are the indexer's own: the analyzer never
 * splits sentences differently from the Segmenter, so every span lies inside one stored segment.
 */
class BookCastAnalyzer(private val language: BookLanguage) {
    private val drama = DramaScanner(language)
    private val prose = ProseScanner(language)
    private var paragraphs = 0

    fun add(chapter: ChapterText) {
        paragraphs += chapter.blocks.count { it.kind != BlockKind.HEADING }
        drama.scan(chapter)
        prose.scan(chapter)
    }

    fun finish(): BookCastAnalysis {
        if (isDrama()) return build(CastStyle.DRAMA, drama, minUtterances = 1)
        if (prose.attributed >= MIN_PROSE_ATTRIBUTIONS) {
            val cast = build(CastStyle.PROSE, prose, minUtterances = MIN_PROSE_UTTERANCES)
            if (cast.characters.isNotEmpty()) return cast
        }
        return BookCastAnalysis.EMPTY
    }

    private fun isDrama(): Boolean =
        drama.cues >= MIN_DRAMA_CUES && drama.names.size >= 2 && drama.cues * 100 >= MIN_DRAMA_CUE_PERCENT * paragraphs

    private fun build(style: CastStyle, scanner: CastScanner, minUtterances: Int): BookCastAnalysis {
        val target: Map<String, String> = aliasTargets(scanner.names.keys)
        val byTarget = LinkedHashMap<String, MutableList<String>>()
        scanner.names.keys.forEach { key -> byTarget.getOrPut(target[key] ?: key) { ArrayList() } += key }
        // The group is known by its most used spelling ("Hamlet" over "Prince Hamlet"); a tie keeps the longer name.
        val representative = HashMap<String, String>()
        val groups = LinkedHashMap<String, List<String>>()
        byTarget.forEach { (t, members) ->
            val rep = members.maxWithOrNull(compareBy<String> { scanner.names[it]?.utterances ?: 0 }.thenBy { it == t }) ?: t
            members.forEach { representative[it] = rep }
            groups[rep] = members
        }
        val characters = groups.mapNotNull { (key, members) ->
            val stats = members.mapNotNull { scanner.names[it] }
            val utterances = stats.sumOf { it.utterances }
            if (utterances < minUtterances) return@mapNotNull null
            val evidence = stats.fold(TraitEvidence()) { acc, s -> acc + s.evidence }
            val name = CastNames.display(scanner.names[key]?.mostUsedSurface()?.ifEmpty { null } ?: key, language)
            val traits = CharacterTraitInferrer.infer(name, language, evidence)
            DetectedCharacter(
                key = key,
                canonicalName = name,
                aliases = members.filter { it != key }.toSortedSet(),
                gender = traits.gender,
                ageTone = traits.ageTone,
                utteranceCount = utterances,
            )
        }.sortedWith(compareByDescending<DetectedCharacter> { it.utteranceCount }.thenBy { it.key })
        val kept = characters.mapTo(HashSet()) { it.key }
        val spans = scanner.spans.mapNotNull { span ->
            val key = representative[span.characterKey] ?: span.characterKey
            if (key in kept) span.copy(characterKey = key) else null
        }
        return BookCastAnalysis(style, characters, spans)
    }

    /**
     * A one-word name joins the only longer name that ends with it once titles are set aside ("darcy" → "mr. darcy",
     * "ali" → "ali bey"). Two candidates ("mr. bennet", "mrs. bennet") leave it alone: guessing would merge two people.
     */
    private fun aliasTargets(keys: Collection<String>): Map<String, String> {
        val out = HashMap<String, String>()
        for (key in keys) {
            if (CastNames.tokens(key).size != 1) continue
            val candidates = keys.filter { other ->
                other != key && CastNames.tokens(other).size >= 2 && CastNames.coreTokens(other).let { core ->
                    core.lastOrNull() == key || core.firstOrNull() == key && core.size == 1
                }
            }
            candidates.singleOrNull()?.let { out[key] = it }
        }
        return out
    }

    companion object {
        /** Stored per book: a book analysed by an older analyzer is analysed again (CastAnalysisBackfill). */
        const val VERSION: Int = 1

        const val MIN_DRAMA_CUES: Int = 12
        const val MIN_DRAMA_CUE_PERCENT: Int = 4
        const val MIN_PROSE_ATTRIBUTIONS: Int = 3
        const val MIN_PROSE_UTTERANCES: Int = 2

        fun analyze(language: BookLanguage, chapters: Iterable<ChapterText>): BookCastAnalysis =
            BookCastAnalyzer(language).apply { chapters.forEach(::add) }.finish()
    }
}
