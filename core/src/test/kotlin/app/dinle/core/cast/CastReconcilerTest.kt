package app.dinle.core.cast

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CastReconcilerTest {
    private val analysis = BookCastAnalysis(
        style = CastStyle.PROSE,
        characters = listOf(
            DetectedCharacter("mr. darcy", "Mr. Darcy", setOf("darcy"), VoiceGender.MALE, VoiceAgeTone.ADULT, 9),
            DetectedCharacter("elizabeth", "Elizabeth", emptySet(), VoiceGender.FEMALE, VoiceAgeTone.ADULT, 7),
            DetectedCharacter("jane", "Jane", emptySet(), VoiceGender.FEMALE, VoiceAgeTone.ADULT, 2),
        ),
        spans = listOf(
            SpeakerSpan(0, 0, 0, 5, "mr. darcy"),
            SpeakerSpan(0, 1, 10, 20, "elizabeth"),
        ),
    )

    @Test
    fun withoutLocksEveryoneIsAutoCast() {
        val cast = CastReconciler.reconcile(analysis, emptyList(), BookLanguage.EN, narratorVoice = 1)
        assertEquals(listOf("mr. darcy", "elizabeth", "jane"), cast.entries.map { it.key })
        assertTrue(cast.entries.none { it.isUserLocked })
        assertEquals(listOf(8, 4, 3), cast.entries.map { it.voiceId })
        assertEquals(CastStyle.PROSE, cast.style)
        assertEquals(analysis.spans, cast.spans)
    }

    @Test
    fun aLockMatchedByAliasKeepsItsNameAndVoiceAndTakesTheLines() {
        val cast = CastReconciler.reconcile(analysis, listOf(CastLock("Darcy", 2)), BookLanguage.EN, 1)
        val darcy = cast.entries.first { it.key == "darcy" }
        assertEquals("Darcy", darcy.canonicalName)
        assertEquals(2, darcy.voiceId)
        assertTrue(darcy.isUserLocked)
        assertEquals(0, darcy.lockIndex)
        assertEquals(9, darcy.utteranceCount)
        assertEquals(setOf("mr. darcy"), darcy.aliases)
        assertEquals("darcy", cast.spans.first().characterKey)
        assertTrue(cast.entries.none { it.key == "mr. darcy" })
    }

    @Test
    fun aMergedAliasPullsItsCharacterIntoTheLock() {
        val cast = CastReconciler.reconcile(analysis, listOf(CastLock("Elizabeth", 4, aliases = setOf("Jane"))), BookLanguage.EN, 1)
        val lizzy = cast.entries.first { it.key == "elizabeth" }
        assertEquals(9, lizzy.utteranceCount)
        assertEquals(setOf("jane"), lizzy.aliases)
        assertTrue(cast.entries.none { it.key == "jane" })
    }

    @Test
    fun freeCharactersAvoidLockedVoices() {
        val cast = CastReconciler.reconcile(analysis, listOf(CastLock("Elizabeth", 4)), BookLanguage.EN, 1)
        assertEquals(3, cast.entries.first { it.key == "jane" }.voiceId)
        assertFalse(cast.entries.first { it.key == "jane" }.isUserLocked)
    }

    @Test
    fun aLockNobodyMatchedStaysWithNoLines() {
        val cast = CastReconciler.reconcile(analysis, listOf(CastLock("Wickham", 7)), BookLanguage.EN, 1)
        val wickham = cast.entries.first { it.key == "wickham" }
        assertEquals(0, wickham.utteranceCount)
        assertEquals(7, wickham.voiceId)
        assertEquals(VoiceGender.UNKNOWN, wickham.gender)
        assertEquals(wickham, cast.entries.last())
    }

    @Test
    fun reconcilingAnEmptyAnalysisKeepsTheLocks() {
        val cast = CastReconciler.reconcile(BookCastAnalysis.EMPTY, listOf(CastLock("Ali Bey", 8)), BookLanguage.TR, 1)
        assertNull(cast.style)
        assertEquals(listOf("ali bey"), cast.entries.map { it.key })
        assertEquals(VoiceGender.MALE, cast.entries.single().gender)
    }

    @Test
    fun reconcileIsDeterministic() {
        val locks = listOf(CastLock("Darcy", 2))
        assertEquals(
            CastReconciler.reconcile(analysis, locks, BookLanguage.EN, 1),
            CastReconciler.reconcile(analysis, locks, BookLanguage.EN, 1),
        )
    }
}
