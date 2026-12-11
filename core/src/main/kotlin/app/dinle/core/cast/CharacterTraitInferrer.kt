package app.dinle.core.cast

import app.dinle.core.model.BookLanguage

/**
 * What the analyzer saw around a character's lines: pronouns in the narration next to them (English only) and age
 * words right before the name ("old Jolyon").
 */
data class TraitEvidence(
    val maleVotes: Int = 0,
    val femaleVotes: Int = 0,
    val youngHints: Int = 0,
    val matureHints: Int = 0,
) {
    operator fun plus(other: TraitEvidence): TraitEvidence = TraitEvidence(
        maleVotes + other.maleVotes,
        femaleVotes + other.femaleVotes,
        youngHints + other.youngHints,
        matureHints + other.matureHints,
    )
}

/**
 * v1.5.0 spec §2.3: gender and age tone from a name and the evidence around it. The order is fixed (title or kin word,
 * "M." before a surname, given name, a gendered compound ending such as -man or -maid, then pronoun votes with a
 * two-vote margin), so the same book always gets the same cast. No evidence
 * leaves the gender UNKNOWN and the age ADULT.
 */
object CharacterTraitInferrer {
    /** Pronoun votes must lead by this much: one stray "she" near a man's line must not flip him. */
    const val PRONOUN_MARGIN: Int = 2

    fun infer(name: String, language: BookLanguage, evidence: TraitEvidence = TraitEvidence()): CharacterTraits {
        val tokens = CastNames.tokens(CastNames.key(name, language))
        // "King-Post", "Dough-Boy", "Guernsey-man": each part of a hyphenated word is read too.
        val parts = tokens.flatMap { t -> listOf(t) + t.split('-').filter { it.isNotEmpty() && it != t } }
        return CharacterTraits(gender(tokens, parts, language, evidence), age(parts, evidence))
    }

    private fun gender(tokens: List<String>, parts: List<String>, language: BookLanguage, evidence: TraitEvidence): VoiceGender {
        // A gendered title or kin word decides: "Lady Macbeth", "Ali Bey", "Ayşe Hanım", "King Claudius", "King-Post".
        for (t in parts) {
            if (t in CastLexicon.maleTitles) return VoiceGender.MALE
            if (t in CastLexicon.femaleTitles) return VoiceGender.FEMALE
        }
        // "M. Waldman": M. before a surname is Monsieur.
        if (tokens.size >= 2 && tokens.first() == "m") return VoiceGender.MALE
        for (t in parts) {
            if (t in CastLexicon.youngWords || t in CastLexicon.matureWords) continue
            CastLexicon.givenNameGender(t, language)?.let { return it }
        }
        for (t in parts) compoundGender(t)?.let { return it }
        val margin = evidence.maleVotes - evidence.femaleVotes
        return when {
            margin >= PRONOUN_MARGIN -> VoiceGender.MALE
            -margin >= PRONOUN_MARGIN -> VoiceGender.FEMALE
            else -> VoiceGender.UNKNOWN
        }
    }

    /** "Englishman", "Manxman", "milkmaid", "schoolgirl", "cowboy": a gendered word at the end of a compound. */
    private fun compoundGender(word: String): VoiceGender? = when {
        word.length > FEMALE_ENDING.length && word.endsWith(FEMALE_ENDING) -> VoiceGender.FEMALE
        FEMALE_COMPOUND_ENDINGS.any { word.length > it.length + 1 && word.endsWith(it) } -> VoiceGender.FEMALE
        MALE_COMPOUND_ENDINGS.any { word.length > it.length + 1 && word.endsWith(it) } -> VoiceGender.MALE
        else -> null
    }

    private fun age(parts: List<String>, evidence: TraitEvidence): VoiceAgeTone {
        // Mature words win a tie in the name: "Old Prince" reads as old.
        if (parts.any { it in CastLexicon.matureWords || it in CastLexicon.matureNames }) return VoiceAgeTone.MATURE
        if (parts.any { it in CastLexicon.youngWords || YOUNG_COMPOUND_ENDINGS.any { e -> it.length > e.length + 1 && it.endsWith(e) } }) {
            return VoiceAgeTone.YOUNG
        }
        return when {
            evidence.matureHints > evidence.youngHints -> VoiceAgeTone.MATURE
            evidence.youngHints > evidence.matureHints -> VoiceAgeTone.YOUNG
            else -> VoiceAgeTone.ADULT
        }
    }

    private const val FEMALE_ENDING = "woman"
    private val FEMALE_COMPOUND_ENDINGS = listOf("girl", "maid", "wife")
    private val MALE_COMPOUND_ENDINGS = listOf("man", "boy")
    private val YOUNG_COMPOUND_ENDINGS = listOf("boy", "girl")
}
