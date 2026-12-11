package app.dinle.core.cast

import app.dinle.core.epub.BookIndexer
import app.dinle.core.epub.RawBlock
import app.dinle.core.model.BlockKind
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.ChapterText

/** Builds chapters the way the indexer does (cleaner, blocks, Segmenter), so tests see real segment offsets. */
internal object CastFixtures {
    /** Lines starting with "# " are headings; every other line is one paragraph block. */
    fun chapter(index: Int, language: BookLanguage, vararg lines: String): ChapterText =
        BookIndexer.assemble(
            index,
            lines.map { if (it.startsWith("# ")) RawBlock(BlockKind.HEADING, it.removePrefix("# ")) else RawBlock(BlockKind.PARAGRAPH, it) },
            language,
        )

    fun analyze(language: BookLanguage, vararg chapters: ChapterText): BookCastAnalysis =
        BookCastAnalyzer.analyze(language, chapters.asList())

    /** Each span as `name: text`, in book order. */
    fun lines(analysis: BookCastAnalysis, vararg chapters: ChapterText): List<String> = analysis.spans.map { s ->
        val name = analysis.characters.first { it.key == s.characterKey }.canonicalName
        val text = chapters.first { it.chapterIndex == s.chapterIndex }.text.substring(s.start, s.end)
        (if (s.isSpeakerCue) "[cue] " else "") + "$name: $text"
    }

    /** Hamlet I.i, as Project Gutenberg prints it: a cue line, then the speech. */
    val hamletLines: Array<String> = arrayOf(
        "# ACT I",
        "SCENE I. Elsinore. A platform before the Castle.",
        "Enter Francisco and Barnardo, two sentinels.",
        "BARNARDO.", "Who’s there?",
        "FRANCISCO.", "Nay, answer me. Stand and unfold yourself.",
        "BARNARDO.", "Long live the King!",
        "FRANCISCO.", "Barnardo?",
        "BARNARDO.", "He.",
        "FRANCISCO.", "You come most carefully upon your hour.",
        "BARNARDO.", "’Tis now struck twelve. Get thee to bed, Francisco.",
        "FRANCISCO.", "For this relief much thanks. ’Tis bitter cold, And I am sick at heart.",
        "Enter Horatio and Marcellus.",
        "HORATIO.", "Friends to this ground.",
        "MARCELLUS.", "And liegemen to the Dane.",
        "FRANCISCO.", "Give you good night.",
        "MARCELLUS.", "O, farewell, honest soldier, who hath reliev’d you?",
        "FRANCISCO.", "Barnardo has my place. Give you good night. [Exit.]",
        "HORATIO. [Aside.] A piece of him.",
        "Enter Ghost.",
        "MARCELLUS.", "Peace, break thee off. Look where it comes again.",
    )
}
