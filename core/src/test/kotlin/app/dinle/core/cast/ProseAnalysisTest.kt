package app.dinle.core.cast

import app.dinle.core.cast.CastFixtures.analyze
import app.dinle.core.cast.CastFixtures.chapter
import app.dinle.core.cast.CastFixtures.lines
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.ChapterText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProseAnalysisTest {
    private val pride = chapter(
        0, BookLanguage.EN,
        "“I cannot stay,” said Elizabeth, rising from her chair.",
        "“Then go,” Mr. Darcy replied coldly. “Nobody keeps you.”",
        "“You are unkind.”",
        "“And you are proud.”",
        "She turned to the window. “Perhaps,” she said, “we are both wrong.”",
        "“Perhaps,” said Darcy.",
    )
    private val prideResult = analyze(BookLanguage.EN, pride)
    private val prideLines = lines(prideResult, pride)

    @Test
    fun quotedDialogueIsProse() {
        assertEquals(CastStyle.PROSE, prideResult.style)
        assertEquals(setOf("elizabeth", "mr. darcy"), prideResult.characters.map { it.key }.toSet())
    }

    @Test
    fun saidNameAndNameRepliedAreBothAttributed() {
        assertEquals("Elizabeth: “I cannot stay,”", prideLines[0])
        assertEquals("Mr. Darcy: “Then go,”", prideLines[1])
    }

    @Test
    fun aSecondQuoteInTheSameParagraphKeepsItsSpeaker() {
        assertEquals("Mr. Darcy: “Nobody keeps you.”", prideLines[2])
    }

    @Test
    fun unattributedLinesAlternateBetweenTwoSpeakers() {
        assertEquals("Elizabeth: “You are unkind.”", prideLines[3])
        assertEquals("Mr. Darcy: “And you are proud.”", prideLines[4])
    }

    @Test
    fun sheSaidResolvesToTheRecentFemaleSpeaker() {
        assertEquals("Elizabeth: “Perhaps,”", prideLines[5])
        assertEquals("Elizabeth: “we are both wrong.”", prideLines[6])
    }

    @Test
    fun narrationAroundTheQuotesIsLeftToTheNarrator() {
        val covered = prideResult.spans.joinToString("|") { pride.text.substring(it.start, it.end) }
        assertFalse("rising" in covered)
        assertFalse("She turned" in covered)
        assertFalse("said" in covered)
    }

    @Test
    fun aSurnameJoinsTheTitledNameItEnds() {
        val darcy = prideResult.characters.first { it.key == "mr. darcy" }
        assertEquals(setOf("darcy"), darcy.aliases)
        assertEquals(VoiceGender.MALE, darcy.gender)
        assertEquals(4, darcy.utteranceCount)
        assertEquals("Mr. Darcy: “Perhaps,”", prideLines.last())
    }

    @Test
    fun aSurnameSharedByTwoTitledNamesStaysApart() {
        val book = chapter(
            0, BookLanguage.EN,
            "“My dear,” said Mr. Bennet, “do sit down.”",
            "“I will not,” said Mrs. Bennet.",
            "“Then stand,” said Mr. Bennet.",
            "“You vex me,” cried Mrs. Bennet.",
            "“Nonsense,” said Bennet.",
            "“Quite,” said Bennet.",
        )
        val keys = analyze(BookLanguage.EN, book).characters.map { it.key }.toSet()
        assertEquals(setOf("mr. bennet", "mrs. bennet", "bennet"), keys)
    }

    @Test
    fun saidTheCaptainNamesATitledCharacter() {
        val book = chapter(
            0, BookLanguage.EN,
            "“Hoist the sails!” said the Captain.",
            "“Aye,” answered Tom.",
            "“Faster,” cried the Captain.",
            "“Aye, sir,” Tom said.",
        )
        val result = analyze(BookLanguage.EN, book)
        val captain = result.characters.first { it.key == "captain" }
        assertEquals(VoiceGender.MALE, captain.gender)
        assertEquals(2, captain.utteranceCount)
    }

    @Test
    fun aNameAfterAPhraseEndIsNotTheSpeaker() {
        val book = chapter(
            0, BookLanguage.EN,
            "“Come in,” said Anne. Margaret did not move.",
            "“Come in,” said Anne.",
            "“No,” said Margaret.",
            "“Then stay,” said Anne.",
        )
        val result = analyze(BookLanguage.EN, book)
        assertEquals(3, result.characters.first { it.key == "anne" }.utteranceCount)
        // Had "Margaret did not move" been read as an attribution, she would have two lines and join the cast.
        assertFalse(result.characters.any { it.key == "margaret" })
    }

    @Test
    fun aThirdSpeakerEndsTurnTaking() {
        val book = chapter(
            0, BookLanguage.EN,
            "“One,” said Anne.",
            "“Two,” said Paul.",
            "“Three,” said Clara.",
            "“Who said that?”",
            "“One,” said Anne.",
            "“Two,” said Paul.",
            "“Three,” said Clara.",
        )
        val result = analyze(BookLanguage.EN, book)
        assertFalse(lines(result, book).any { "Who said that" in it })
    }

    @Test
    fun aLongNarrativeParagraphEndsTheConversation() {
        val book = chapter(
            0, BookLanguage.EN,
            "“Go,” said Anne.",
            "“Stay,” said Paul.",
            "“Go,” said Anne.",
            "The rain went on falling over the park for a long time, and neither of them spoke again for what seemed an age, until at last the clock struck four and the servants came in.",
            "“More tea?”",
        )
        val result = analyze(BookLanguage.EN, book)
        assertFalse(lines(result, book).any { "More tea" in it })
    }

    @Test
    fun aMinorSpeakerWithOneLineIsLeftToTheNarrator() {
        val book = chapter(
            0, BookLanguage.EN,
            "“Go,” said Anne.",
            "“Stay,” said Paul.",
            "“Go,” said Anne.",
            "“Tickets, please,” said the Conductor.",
            "“Stay,” said Paul.",
        )
        val result = analyze(BookLanguage.EN, book)
        assertFalse(result.characters.any { it.key == "conductor" })
        assertFalse(lines(result, book).any { "Tickets" in it })
    }

    @Test
    fun tooFewAttributionsFallBackToTheNarrator() {
        val book = chapter(0, BookLanguage.EN, "“Go,” said Anne.", "“Stay.”", "“Go.”", "“Stay,” said Paul.")
        assertEquals(BookCastAnalysis.EMPTY, analyze(BookLanguage.EN, book))
    }

    @Test
    fun quotesWithNoAttributionFallBackToTheNarrator() {
        val book = chapter(0, BookLanguage.EN, "“Go.”", "“Stay.”", "“Go.”", "“Stay.”", "“Why?”")
        assertEquals(BookCastAnalysis.EMPTY, analyze(BookLanguage.EN, book))
    }

    @Test
    fun plainNarrationHasNoCast() {
        val book = chapter(0, BookLanguage.EN, "# Chapter One", "It was a bright cold day in April.", "The clocks were striking.")
        val result = analyze(BookLanguage.EN, book)
        assertNull(result.style)
        assertTrue(result.characters.isEmpty())
        assertTrue(result.spans.isEmpty())
    }

    @Test
    fun aQuoteRunningOverParagraphsContinuesWithTheSameSpeaker() {
        val book = chapter(
            0, BookLanguage.EN,
            "“It began long ago,” said Anne. “We were young then.",
            "“And the house was full.”",
            "“Go on,” said Paul.",
            "“Stay,” said Paul.",
            "“No,” said Anne.",
        )
        val spoken = lines(analyze(BookLanguage.EN, book), book)
        assertTrue("Anne: “And the house was full.”" in spoken)
    }

    @Test
    fun singleQuotedDialogueIsReadWhenTheBookUsesIt() {
        val book = chapter(
            0, BookLanguage.EN,
            "‘Where are you going?’ said Alice.",
            "‘Out,’ said the Hatter.",
            "‘May I come?’ asked Alice.",
            "‘You may not,’ said the Hatter. ‘It’s my party.’",
        )
        val result = analyze(BookLanguage.EN, book)
        assertEquals(CastStyle.PROSE, result.style)
        val spoken = lines(result, book)
        assertTrue("Hatter: ‘It’s my party.’" in spoken)
        assertTrue("Alice: ‘Where are you going?’" in spoken)
    }

    // ---- Turkish ----

    private val ev = chapter(
        0, BookLanguage.TR,
        "— Buraya gel, dedi Ali Bey.",
        "— Gelemem, — diye bağırdı Ayşe. — Annem bekliyor.",
        "— Neden?",
        "— Çünkü geç oldu.",
        "Ali Bey bir süre sustu.",
        "— Peki, dedi sonunda Ali. — Yarın görüşürüz.",
        "«Görüşürüz,» dedi Ayşe.",
    )
    private val evResult = analyze(BookLanguage.TR, ev)
    private val evLines = lines(evResult, ev)

    @Test
    fun turkishDashDialogueIsProse() {
        assertEquals(CastStyle.PROSE, evResult.style)
        assertEquals(setOf("ali bey", "ayşe"), evResult.characters.map { it.key }.toSet())
    }

    @Test
    fun aSpeechVerbEndsTheSpokenPartOfADashLine() {
        assertEquals("Ali Bey: Buraya gel,", evLines[0])
    }

    @Test
    fun aDashInsideTheLineSwitchesBetweenSpeechAndNarration() {
        assertEquals("Ayşe: Gelemem,", evLines[1])
        assertEquals("Ayşe: Annem bekliyor.", evLines[2])
        assertFalse(evLines.any { "bağırdı" in it })
    }

    @Test
    fun turkishUnattributedDashLinesTakeTurns() {
        assertEquals("Ali Bey: Neden?", evLines[3])
        assertEquals("Ayşe: Çünkü geç oldu.", evLines[4])
    }

    @Test
    fun speechAfterADashLineVerbIsKept() {
        assertEquals("Ali Bey: Peki,", evLines[5])
        assertEquals("Ali Bey: Yarın görüşürüz.", evLines[6])
    }

    @Test
    fun aGivenNameJoinsTheNameWithAPostTitle() {
        val ali = evResult.characters.first { it.key == "ali bey" }
        assertEquals(setOf("ali"), ali.aliases)
        assertEquals(VoiceGender.MALE, ali.gender)
    }

    @Test
    fun guillemetsAreQuotes() {
        assertEquals("Ayşe: «Görüşürüz,»", evLines.last())
    }

    @Test
    fun turkishCurlyQuotesWithANameBeforeTheVerb() {
        val book = chapter(
            0, BookLanguage.TR,
            "“Geliyor musun?” diye sordu Zeynep.",
            "Mehmet başını salladı: “Geliyorum.”",
            "“Çabuk ol,” dedi Zeynep.",
            "“Tamam,” dedi Mehmet.",
        )
        val result = analyze(BookLanguage.TR, book)
        assertEquals(CastStyle.PROSE, result.style)
        assertEquals(VoiceGender.FEMALE, result.characters.first { it.key == "zeynep" }.gender)
        assertTrue("Zeynep: “Geliyor musun?”" in lines(result, book))
    }

    // ---- v1.5.0 device fix: one person under a short and a full name (Dorian Gray) ----

    private fun saidBy(vararg speakers: Pair<String, Int>): ChapterText = chapter(
        0, BookLanguage.EN,
        *speakers.flatMap { (name, times) -> (1..times).map { "“Line $it for $name, you know,” said $name." } }.toTypedArray(),
    )

    @Test
    fun aShortNameFoldsIntoTheFullNameItBeginsOrEnds() {
        val result = analyze(
            BookLanguage.EN,
            saidBy("Dorian" to 5, "Dorian Gray" to 3, "Sir Thomas" to 3, "Sir Thomas Burdon" to 2, "Hallward" to 2, "Basil Hallward" to 4),
        )
        val dorian = result.characters.single { "dorian" in it.aliases + it.key }
        assertEquals("Dorian", dorian.canonicalName) // the most used spelling
        assertEquals(8, dorian.utteranceCount)
        assertEquals(setOf("dorian gray"), dorian.aliases)
        val thomas = result.characters.single { "sir thomas" in it.aliases + it.key }
        assertEquals(5, thomas.utteranceCount)
        assertEquals("sir thomas burdon" in thomas.aliases + thomas.key, true)
        val basil = result.characters.single { "hallward" in it.aliases + it.key }
        assertEquals("Basil Hallward", basil.canonicalName)
        assertEquals(6, basil.utteranceCount)
        assertEquals(3, result.characters.size)
    }

    @Test
    fun aShortNameSharedByTwoPeopleStaysApart() {
        val result = analyze(BookLanguage.EN, saidBy("Mrs. Vane" to 3, "Jim Vane" to 3, "Vane" to 2))
        val keys = result.characters.map { it.key }.toSet()
        assertEquals(setOf("mrs. vane", "jim vane", "vane"), keys)
        assertTrue(result.characters.all { it.aliases.isEmpty() })
    }

    @Test
    fun foldingFollowsAChainToTheFullestName() {
        val result = analyze(BookLanguage.EN, saidBy("Henry" to 2, "Lord Henry" to 4, "Lord Henry Wotton" to 2))
        assertEquals(1, result.characters.size)
        assertEquals(8, result.characters.single().utteranceCount)
        assertEquals("Lord Henry", result.characters.single().canonicalName)
    }

    // ---- v1.5.0 device fixes: prose false positives (Frankenstein, Kuyucaklı Yusuf, Dorian Gray) ----

    @Test
    fun anInitialIsNeverANameAndMBeforeASurnameJoinsIt() {
        val book = chapter(
            0, BookLanguage.EN,
            "“Chemistry is the science,” said M. Waldman, smiling.",
            "“I agree,” said Victor.",
            "“Then study it,” said M. Waldman.",
            "“I shall,” said Victor.",
        )
        val result = analyze(BookLanguage.EN, book)
        val keys = result.characters.map { it.key }.toSet()
        assertEquals(setOf("m. waldman", "victor"), keys)
        assertEquals(VoiceGender.MALE, result.characters.single { it.key == "m. waldman" }.gender)
    }

    @Test
    fun aWordOnlyEverCapitalisedAtASentenceStartIsNotAPerson() {
        val book = chapter(
            0, BookLanguage.EN,
            "“Come in,” said Mary.",
            "Presently said: “Not yet.”",
            "“Why not?” said Mary.",
            "Presently said: “Because it is late.”",
            "Mr. Brook was by the fire. “It is late,” said Brook.",
            "“Very late,” said Brook.",
        )
        val keys = analyze(BookLanguage.EN, book).characters.map { it.key }.toSet()
        assertFalse(keys.toString(), "presently" in keys)
        assertTrue(keys.toString(), "mary" in keys)
        assertTrue(keys.toString(), keys.any { it.endsWith("brook") }) // seen mid-sentence: a name, though in no list
    }

    @Test
    fun turkishCaseEndingsAndStopWordsAreNotNames() {
        val book = chapter(
            0, BookLanguage.TR,
            "— Gel buraya, dedi Ali.",
            "Köylere seslendi: «Gelin!»",
            "— Geliyorum, dedi Ali.",
            "Köylere seslendi: «Çabuk olun!»",
            "— Sıra sende, dedi Genç.",
            "— Peki, dedi Genç.",
            "— Gülten nerede? dedi Ali.",
        )
        val keys = analyze(BookLanguage.TR, book).characters.map { it.key }.toSet()
        assertEquals(setOf("ali"), keys)
    }
}
