package app.dinle.core.text

import app.dinle.core.epub.BookIndexer
import app.dinle.core.epub.RawBlock
import app.dinle.core.model.BlockKind
import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

/** v1.4.1 §2.2–§2.4: Roman numerals in headings and Turkish ordinals reach the voice as numbers. */
class SpeechNormalizerRomanTest {
    private fun en(text: String): String = SpeechNormalizer.normalize(text, BookLanguage.EN)
    private fun tr(text: String): String = SpeechNormalizer.normalize(text, BookLanguage.TR)

    // --- Rule A, English -------------------------------------------------------------------------------------------

    @Test fun hamletHeading() = assertEquals("Act 1, Scene 1", en("ACT I, Scene I"))

    @Test fun headingWithColon() = assertEquals("Act 3, Scene 4:", en("Act III, Scene IV:"))

    @Test fun headingEndingASentence() = assertEquals("Scene 2.", en("Scene II."))

    @Test fun allCapsHeadingsAreSpokenInTitleCase() = assertEquals("Act 1. Scene 1. Elsinore.", en("ACT I. SCENE I. Elsinore."))

    @Test fun pronounsAroundAHeadingAreKept() =
        assertEquals("I think Act 2 is better than I expected.", en("I think Act II is better than I expected."))

    @Test fun englishSentenceEndIsNeverAnOrdinal() =
        assertEquals("She knows more than I. Next chapter.", en("She knows more than I. Next chapter."))

    @Test fun lowercaseKeywordBeforeThePronounIsKept() =
        assertEquals("That was the book I read twice.", en("That was the book I read twice."))

    @Test fun pronounStartingAClauseIsKept() = assertEquals("In Book I bought, nothing.", en("In Book I bought, nothing."))

    @Test fun pronounContractionIsKept() = assertEquals("Act I'm sure of.", en("Act I'm sure of."))

    @Test fun largeNumeralWithDash() = assertEquals("Chapter 135, The Chase.", en("Chapter CXXXV — The Chase."))

    @Test fun chainedContextsAndAbbreviatedKeyword() = assertEquals("Vol. 3, Part 9", en("Vol. III, Part IX"))

    @Test fun lowercaseKeywordWithALongerNumeral() = assertEquals("as told in chapter 4, later", en("as told in chapter IV, later"))

    @Test fun singleLetterHundredOnlyAfterChapter() {
        assertEquals("Chapter 100. Leg and Arm.", en("CHAPTER C. Leg and Arm."))
        assertEquals("Chapter 50.", en("Chapter L."))
        assertEquals("See Part C and Section L.", en("See Part C and Section L."))
    }

    @Test fun invalidNumeralsAndWordsAreLeftAlone() {
        for (text in listOf("Act IIII", "Scene VX", "Part mix", "Book lid", "Act in silence", "Book IC.", "Chapter CD.", "Act D")) {
            assertEquals(text, en(text))
        }
    }

    @Test fun numeralGluedToAWordIsLeftAlone() {
        assertEquals("Act IVth", en("Act IVth"))
        assertEquals("Reenact II", en("Reenact II"))
    }

    // --- Rule A, Turkish -------------------------------------------------------------------------------------------

    @Test fun turkishHeadings() = assertEquals("Perde bir, Sahne iki", tr("Perde I, Sahne II"))

    @Test fun turkishAllCapsHeadingsUseTurkishCasing() = assertEquals("Bölüm dört, Kısım üç", tr("BÖLÜM IV, KISIM III"))

    @Test fun turkishDottedCapitalKeyword() = assertEquals("Kitap iki ve Cilt beş", tr("KİTAP II ve CİLT V"))

    @Test fun turkishLowercaseKeyword() = assertEquals("fasıl on", tr("fasıl X"))

    // --- Rule B, Turkish ordinals ----------------------------------------------------------------------------------

    @Test fun sultanOrdinal() = assertEquals("dördüncü Murat", tr("IV. Murat"))

    @Test fun centuryOrdinal() = assertEquals("on dokuzuncu yüzyıl", tr("XIX. yüzyıl"))

    @Test fun worldWar() = assertEquals("birinci Dünya Savaşı", tr("I. Dünya Savaşı"))

    @Test fun ordinalAfterAnAbbreviation() = assertEquals("milattan önce dördüncü yüzyıl", tr("M.Ö. IV. yüzyıl"))

    @Test fun initialsAreLeftAlone() {
        assertEquals("A. I. teknolojisi", tr("A. I. teknolojisi"))
        assertEquals("V. S. Naipaul okundu.", tr("V. S. Naipaul okundu."))
        assertEquals("L. Frank Baum ve C. Dickens", tr("L. Frank Baum ve C. Dickens"))
    }

    @Test fun ordinalsAreTurkishOnly() {
        assertEquals("IV. Murat", en("IV. Murat"))
        assertEquals("better than I. Next", en("better than I. Next"))
    }

    @Test fun ordinalNeedsAWordAfterIt() {
        assertEquals("Sonuç: IV.", tr("Sonuç: IV."))
        // The numeral stays; the digit after it is the existing Turkish pass's ("5" → "beş").
        assertEquals("IV.beş maddesi", tr("IV.5 maddesi"))
    }

    // --- Display text is untouched ---------------------------------------------------------------------------------

    @Test fun displayTextAndOffsetsAreUntouched() {
        // §1.2: the reader shows, and positions count, the printed numeral; only speakText says the number.
        val chapter = BookIndexer.assemble(0, listOf(RawBlock(BlockKind.HEADING, "ACT I, Scene I")), BookLanguage.EN)
        assertEquals("ACT I, Scene I", chapter.text)
        val segment = chapter.segments.single()
        assertEquals(0, segment.start)
        assertEquals("ACT I, Scene I".length, segment.end)
        assertEquals("Act 1, Scene 1", segment.speakText)
    }
}
