package app.dinle.core.cast

import app.dinle.core.model.BookLanguage

/** A character to cast. [lockedVoice] is the user's own choice, which assignment never changes. */
data class CastMember(
    val key: String,
    val gender: VoiceGender,
    val ageTone: VoiceAgeTone,
    val utteranceCount: Int,
    val lockedVoice: Int? = null,
)

/**
 * v1.5.0 spec §2.4: deterministic voice assignment. Locked characters keep their voice; the rest, by utterance count
 * then key, take the best unused auto-cast voice of their gender in age order (MATURE → ADULT → YOUNG, ADULT → MATURE →
 * YOUNG, YOUNG → ADULT → MATURE). When the gender's voices are all taken, the least used of them is shared, in the same
 * age order; a MATURE character shares an adult or mature voice before it takes a young one. Only
 * [VoiceProfile.autoCastEligible] voices are assigned here (Turkish 0, 2, 4, 5 never are).
 *
 * - The narrator's voice is reserved: a character gets it only when no other auto-cast voice of its gender exists, so
 *   no character, least of all a lead, sounds like the narration around it.
 * - An UNKNOWN gender is never a free pass to any unused voice. When one gender holds at least [DOMINANT_PERCENT] of
 *   the known characters' lines (Moby-Dick, Hamlet), unknowns join it; otherwise they take the narrator's gender.
 *   Either way they get adult or mature voices (young ones only as a last resort, or when the character is young).
 */
object VoiceCastAssigner {
    /** Share of the known characters' lines that makes a gender the book's dominant one. */
    const val DOMINANT_PERCENT: Int = 70

    fun assign(language: BookLanguage, members: List<CastMember>, narratorVoice: Int): Map<String, Int> {
        val result = LinkedHashMap<String, Int>()
        val usage = IntArray(VoiceCatalog.VOICE_COUNT)
        members.filter { it.lockedVoice != null }.forEach { m ->
            val voice = m.lockedVoice!!.coerceIn(0, VoiceCatalog.VOICE_COUNT - 1)
            result[m.key] = voice
            usage[voice]++
        }
        // Best first: a higher score, then the lower id, so every tie breaks the same way on every phone.
        val pool = VoiceCatalog.autoCastVoices(language).sortedWith(compareByDescending<VoiceProfile> { it.score }.thenBy { it.id })
        if (pool.isEmpty()) return result
        val narrator = narratorVoice.coerceIn(0, VoiceCatalog.VOICE_COUNT - 1)
        val narratorGender = VoiceCatalog.profile(language, narrator).gender
        val dominant = dominantGender(members)
        val order = members.filter { it.lockedVoice == null }
            .sortedWith(compareByDescending<CastMember> { it.utteranceCount }.thenBy { it.key })
        for (m in order) {
            val voice = pick(target(m, pool, narrator, dominant, narratorGender), usage)
            result[m.key] = voice.id
            usage[voice.id]++
        }
        return result
    }

    /** The gender holding at least [DOMINANT_PERCENT] of the known characters' lines, if one does. */
    fun dominantGender(members: List<CastMember>): VoiceGender? {
        val male = members.filter { it.gender == VoiceGender.MALE }.sumOf { it.utteranceCount.coerceAtLeast(1) }
        val female = members.filter { it.gender == VoiceGender.FEMALE }.sumOf { it.utteranceCount.coerceAtLeast(1) }
        val known = male + female
        if (known == 0) return null
        return when {
            male * 100 >= DOMINANT_PERCENT * known -> VoiceGender.MALE
            female * 100 >= DOMINANT_PERCENT * known -> VoiceGender.FEMALE
            else -> null
        }
    }

    /** The voices one character may take, and the age order it prefers them in. */
    private class Target(val voices: List<VoiceProfile>, val ages: List<VoiceAgeTone>)

    private fun target(
        m: CastMember,
        pool: List<VoiceProfile>,
        narrator: Int,
        dominant: VoiceGender?,
        narratorGender: VoiceGender,
    ): Target {
        val ages = ageOrder(m.ageTone)
        // The narrator's voice joins a pool only when that pool would otherwise be empty.
        fun voicesOf(gender: VoiceGender, allowed: List<VoiceAgeTone>): List<VoiceProfile> {
            val matching = pool.filter { it.gender == gender && it.ageTone in allowed }
            return matching.filter { it.id != narrator }.ifEmpty { matching }
        }
        if (m.gender != VoiceGender.UNKNOWN) {
            // A mature character shares an adult or mature voice rather than take a young one (King, Polonius).
            val strict = if (m.ageTone == VoiceAgeTone.MATURE) voicesOf(m.gender, ages - VoiceAgeTone.YOUNG) else emptyList()
            val voices = strict.ifEmpty { voicesOf(m.gender, ages) }.ifEmpty { pool.filter { it.id != narrator }.ifEmpty { pool } }
            return Target(voices, ages)
        }
        val home = dominant ?: narratorGender
        val other = if (home == VoiceGender.MALE) VoiceGender.FEMALE else VoiceGender.MALE
        val grown = if (m.ageTone == VoiceAgeTone.YOUNG) ages else ages.filter { it != VoiceAgeTone.YOUNG }
        val voices = voicesOf(home, grown).ifEmpty { voicesOf(other, grown) }.ifEmpty { voicesOf(home, ages) }
            .ifEmpty { pool.filter { it.id != narrator }.ifEmpty { pool } }
        return Target(voices, grown + (ages - grown.toSet()))
    }

    private fun ageOrder(age: VoiceAgeTone): List<VoiceAgeTone> = when (age) {
        VoiceAgeTone.MATURE -> listOf(VoiceAgeTone.MATURE, VoiceAgeTone.ADULT, VoiceAgeTone.YOUNG)
        VoiceAgeTone.ADULT -> listOf(VoiceAgeTone.ADULT, VoiceAgeTone.MATURE, VoiceAgeTone.YOUNG)
        VoiceAgeTone.YOUNG -> listOf(VoiceAgeTone.YOUNG, VoiceAgeTone.ADULT, VoiceAgeTone.MATURE)
    }

    private fun pick(t: Target, usage: IntArray): VoiceProfile {
        val rank = { v: VoiceProfile -> t.ages.indexOf(v.ageTone).let { if (it < 0) t.ages.size else it } }
        // [t.voices] is already best score first, so a stable sort keeps that order within one age.
        t.voices.filter { usage[it.id] == 0 }.sortedBy(rank).firstOrNull()?.let { return it }
        // Saturated: share the least used voice, the preferred age first.
        return t.voices.sortedWith(compareBy<VoiceProfile> { usage[it.id] }.thenBy(rank)).first()
    }
}
