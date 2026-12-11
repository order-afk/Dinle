package app.dinle.playback

import app.dinle.core.cast.CastSlices
import app.dinle.core.cast.VoiceCastMode
import app.dinle.core.model.BookId
import app.dinle.core.tts.EngineKind
import app.dinle.data.cast.CastStamp
import app.dinle.data.cast.PlaybackCast

/** The global voice cast preferences (Settings) a book on INHERIT follows. */
data class CastDefaults(val mode: VoiceCastMode, val skipCues: Boolean)

/**
 * v1.5.0 spec §3.3: plans each QUALITY sentence. It answers null, the unchanged single-voice path, when the book's
 * effective mode is single voice, when the engine is ECO, or when nobody but an unchanged narrator speaks in the
 * sentence. Otherwise the sentence is cut into [CastSlices], each prepared with [SpeechPrep.speakSpan] (rules and
 * normalizer), and slices left with nothing to say are dropped (micro-spans).
 *
 * A book's cast is loaded once and kept while [generation] stays the same (every write through CastRepository bumps
 * it). At the start of each producer run the book row's [stamp] is compared too, which catches changes made outside
 * the repository (a restore, a re-index), and the global [defaults] are read again.
 */
class CastPlanner(
    private val load: suspend (BookId) -> PlaybackCast?,
    private val stamp: suspend (BookId) -> CastStamp?,
    private val generation: () -> Long,
    private val defaults: suspend () -> CastDefaults,
    private val speech: SpeechPrep,
) : CastVoicing {
    private class Loaded(val bookId: BookId, val generation: Long, val stamp: CastStamp?, val cast: PlaybackCast?, val defaults: CastDefaults)

    @Volatile
    private var loaded: Loaded? = null

    @Volatile
    private var checkStamp = true

    /** Drops the loaded cast: the next sentence reads it again (a cast change heard at once). */
    fun invalidate() {
        loaded = null
    }

    override fun runStarted() {
        checkStamp = true
    }

    override suspend fun plan(request: CastRequest): List<SpeechSpan>? {
        if (request.kind != EngineKind.QUALITY) return null
        val l = current(request.book.id)
        val cast = l.cast ?: return null
        val mode = cast.mode.takeIf { it != VoiceCastMode.INHERIT } ?: l.defaults.mode
        if (mode != VoiceCastMode.MULTI_VOICE) return null
        val ranges = cast.ranges[request.ref].orEmpty()
        val narrator = cast.narratorVoice ?: request.narratorVoice
        if (ranges.isEmpty()) {
            // Nobody speaks here: the stored path, unless a narrator lock changes the voice of the whole sentence.
            if (narrator == request.narratorVoice) return null
            val text = speech.speakText(request.book, request.chapter, request.segment)
            return if (text.isBlank()) emptyList() else listOf(SpeechSpan(text, narrator))
        }
        val skip = cast.skipCues ?: l.defaults.skipCues
        val slices = CastSlices.slice(request.chapter.text, request.segment.start, request.segment.end, ranges, narrator, skip)
        return slices.mapNotNull { s ->
            val text = speech.speakSpan(request.book, request.chapter, s.start, s.end)
            if (text.any(Char::isLetterOrDigit)) SpeechSpan(text, s.voiceId, s.isSpeakerCue) else null
        }
    }

    private suspend fun current(bookId: BookId): Loaded {
        val g = generation()
        val l = loaded
        if (l != null && l.bookId == bookId && l.generation == g) {
            if (!checkStamp) return l
            checkStamp = false
            val s = stamp(bookId)
            if (s == l.stamp) return Loaded(bookId, g, s, l.cast, defaults()).also { loaded = it }
            return Loaded(bookId, g, s, load(bookId), defaults()).also { loaded = it }
        }
        checkStamp = false
        return Loaded(bookId, g, stamp(bookId), load(bookId), defaults()).also { loaded = it }
    }
}
