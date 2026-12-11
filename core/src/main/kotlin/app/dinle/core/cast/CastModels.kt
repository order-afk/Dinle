package app.dinle.core.cast

/*
 * v1.5.0 multi-voice cast (docs/specs/v1-5-0-multi-voice-cast.md §2). Pure Kotlin: the analyzer, the voice catalog and
 * the assignment are deterministic functions of the book text, so a re-analysis on any phone gives the same cast.
 */

enum class VoiceGender { FEMALE, MALE, UNKNOWN }

enum class VoiceAgeTone { YOUNG, ADULT, MATURE }

/** How a book's speakers were found: play-script speaker cues, or quoted dialogue in prose. */
enum class CastStyle { DRAMA, PROSE }

enum class CharacterRole { NARRATOR, CHARACTER }

/** A book's voice mode. INHERIT follows the global default (MULTI_VOICE or SINGLE_VOICE). */
enum class VoiceCastMode { INHERIT, MULTI_VOICE, SINGLE_VOICE }

/** Gender and age a voice is matched on. */
data class CharacterTraits(val gender: VoiceGender, val ageTone: VoiceAgeTone)

/**
 * A speaker the analyzer found. [key] is the lowercase canonical name (book locale) and identifies the character
 * within one analysis; [aliases] are the keys of other names folded into it.
 */
data class DetectedCharacter(
    val key: String,
    val canonicalName: String,
    val aliases: Set<String> = emptySet(),
    val gender: VoiceGender = VoiceGender.UNKNOWN,
    val ageTone: VoiceAgeTone = VoiceAgeTone.ADULT,
    val utteranceCount: Int = 0,
)

/**
 * Part of one sentence spoken by a character. [start], [end] are display offsets into the chapter's text and always lie
 * inside segment [sentenceIndex]. A speaker cue ("HAMLET.") is spoken in the narrator's voice, or left out when the
 * user skips cues; [characterKey] then names the character it introduces.
 */
data class SpeakerSpan(
    val chapterIndex: Int,
    val sentenceIndex: Int,
    val start: Int,
    val end: Int,
    val characterKey: String,
    val isSpeakerCue: Boolean = false,
)

/** Only character and cue spans are listed; everything else is narration. [style] null: read in one voice. */
data class BookCastAnalysis(
    val style: CastStyle?,
    val characters: List<DetectedCharacter>,
    val spans: List<SpeakerSpan>,
) {
    companion object {
        val EMPTY: BookCastAnalysis = BookCastAnalysis(null, emptyList(), emptyList())
    }
}
