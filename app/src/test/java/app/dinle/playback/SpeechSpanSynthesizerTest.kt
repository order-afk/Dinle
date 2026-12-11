package app.dinle.playback

import app.dinle.core.model.BookLanguage
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.EngineProfile
import app.dinle.core.tts.SynthesisParams
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechSpanSynthesizerTest {
    private val profile = EngineProfile(EngineKind.QUALITY, "q", numThreads = 2)
    private val params = SynthesisParams(BookLanguage.EN, voiceId = 0, speed = 1.1f)
    private val rate = 44_100
    private val gap = (rate * SpeechSpanSynthesizer.GAP_MS / 1000).toInt()
    private val host = FakeHost().apply { audioMs = 100 }
    private val clip = rate * 100 / 1000

    private suspend fun synth(vararg spans: SpeechSpan, cancelled: () -> Boolean = { false }) =
        SpeechSpanSynthesizer.synthesize(host, profile, params, spans.toList(), rate, isCancelled = cancelled)

    @Test
    fun eachSpanIsOneCallOnTheSameProfileWithOnlyTheSpeakerChanged() = runTest {
        synth(SpeechSpan("Hello,", 5), SpeechSpan("he said.", 0))
        assertEquals(listOf("Hello," to params.copy(voiceId = 5), "he said." to params.copy(voiceId = 0)), host.synthesized)
        assertEquals(profile, host.lastProfile)
        assertTrue("never loads a model", host.acquired.isEmpty())
    }

    @Test
    fun buffersAreJoinedWholeWithAGapAtEachVoiceChange() = runTest {
        val pcm = synth(SpeechSpan("A", 5), SpeechSpan("b", 0), SpeechSpan("C", 7))!!
        assertEquals(3 * clip + 2 * gap, pcm.size)
    }

    @Test
    fun everySpanGetsTheRunsSpeedStepsAndLanguage() = runTest {
        synth(SpeechSpan("Ophelia.", 0, isSpeakerCue = true, pauseAfter = true), SpeechSpan("No more but so?", 4), SpeechSpan("x", 9))
        assertEquals(listOf(params.copy(voiceId = 0), params.copy(voiceId = 4), params.copy(voiceId = 9)), host.synthesized.map { it.second })
    }

    @Test
    fun aSpokenCueIsFollowedByASentencePauseNotABreath() = runTest {
        val pause = rate * GapPolicy.SENTENCE_MS / 1000
        val pcm = synth(SpeechSpan("Ophelia.", 0, isSpeakerCue = true, pauseAfter = true), SpeechSpan("No more but so?", 4))!!
        assertEquals(2 * clip + pause, pcm.size)
    }

    @Test
    fun theSentencePauseFollowsTheUsersPauseScaleAndAlsoHoldsInOneVoice() = runTest {
        val pcm = SpeechSpanSynthesizer.synthesize(
            host, profile, params, listOf(SpeechSpan("Ophelia.", 4, pauseAfter = true), SpeechSpan("Good.", 4)), rate, pauseScale = 1.5f,
        ) { false }!!
        assertEquals(2 * clip + rate * (GapPolicy.SENTENCE_MS * 3 / 2) / 1000, pcm.size)
    }

    @Test
    fun noGapBetweenTwoSpansInTheSameVoice() = runTest {
        val pcm = synth(SpeechSpan("A", 5), SpeechSpan("B", 5))!!
        assertEquals(2 * clip, pcm.size)
    }

    @Test
    fun theLastSpansTailIsKept() = runTest {
        host.audioMs = 537
        val pcm = synth(SpeechSpan("Gel,", 3), SpeechSpan("vardı.", 8))!!
        val one = rate * 537 / 1000
        assertEquals(2 * one + gap, pcm.size) // every sample of "vardı." is there
    }

    @Test
    fun anEmptyPlanIsSilence() = runTest {
        assertEquals(0, synth()!!.size)
        assertTrue(host.synthesized.isEmpty())
    }

    @Test
    fun aCancelledSpanCancelsTheSentence() = runTest {
        host.blockFrom = 1
        host.gate = CompletableDeferred()
        assertNull(synth(SpeechSpan("A", 5), SpeechSpan("B", 0)) { true })
    }
}
