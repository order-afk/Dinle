package app.dinle.playback

import app.dinle.core.model.SegmentRef
import app.dinle.core.tts.EngineKind
import app.dinle.data.Settings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.5.0 spec §3.3 through the real PlaybackEngine and SynthesisPipeline: speaker switches, gaps, ECO, restarts. */
@OptIn(ExperimentalCoroutinesApi::class)
class MultiVoicePlaybackTest {
    private val host = FakeHost()
    private val sink = FakeSink()
    private var settings = Settings(engine = EngineKind.QUALITY)
    private val requests = mutableListOf<CastRequest>()

    /** Sentence 1 of chapter 0 has a speaker: "c0s1." is read as two spans, the second in the narrator's voice. */
    private var plans: (CastRequest) -> List<SpeechSpan>? = { r ->
        if (r.ref == SegmentRef(0, 1)) listOf(SpeechSpan("quote", 5), SpeechSpan("he said", r.narratorVoice)) else null
    }

    private fun TestScope.engine(vararg segmentCounts: Int, cast: CastVoicing = CastVoicing { r -> requests += r; plans(r) }): PlaybackEngine {
        val (book, chapters) = FakeBook.book(*segmentCounts)
        val clock = { testScheduler.currentTime }
        host.clock = clock
        return PlaybackEngine(
            scope = backgroundScope,
            host = host,
            sink = sink,
            findBook = { if (it == book.id) book else null },
            chapterText = { _, i -> chapters(i) },
            settings = { settings },
            installedModels = { FakeBook.models },
            positions = FakePositions(),
            saveEngineChoice = {},
            clock = clock,
            cast = cast,
        )
    }

    @Test
    fun aSpeakerSentenceIsReadSpanBySpanOnTheOneLoadedEngine() = runTest {
        val engine = engine(4)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        assertEquals(listOf("c0s0.", "quote", "he said", "c0s2.", "c0s3."), host.synthesized.map { it.first })
        assertEquals(listOf(0, 5, 0, 0, 0), host.synthesized.map { it.second.voiceId })
        // One profile for every speaker; acquire() runs exactly as often as on the single-voice path (prepare + run).
        assertEquals(1, host.acquired.distinct().size)
        assertEquals(2, host.acquired.size)
    }

    @Test
    fun everySpanIsReadAtTheSameSpeedAsTheSingleVoiceSentencesAroundIt() = runTest {
        settings = settings.copy(speed = 1.3f)
        val engine = engine(4)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        val calls = host.synthesized.map { it.second }
        assertEquals(5, calls.size)
        // Speed, steps and language are the run's for the cue, the line and the plain sentences alike.
        assertEquals(1, calls.map { it.copy(voiceId = 0) }.distinct().size)
        assertEquals(1.3f, calls.first().speed)
    }

    @Test
    fun theSingleVoicePathAcquiresAsOftenAsTheMultiVoiceOne() = runTest {
        val engine = engine(4, cast = CastVoicing.NONE)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        assertEquals(2, host.acquired.size)
    }

    @Test
    fun theSpeakerSentenceCarriesBothBuffersAndOneGap() = runTest {
        val engine = engine(4)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        val clip = 44_100 * host.audioMs / 1000
        val gap = (44_100 * SpeechSpanSynthesizer.GAP_MS / 1000).toInt()
        val chunk = sink.offered.single { it.ref == SegmentRef(0, 1) }
        assertEquals(2 * clip + gap, chunk.pcm.size)
        assertEquals(clip, sink.offered.single { it.ref == SegmentRef(0, 2) }.pcm.size)
    }

    @Test
    fun withNoPlanEverySentenceIsSynthesizedExactlyAsBefore() = runTest {
        val engine = engine(4, cast = CastVoicing.NONE)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        val single = host.synthesized.toList()
        assertEquals(listOf("c0s0.", "c0s1.", "c0s2.", "c0s3."), single.map { it.first })
        assertTrue(single.all { it.second == single.first().second })
    }

    @Test
    fun ecoNeverAsksForAPlan() = runTest {
        settings = Settings(engine = EngineKind.ECO)
        val engine = engine(4)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        assertTrue(requests.isEmpty())
        assertEquals(listOf("c0s0.", "c0s1.", "c0s2.", "c0s3."), host.synthesized.map { it.first })
    }

    @Test
    fun anEmptyPlanIsASilentButHighlightedSentence() = runTest {
        plans = { r -> if (r.ref == SegmentRef(0, 1)) emptyList() else null }
        val engine = engine(4)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        assertEquals(0, sink.offered.single { it.ref == SegmentRef(0, 1) }.pcm.size)
        assertTrue(host.synthesized.none { it.first == "c0s1." })
    }

    @Test
    fun aCastChangeRestartsTheCurrentSentenceAndIsHeardAtOnce() = runTest {
        val engine = engine(8)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        sink.hearNext() // hearing "c0s1." (the speaker sentence)
        runCurrent()
        host.synthesized.clear()
        plans = { r -> if (r.ref == SegmentRef(0, 1)) listOf(SpeechSpan("quote", 8), SpeechSpan("he said", 0)) else null }

        engine.castChanged()
        runCurrent()

        assertEquals(SegmentRef(0, 1), sink.queue.first().ref)
        assertEquals("quote" to 8, host.synthesized.first().let { it.first to it.second.voiceId }) // not the old ring entry
        assertEquals(1, host.acquired.distinct().size) // the same model, never another
    }

    @Test
    fun aCastChangeOnEcoDoesNotRestart() = runTest {
        settings = Settings(engine = EngineKind.ECO)
        val engine = engine(8)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        val flushes = sink.flushes
        engine.castChanged()
        runCurrent()
        assertEquals(flushes, sink.flushes)
    }

    @Test
    fun replayingASpeakerSentenceComesFromTheRing() = runTest {
        val engine = engine(8)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        repeat(3) { sink.hearNext(); runCurrent() }
        host.synthesized.clear()
        engine.skip(-1)
        runCurrent()
        engine.skip(-1)
        runCurrent()
        assertTrue(host.synthesized.none { it.first == "quote" || it.first == "he said" })
    }
}
