package app.dinle.core.backup

import app.dinle.core.cast.CastNames
import app.dinle.core.cast.VoiceCatalog
import app.dinle.core.model.BookLanguage

/*
 * v1.5.0 spec §3.4: a book's voice cast in a backup. Only user state travels: a non-default mode or skip setting and
 * the characters the user locked (a narrator lock included). The detected cast is not exported; the backfill rebuilds
 * it from the EPUB on the other phone.
 */

/** One book's cast settings. [voiceCastMode] is INHERIT, MULTI_VOICE or SINGLE_VOICE; a null skip inherits. */
data class BackupBookCast(
    val contentHash: String,
    val voiceCastMode: String,
    val skipDramaSpeakerCues: Boolean?,
    val characters: List<BackupCastCharacter>,
)

/** A locked character: [role] is NARRATOR or CHARACTER; [assignedVoiceId] is 0..9; aliases are merged names. */
data class BackupCastCharacter(
    val canonicalName: String,
    val role: String,
    val assignedVoiceId: Int,
    val mergedAliases: List<String>,
)

object BackupCastFormat {
    const val ROLE_NARRATOR: String = "NARRATOR"
    const val ROLE_CHARACTER: String = "CHARACTER"
    val ROLES: Set<String> = setOf(ROLE_NARRATOR, ROLE_CHARACTER)
    const val MODE_INHERIT: String = "INHERIT"
    val MODES: Set<String> = setOf(MODE_INHERIT, "MULTI_VOICE", "SINGLE_VOICE")
    val VOICE_IDS: IntRange = 0 until VoiceCatalog.VOICE_COUNT
}

/** The cast of a book already on this phone, as the merge needs it. */
data class LocalBookCast(
    val voiceCastMode: String,
    val skipDramaSpeakerCues: Boolean?,
    /** Each local lock's name and merged aliases, as written; keys are made with the book's language. */
    val lockedNames: List<String>,
    val hasNarratorLock: Boolean,
)

/** What restoring one [BackupBookCast] changes; null fields change nothing. */
data class CastRestore(
    val voiceCastMode: String?,
    val skipDramaSpeakerCues: Boolean?,
    val locksToAdd: List<BackupCastCharacter>,
) {
    val isEmpty: Boolean get() = voiceCastMode == null && skipDramaSpeakerCues == null && locksToAdd.isEmpty()
}

/**
 * Merge-first (spec §3.4): an incoming mode or skip only fills a local default (INHERIT / null); an incoming lock is
 * added unless a local lock already answers to its name or one of its aliases (the local one wins). Applying the
 * result and merging the same file again gives an empty [CastRestore].
 */
object BackupCastMerge {
    fun merge(local: LocalBookCast, incoming: BackupBookCast, language: BookLanguage): CastRestore {
        val mode = incoming.voiceCastMode.takeIf {
            local.voiceCastMode == BackupCastFormat.MODE_INHERIT && it != BackupCastFormat.MODE_INHERIT && it in BackupCastFormat.MODES
        }
        val skip = incoming.skipDramaSpeakerCues.takeIf { local.skipDramaSpeakerCues == null }
        val taken = local.lockedNames.mapTo(HashSet()) { CastNames.key(it, language) }
        var narratorTaken = local.hasNarratorLock
        val add = ArrayList<BackupCastCharacter>()
        for (c in incoming.characters) {
            if (c.role == BackupCastFormat.ROLE_NARRATOR) {
                if (!narratorTaken) add += c
                narratorTaken = true
                continue
            }
            val names = (c.mergedAliases + c.canonicalName).map { CastNames.key(it, language) }
            if (names.any { it in taken }) continue
            taken += names
            add += c
        }
        return CastRestore(mode, skip, add)
    }
}
