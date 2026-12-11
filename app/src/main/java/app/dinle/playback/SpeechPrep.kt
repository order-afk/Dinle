package app.dinle.playback

import app.dinle.core.model.Book
import app.dinle.core.model.ChapterText
import app.dinle.core.model.TextSegment
import app.dinle.core.text.PronunciationReplacer
import app.dinle.core.text.SpeechNormalizer

/**
 * v1.2 spec §2.2: the one pre-synthesis text-prep seam. The producer asks it for the string a segment is synthesized
 * from, right before synthesis, so a rule edit is heard from the next synthesized sentence on. Display text, offsets
 * and segmentation are never touched; only the string handed to the engine changes.
 */
fun interface SpeechPrep {
    suspend fun speakText(book: Book, chapter: ChapterText, segment: TextSegment): String

    /**
     * v1.5.0 spec §3.3: the same preparation for a part [start, end) of a sentence (one speaker's words), so every
     * voice of a multi-voice sentence hears the book's pronunciation rules and the normalizer, as a whole one does.
     */
    suspend fun speakSpan(book: Book, chapter: ChapterText, start: Int, end: Int): String =
        speakDisplay(book, chapter.text.substring(start, end))

    /**
     * The same preparation for a display string the caller built from a part of a sentence (a spoken cue title-cased
     * for the engine, "KING." → "King."). The string is only handed to synthesis; the page never shows it.
     */
    suspend fun speakDisplay(book: Book, display: String): String = SpeechNormalizer.normalize(display, book.language)

    companion object {
        /** v1.1 behavior: the stored speakText. */
        val STORED: SpeechPrep = SpeechPrep { _, _, segment -> segment.speakText }

        /** The book's pronunciation rules over the segment's display text; the stored text when nothing matches. */
        fun pronounced(replacerFor: suspend (Book) -> PronunciationReplacer): SpeechPrep = object : SpeechPrep {
            override suspend fun speakText(book: Book, chapter: ChapterText, segment: TextSegment): String {
                val replacer = replacerFor(book)
                return if (replacer.isEmpty) {
                    segment.speakText
                } else {
                    replacer.speakText(chapter.text.substring(segment.start, segment.end), segment.speakText)
                }
            }

            override suspend fun speakDisplay(book: Book, display: String): String {
                val normalized = SpeechNormalizer.normalize(display, book.language)
                val replacer = replacerFor(book)
                return if (replacer.isEmpty) normalized else replacer.speakText(display, normalized)
            }
        }
    }
}
