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
 * given name, then pronoun votes with a two-vote margin), so the same book always gets the same cast. No evidence
 * leaves the gender UNKNOWN and the age ADULT.
 */
object CharacterTraitInferrer {
    /** Pronoun votes must lead by this much: one stray "she" near a man's line must not flip him. */
    const val PRONOUN_MARGIN: Int = 2

    fun infer(name: String, language: BookLanguage, evidence: TraitEvidence = TraitEvidence()): CharacterTraits {
        val tokens = CastNames.tokens(CastNames.key(name, language))
        return CharacterTraits(gender(tokens, language, evidence), age(tokens, evidence))
    }

    private fun gender(tokens: List<String>, language: BookLanguage, evidence: TraitEvidence): VoiceGender {
        // A gendered title or kin word decides: "Lady Macbeth", "Ali Bey", "Ayşe Hanım", "King Claudius".
        for (t in tokens) {
            if (t in CastLexicon.maleTitles) return VoiceGender.MALE
            if (t in CastLexicon.femaleTitles) return VoiceGender.FEMALE
        }
        for (t in tokens) {
            if (t in CastLexicon.youngWords || t in CastLexicon.matureWords) continue
            CastLexicon.givenNameGender(t, language)?.let { return it }
        }
        val margin = evidence.maleVotes - evidence.femaleVotes
        return when {
            margin >= PRONOUN_MARGIN -> VoiceGender.MALE
            -margin >= PRONOUN_MARGIN -> VoiceGender.FEMALE
            else -> VoiceGender.UNKNOWN
        }
    }

    private fun age(tokens: List<String>, evidence: TraitEvidence): VoiceAgeTone {
        // Mature words win a tie in the name: "Old Prince" reads as old.
        if (tokens.any { it in CastLexicon.matureWords }) return VoiceAgeTone.MATURE
        if (tokens.any { it in CastLexicon.youngWords }) return VoiceAgeTone.YOUNG
        return when {
            evidence.matureHints > evidence.youngHints -> VoiceAgeTone.MATURE
            evidence.youngHints > evidence.matureHints -> VoiceAgeTone.YOUNG
            else -> VoiceAgeTone.ADULT
        }
    }
}
