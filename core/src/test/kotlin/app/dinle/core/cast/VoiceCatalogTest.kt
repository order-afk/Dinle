package app.dinle.core.cast

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCatalogTest {
    private val languages = listOf(BookLanguage.EN, BookLanguage.TR)

    @Test
    fun everyLanguageListsTheTenSupertonicSpeakersInIdOrder() {
        for (language in languages) {
            assertEquals((0 until VoiceCatalog.VOICE_COUNT).toList(), VoiceCatalog.profiles(language).map { it.id })
        }
    }

    @Test
    fun turkishVoiceFiveIsNeverAutoCast() {
        assertFalse(VoiceCatalog.profile(BookLanguage.TR, 5).autoCastEligible)
        assertTrue(VoiceCatalog.autoCastVoices(BookLanguage.TR).none { it.id == 5 })
    }

    @Test
    fun turkishAutoCastPoolLeavesOutTheLowScoredVoices() {
        assertEquals(listOf(1, 3, 6, 7, 8, 9), VoiceCatalog.autoCastVoices(BookLanguage.TR).map { it.id })
    }

    @Test
    fun everyEnglishVoiceIsEligibleForAutoCast() {
        assertEquals((0..9).toList(), VoiceCatalog.autoCastVoices(BookLanguage.EN).map { it.id })
    }

    @Test
    fun autoCastEligibilityFollowsTheMinimumScore() {
        for (language in languages) {
            for (p in VoiceCatalog.profiles(language)) {
                assertEquals("$language ${p.id}", p.score >= VoiceCatalog.AUTO_CAST_MIN_SCORE, p.autoCastEligible)
            }
        }
    }

    @Test
    fun aNarratorEligibleVoiceIsAlsoAutoCastEligible() {
        for (language in languages) {
            assertTrue(VoiceCatalog.profiles(language).filter { it.narratorEligible }.all { it.autoCastEligible })
        }
    }

    @Test
    fun voicesZeroToFourAreFemaleAndFiveToNineMale() {
        for (language in languages) {
            val profiles = VoiceCatalog.profiles(language)
            assertTrue(profiles.take(5).all { it.gender == VoiceGender.FEMALE })
            assertTrue(profiles.drop(5).all { it.gender == VoiceGender.MALE })
        }
    }

    @Test
    fun bestScoredVoicesMatchTheTable() {
        assertEquals(VoiceProfile(9, VoiceGender.MALE, VoiceAgeTone.MATURE, 5.0f, true, true), VoiceCatalog.profile(BookLanguage.EN, 9))
        assertEquals(VoiceProfile(8, VoiceGender.MALE, VoiceAgeTone.ADULT, 5.0f, true, true), VoiceCatalog.profile(BookLanguage.TR, 8))
        assertEquals(VoiceProfile(0, VoiceGender.FEMALE, VoiceAgeTone.ADULT, 1.5f, false, false), VoiceCatalog.profile(BookLanguage.TR, 0))
    }

    @Test
    fun anOutOfRangeIdIsClamped() {
        assertEquals(0, VoiceCatalog.profile(BookLanguage.EN, -3).id)
        assertEquals(9, VoiceCatalog.profile(BookLanguage.TR, 42).id)
    }
}
