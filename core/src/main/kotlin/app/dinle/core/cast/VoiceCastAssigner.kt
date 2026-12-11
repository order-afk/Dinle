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
 * then key, take the best unused auto-cast voice matching gender and age, then gender alone (any voice for an UNKNOWN
 * gender). When the pool runs out, a voice is shared: the least used of matching gender, then the best scored, then the
 * lowest id. The narrator's voice is left out of the pool unless nothing else is left, and a voice that is not
 * [VoiceProfile.autoCastEligible] (Turkish 0, 2, 4, 5) is never assigned here.
 */
object VoiceCastAssigner {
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
        val withoutNarrator = pool.filter { it.id != narratorVoice }.ifEmpty { pool }
        val order = members.filter { it.lockedVoice == null }
            .sortedWith(compareByDescending<CastMember> { it.utteranceCount }.thenBy { it.key })
        for (m in order) {
            val voice = pick(m, withoutNarrator, usage)
            result[m.key] = voice.id
            usage[voice.id]++
        }
        return result
    }

    private fun pick(m: CastMember, pool: List<VoiceProfile>, usage: IntArray): VoiceProfile {
        val unused = pool.filter { usage[it.id] == 0 }
        val known = m.gender != VoiceGender.UNKNOWN
        val fresh = if (known) {
            unused.firstOrNull { it.gender == m.gender && it.ageTone == m.ageTone } ?: unused.firstOrNull { it.gender == m.gender }
        } else {
            unused.firstOrNull { it.ageTone == m.ageTone } ?: unused.firstOrNull()
        }
        if (fresh != null) return fresh
        // Saturated: share the least used voice of the right gender (stable order keeps the best score first).
        val sameGender = if (known) pool.filter { it.gender == m.gender }.ifEmpty { pool } else pool
        return sameGender.minByOrNull { usage[it.id] }!!
    }
}
