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
        assertEquals(mapOf("hamlet" to 8, "ophelia" to 4, "ghost" to 9, "someone" to 3), voices)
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

    @Test
    fun anEmptyCastAssignsNothing() {
        assertEquals(emptyMap<String, Int>(), VoiceCastAssigner.assign(BookLanguage.EN, emptyList(), 1))
    }
}
