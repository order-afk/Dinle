package app.dinle.core.cast

import app.dinle.core.model.BookLanguage

/** A character voice the user chose (or merged into), kept across every re-analysis. */
data class CastLock(val canonicalName: String, val voiceId: Int, val aliases: Set<String> = emptySet())

/** One character of the final cast. [lockIndex] points at the [CastLock] it came from, so :app keeps that row's id. */
data class CastEntry(
    val key: String,
    val canonicalName: String,
    val aliases: Set<String>,
    val gender: VoiceGender,
    val ageTone: VoiceAgeTone,
    val utteranceCount: Int,
    val voiceId: Int,
    val isUserLocked: Boolean,
    val lockIndex: Int? = null,
)

data class ReconciledCast(val style: CastStyle?, val entries: List<CastEntry>, val spans: List<SpeakerSpan>)

/**
 * v1.5.0 spec §2.5: lays a fresh analysis over the user's locks. A detected character joins a lock when its key or one
 * of its aliases is the lock's name or one of the lock's aliases; it then takes the lock's name, aliases and voice and
 * brings its lines. A lock nobody matched stays, with no lines (a restored backup can bring locks before the book is
 * analysed). Everyone else is cast by [VoiceCastAssigner]. Same inputs, same cast.
 */
object CastReconciler {
    fun reconcile(analysis: BookCastAnalysis, locks: List<CastLock>, language: BookLanguage, narratorVoice: Int): ReconciledCast {
        val lockKeys: List<Set<String>> = locks.map { lock ->
            (lock.aliases + lock.canonicalName).mapTo(HashSet()) { CastNames.key(it, language) }
        }
        val lockOf = HashMap<String, Int>() // detected key → lock index
        for (c in analysis.characters) {
            val names = c.aliases + c.key
            locks.indices.firstOrNull { i -> names.any { it in lockKeys[i] } }?.let { lockOf[c.key] = it }
        }

        val locked = locks.mapIndexed { i, lock ->
            val members = analysis.characters.filter { lockOf[it.key] == i }
            val key = CastNames.key(lock.canonicalName, language)
            val lead = members.maxByOrNull { it.utteranceCount }
            val traits = lead?.let { CharacterTraits(it.gender, it.ageTone) } ?: CharacterTraitInferrer.infer(lock.canonicalName, language)
            val aliases = (lock.aliases.map { CastNames.key(it, language) } + members.flatMap { it.aliases + it.key })
                .filterTo(sortedSetOf()) { it != key }
            CastEntry(
                key = key,
                canonicalName = lock.canonicalName,
                aliases = aliases,
                gender = traits.gender,
                ageTone = traits.ageTone,
                utteranceCount = members.sumOf { it.utteranceCount },
                voiceId = lock.voiceId.coerceIn(0, VoiceCatalog.VOICE_COUNT - 1),
                isUserLocked = true,
                lockIndex = i,
            )
        }
        val free = analysis.characters.filter { it.key !in lockOf && locked.none { l -> l.key == it.key } }
        val voices = VoiceCastAssigner.assign(
            language,
            locked.map { CastMember(it.key, it.gender, it.ageTone, it.utteranceCount, lockedVoice = it.voiceId) } +
                free.map { CastMember(it.key, it.gender, it.ageTone, it.utteranceCount) },
            narratorVoice,
        )
        val entries = locked + free.map {
            CastEntry(it.key, it.canonicalName, it.aliases, it.gender, it.ageTone, it.utteranceCount, voices.getValue(it.key), false)
        }
        val keyOf: (String) -> String = { k -> lockOf[k]?.let { locked[it].key } ?: k }
        return ReconciledCast(
            style = analysis.style,
            entries = entries.sortedWith(compareByDescending<CastEntry> { it.utteranceCount }.thenBy { it.key }),
            spans = analysis.spans.map { it.copy(characterKey = keyOf(it.characterKey)) },
        )
    }
}
