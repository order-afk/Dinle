package app.dinle.core.cast

import app.dinle.core.cast.VoiceAgeTone.ADULT
import app.dinle.core.cast.VoiceAgeTone.MATURE
import app.dinle.core.cast.VoiceAgeTone.YOUNG
import app.dinle.core.cast.VoiceGender.FEMALE
import app.dinle.core.cast.VoiceGender.MALE
import app.dinle.core.cast.VoiceGender.UNKNOWN
import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCastAssignerTest {
    private val hamletCast = listOf(
        CastMember("hamlet", MALE, ADULT, 10),
        CastMember("ophelia", FEMALE, ADULT, 5),
        CastMember("ghost", MALE, MATURE, 3),
        CastMember("someone", UNKNOWN, ADULT, 1),
    )

    @Test
    fun eachCharacterTakesTheBestUnusedVoiceOfItsGenderAndAge() {
        val voices = VoiceCastAssigner.assign(BookLanguage.EN, hamletCast, narratorVoice = 1)
        // 13 of 18 known lines are men's (72 %): the unknown speaker takes the next free man's voice, not a woman's.
        assertEquals(mapOf("hamlet" to 8, "ophelia" to 4, "ghost" to 9, "someone" to 6), voices)
    }

    @Test
    fun assignmentIsDeterministicWhateverTheInputOrder() {
        val a = VoiceCastAssigner.assign(BookLanguage.EN, hamletCast, 1)
        val b = VoiceCastAssigner.assign(BookLanguage.EN, hamletCast.reversed(), 1)
        val c = VoiceCastAssigner.assign(BookLanguage.EN, hamletCast.shuffled(java.util.Random(7)), 1)
        assertEquals(a, b)
        assertEquals(a, c)
    }

    @Test
    fun aLockedVoiceIsKeptAndTakenOutOfThePool() {
        val members = hamletCast.map { if (it.key == "hamlet") it.copy(lockedVoice = 9) else it }
        val voices = VoiceCastAssigner.assign(BookLanguage.EN, members, 1)
        assertEquals(9, voices["hamlet"])
        assertEquals(6, voices["ghost"]) // the next mature male, since 9 is taken
    }

    @Test
    fun aLockedVoiceMayBeAVoiceAutoCastWouldNeverPick() {
        val voices = VoiceCastAssigner.assign(BookLanguage.TR, listOf(CastMember("ali", MALE, YOUNG, 4, lockedVoice = 5)), 8)
        assertEquals(5, voices["ali"])
    }

    @Test
    fun theNarratorVoiceIsLeftOutWhileOtherVoicesRemain() {
        val crowd = (1..25).map { CastMember("m$it", MALE, MATURE, 30 - it) }
        val voices = VoiceCastAssigner.assign(BookLanguage.EN, crowd, narratorVoice = 9)
        assertTrue(voices.values.none { it == 9 })
    }

    @Test
    fun turkishAutoCastNeverPicksANonEligibleVoice() {
        val crowd = (1..40).map { i ->
            CastMember("c$i", listOf(MALE, FEMALE, UNKNOWN)[i % 3], listOf(YOUNG, ADULT, MATURE)[i % 3], 50 - i)
        }
        for (narrator in 0..9) {
            val voices = VoiceCastAssigner.assign(BookLanguage.TR, crowd, narrator)
            assertTrue("narrator $narrator: $voices", voices.values.all { it in setOf(1, 3, 6, 7, 8, 9) })
        }
    }

    @Test
    fun turkishFemaleAdultFallsBackToAnEligibleFemaleVoice() {
        // Turkish 0, 2 and 4 (the adult women) are below the bar, so an adult woman gets a young female voice.
        val voices = VoiceCastAssigner.assign(BookLanguage.TR, listOf(CastMember("ayşe hanım", FEMALE, ADULT, 3)), 8)
        assertEquals(1, voices["ayşe hanım"])
    }

    @Test
    fun whenTheGenderPoolRunsOutVoicesAreSharedEvenly() {
        val men = (1..10).map { CastMember("man$it", MALE, ADULT, 20 - it) }
        val voices = VoiceCastAssigner.assign(BookLanguage.EN, men, narratorVoice = 1)
        assertTrue(voices.values.all { VoiceCatalog.profile(BookLanguage.EN, it).gender == MALE })
        val uses = voices.values.groupingBy { it }.eachCount()
        assertEquals(setOf(5, 6, 7, 8, 9), uses.keys)
        assertTrue(uses.values.all { it == 2 })
    }

    @Test
    fun theMostTalkativeCharactersChooseFirst() {
        val voices = VoiceCastAssigner.assign(
            BookLanguage.EN,
            listOf(CastMember("minor", MALE, MATURE, 1), CastMember("lead", MALE, MATURE, 40)),
            narratorVoice = 1,
        )
        assertEquals(9, voices["lead"])
        assertEquals(6, voices["minor"])
    }

    /** On-device: Dorian (193 lines), Ahab and Horatio were given voice 9 while the narrator read in voice 9. */
    @Test
    fun theLeadNeverTakesTheNarratorsVoice() {
        val cast = listOf(CastMember("dorian", MALE, YOUNG, 193), CastMember("henry", MALE, MATURE, 120), CastMember("basil", MALE, ADULT, 90))
        val voices = VoiceCastAssigner.assign(BookLanguage.EN, cast, narratorVoice = 9)
        assertTrue(voices.toString(), voices.values.none { it == 9 })
        assertEquals(6, voices["henry"]) // the mature voice left once 9 is the narrator's
    }

    @Test
    fun theNarratorsVoiceIsUsedOnlyWhenItsGenderHasNoOther() {
        // Turkish women: 1 and 3 are the only auto-cast voices. With 3 narrating, every woman shares 1, never 3.
        val women = (1..4).map { CastMember("k$it", FEMALE, YOUNG, 10 - it) }
        assertEquals(setOf(1), VoiceCastAssigner.assign(BookLanguage.TR, women, narratorVoice = 3).values.toSet())
    }

    /** On-device (Moby-Dick): once five men had the male voices, every unknown crewman spilled into a woman's voice. */
    @Test
    fun unknownSpeakersInAMansBookStayInMensVoices() {
        val crew = listOf(
            CastMember("ishmael", MALE, YOUNG, 120), CastMember("ahab", MALE, MATURE, 103), CastMember("stubb", MALE, ADULT, 80),
            CastMember("starbuck", MALE, ADULT, 70), CastMember("queequeg", MALE, ADULT, 20),
        ) + listOf("flask", "bildad", "fleece", "daggoo", "tashtego", "perth", "dough-boy").mapIndexed { i, k ->
            CastMember(k, UNKNOWN, if (i % 2 == 0) MATURE else ADULT, 10 - i)
        }
        val voices = VoiceCastAssigner.assign(BookLanguage.EN, crew, narratorVoice = 9)
        assertTrue(voices.toString(), voices.values.all { VoiceCatalog.profile(BookLanguage.EN, it).gender == MALE })
        assertTrue(voices.toString(), voices.values.none { it == 9 })
    }

    @Test
    fun withNoDominantGenderUnknownsTakeTheNarratorsGenderInGrownVoices() {
        val cast = listOf(
            CastMember("emma", FEMALE, ADULT, 10), CastMember("george", MALE, ADULT, 10),
            CastMember("voice", UNKNOWN, MATURE, 5), CastMember("other", UNKNOWN, ADULT, 4),
        )
        val voices = VoiceCastAssigner.assign(BookLanguage.EN, cast, narratorVoice = 1)
        // Narrator 1 is a woman: unknowns get women's adult or mature voices, never the young voice 0.
        listOf("voice", "other").forEach { k ->
            val p = VoiceCatalog.profile(BookLanguage.EN, voices.getValue(k))
            assertEquals(FEMALE, p.gender)
            assertTrue(p.ageTone != YOUNG)
        }
        assertEquals(2, voices["voice"]) // the mature woman
    }

    @Test
    fun anUnknownMatureSpeakerNeverGetsTheYoungFemaleVoice() {
        for (narrator in 0..9) {
            val crowd = (1..12).map { CastMember("u$it", UNKNOWN, MATURE, 20 - it) }
            val voices = VoiceCastAssigner.assign(BookLanguage.EN, crowd, narrator)
            assertTrue("narrator $narrator: $voices", voices.values.none { it == 0 })
        }
    }

    /** On-device (Hamlet): the King and Polonius were given young voices once the top men had the grown ones. */
    @Test
    fun matureCharactersShareGrownVoicesRatherThanTakeYoungOnes() {
        val cast = listOf(
            CastMember("hamlet", MALE, ADULT, 300), CastMember("horatio", MALE, ADULT, 108),
            CastMember("king", MALE, MATURE, 100), CastMember("polonius", MALE, MATURE, 85),
        )
        val voices = VoiceCastAssigner.assign(BookLanguage.EN, cast, narratorVoice = 9)
        assertEquals(8, voices["hamlet"])
        assertEquals(6, voices["horatio"])
        listOf("king", "polonius").forEach { k -> assertTrue(voices.toString(), VoiceCatalog.profile(BookLanguage.EN, voices.getValue(k)).ageTone != YOUNG) }
    }

    @Test
    fun adultsPreferAdultThenMatureThenYoung() {
        val voices = VoiceCastAssigner.assign(BookLanguage.EN, (1..4).map { CastMember("a$it", MALE, ADULT, 10 - it) }, narratorVoice = 1)
        assertEquals(listOf(8, 9, 6, 5), (1..4).map { voices.getValue("a$it") })
    }

    @Test
    fun theDominantGenderNeedsSeventyPercentOfKnownLines() {
        assertEquals(MALE, VoiceCastAssigner.dominantGender(listOf(CastMember("a", MALE, ADULT, 70), CastMember("b", FEMALE, ADULT, 30))))
        assertEquals(null, VoiceCastAssigner.dominantGender(listOf(CastMember("a", MALE, ADULT, 69), CastMember("b", FEMALE, ADULT, 31))))
        assertEquals(FEMALE, VoiceCastAssigner.dominantGender(listOf(CastMember("a", FEMALE, ADULT, 9), CastMember("u", UNKNOWN, ADULT, 99))))
        assertEquals(null, VoiceCastAssigner.dominantGender(listOf(CastMember("u", UNKNOWN, ADULT, 9))))
    }

    @Test
    fun anEmptyCastAssignsNothing() {
        assertEquals(emptyMap<String, Int>(), VoiceCastAssigner.assign(BookLanguage.EN, emptyList(), 1))
    }
}
