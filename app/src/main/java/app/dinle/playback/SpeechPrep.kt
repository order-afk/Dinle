package app.dinle.playback

import app.dinle.core.model.Book
import app.dinle.core.model.ChapterText
import app.dinle.core.model.TextSegment
import app.dinle.core.text.PronunciationReplacer

/**
 * v1.2 spec §2.2: the one pre-synthesis text-prep seam. The producer asks it for the string a segment is synthesized
 * from, right before synthesis, so a rule edit is heard from the next synthesized sentence on. Display text, offsets
 * and segmentation are never touched; only the string handed to the engine changes.
 */
fun interface SpeechPrep {
    suspend fun speakText(book: Book, chapter: ChapterText, segment: TextSegment): String

    companion object {
        /** v1.1 behavior: the stored speakText. */
        val STORED: SpeechPrep = SpeechPrep { _, _, segment -> segment.speakText }

        /** The book's pronunciation rules over the segment's display text; the stored text when nothing matches. */
        fun pronounced(replacerFor: suspend (Book) -> PronunciationReplacer): SpeechPrep = SpeechPrep { book, chapter, segment ->
            val replacer = replacerFor(book)
            if (replacer.isEmpty) {
                segment.speakText
            } else {
                replacer.speakText(chapter.text.substring(segment.start, segment.end), segment.speakText)
            }
        }
    }
}
