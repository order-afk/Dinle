package app.dinle.playback

import app.dinle.core.model.BookLanguage
import app.dinle.core.model.PositionSource
import app.dinle.core.model.SegmentRef
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.PlaybackError
import app.dinle.core.tts.PlaybackStatus
import app.dinle.core.tts.SleepTimer
import app.dinle.data.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackEngineTest {
    private val host = FakeHost()
    private val sink = FakeSink()
    private val positions = FakePositions()
    private val savedEngines = mutableListOf<EngineKind>()

    private var settings = Settings(engine = EngineKind.QUALITY)
    private var governor: ResourceGovernor? = null

    private fun TestScope.engine(vararg segmentCounts: Int): PlaybackEngine {
        val (book, chapters) = FakeBook.book(*segmentCounts)
        val clock = { testScheduler.currentTime }
        return PlaybackEngine(
            scope = backgroundScope,
            host = host,
            sink = sink,
            findBook = { if (it == book.id) book else null },
            chapterText = { _, i -> chapters(i) },
            settings = { settings },
            installedModels = { FakeBook.models },
            positions = positions,
            saveEngineChoice = { savedEngines += it },
            clock = clock,
            governor = governor ?: ResourceGovernor(clock).also { governor = it },
        )
    }

    private val PlaybackEngine.status get() = state.value.status

    @Test
    fun playReportsPreparingWhileTheEngineLoadsThenPlayingWhenAudible() = runTest {
        val engine = engine(4)
        host.acquireGate = CompletableDeferred()
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        // Media3 maps PREPARING to STATE_BUFFERING + playWhenReady: the foreground service starts during the load.
        assertEquals(PlaybackStatus.PREPARING, engine.status)
        assertTrue(sink.queue.isEmpty())

        host.acquireGate!!.complete(Unit)
        runCurrent()
        assertEquals(PlaybackStatus.PREPARING, engine.status) // chunks queued, nothing heard yet
        assertTrue(sink.playing)
        assertEquals(44_100, sink.sampleRate)
        assertEquals(EngineKind.QUALITY, engine.state.value.engine)

        assertEquals(SegmentRef(0, 0), sink.hearNext().ref)
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, engine.status)
        assertEquals(SegmentRef(0, 0), engine.state.value.current)
        assertEquals(PositionSource.TTS, positions.saved.last().source)
    }

    @Test
    fun staleEpochChunksAndEventsAreDropped() = runTest {
        val engine = engine(4)
        host.blockFrom = 0
        host.honorCancel = false // the late result of the old run still comes back
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        val oldEpoch = sink.acceptedEpoch

        engine.skip(+1)
        runCurrent()
        host.gate.complete(Unit)
        advanceTimeBy(50)
        runCurrent()

        assertTrue("no chunk of the superseded run reached the sink", sink.offered.none { it.epoch == oldEpoch })
        assertEquals(SegmentRef(0, 1), sink.queue.first().ref)

        val savedBefore = positions.saved.size
        sink.fireStaleAudible(oldEpoch, SegmentRef(0, 3))
        runCurrent()
        assertEquals(SegmentRef(0, 1), engine.state.value.current)
        assertEquals(savedBefore, positions.saved.size)
    }

    @Test
    fun skipDuringSynthesisCancelsTheGenerationAndRestartsAtTheTarget() = runTest {
        val engine = engine(6)
        host.blockFrom = 1 // segment 0 synthesizes, segment 1 hangs in "native" code
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, engine.status)
        val flushesBefore = sink.flushes

        engine.skip(+2)
        advanceTimeBy(20)
        runCurrent()
        assertEquals(1, host.cancelledCalls) // isCancelled turned true: the generate stopped within one step
        assertEquals(flushesBefore + 1, sink.flushes)
        assertEquals(SegmentRef(0, 2), engine.state.value.current)
        assertEquals(PlaybackStatus.BUFFERING, engine.status)

        host.gate.complete(Unit)
        advanceTimeBy(20)
        runCurrent()
        assertEquals(SegmentRef(0, 2), sink.hearNext().ref)
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, engine.status)
    }

    @Test
    fun skipBackAtTheStartRestartsTheFirstSegment() = runTest {
        val engine = engine(3)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        runCurrent()
        engine.skip(-1)
        runCurrent()
        assertEquals(SegmentRef(0, 0), sink.queue.first().ref)
    }

    @Test
    fun switchEngineRestartsTheSameSegmentOnTheNewEngine() = runTest {
        val engine = engine(6)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        sink.hearNext()
        runCurrent()
        assertEquals(SegmentRef(0, 1), engine.state.value.current)
        val flushesBefore = sink.flushes

        engine.switchEngine(EngineKind.ECO)
        runCurrent()

        assertEquals(EngineKind.ECO, host.acquired.last().kind)
        assertEquals(flushesBefore + 1, sink.flushes)
        assertEquals(22_050, sink.sampleRate)
        assertEquals(SegmentRef(0, 1), sink.queue.first().ref)
        assertEquals(PlaybackStatus.PREPARING, engine.status)
        sink.hearNext()
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, engine.status)
        assertEquals(EngineKind.ECO, engine.state.value.engine)
        assertEquals(EngineKind.ECO, savedEngines.last())
    }

    @Test
    fun failedSwitchFallsBackToThePreviousEngineAndKeepsThePosition() = runTest {
        val engine = engine(6)
        engine.play(FakeBook.id, SegmentRef(0, 3))
        runCurrent()
        sink.hearNext()
        runCurrent()
        host.failingKinds += EngineKind.ECO

        engine.switchEngine(EngineKind.ECO)
        runCurrent()

        assertEquals(EngineKind.QUALITY, engine.state.value.engine)
        assertEquals(PlaybackError.MODEL_LOAD_FAILED, engine.state.value.error)
        assertEquals(SegmentRef(0, 3), sink.queue.first().ref)
        assertEquals(44_100, sink.sampleRate)
    }

    @Test
    fun switchFailingTwiceGoesToErrorAndKeepsThePosition() = runTest {
        val engine = engine(6)
        engine.play(FakeBook.id, SegmentRef(0, 2))
        runCurrent()
        sink.hearNext()
        runCurrent()
        host.failingKinds += setOf(EngineKind.ECO, EngineKind.QUALITY)

        engine.switchEngine(EngineKind.ECO)
        runCurrent()

        assertEquals(PlaybackStatus.ERROR, engine.status)
        assertEquals(PlaybackError.MODEL_LOAD_FAILED, engine.state.value.error)
        assertEquals(SegmentRef(0, 2), engine.state.value.current)
    }

    @Test
    fun playbackCrossesChapterBoundariesSkippingEmptyChaptersThenEnds() = runTest {
        val engine = engine(2, 0, 2)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        val heard = List(4) { sink.hearNext().ref.also { runCurrent() } }
        assertEquals(listOf(SegmentRef(0, 0), SegmentRef(0, 1), SegmentRef(2, 0), SegmentRef(2, 1)), heard)
        assertEquals(SegmentRef(2, 1), engine.state.value.current)
        assertEquals(2, positions.saved.last().chapterIndex)

        sink.drain()
        runCurrent()
        assertEquals(PlaybackStatus.ENDED, engine.status)
        assertTrue(positions.flushes > 0)
    }

    @Test
    fun underrunGoesToBufferingNotPaused() = runTest {
        val engine = engine(4)
        host.blockFrom = 1
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        runCurrent()
        sink.drain() // the queue ran dry while segment 1 is still synthesizing
        runCurrent()
        assertEquals(PlaybackStatus.BUFFERING, engine.status)
        assertTrue(sink.playing)

        host.gate.complete(Unit)
        advanceTimeBy(20)
        runCurrent()
        sink.hearNext()
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, engine.status)
    }

    @Test
    fun pauseFlushesThePositionAndResumeContinues() = runTest {
        val engine = engine(4)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        runCurrent()

        engine.pause()
        runCurrent()
        assertEquals(PlaybackStatus.PAUSED, engine.status)
        assertFalse(sink.playing)
        assertEquals(1, positions.flushes)
        assertEquals(SegmentRef(0, 0), engine.state.value.current) // the reader's dim underline sits here

        engine.resume()
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, engine.status)
        assertTrue(sink.playing)
    }

    @Test
    fun skipWhilePausedStaysPaused() = runTest {
        val engine = engine(4)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        engine.pause()
        runCurrent()
        engine.skip(+1)
        runCurrent()
        assertEquals(PlaybackStatus.PAUSED, engine.status)
        assertFalse(sink.playing)
        assertEquals(SegmentRef(0, 1), engine.state.value.current)
    }

    @Test
    fun setSpeedRestartsTheCurrentSegmentAtTheNewSpeed() = runTest {
        val engine = engine(4)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        sink.hearNext()
        runCurrent()
        host.synthesized.clear()

        engine.setSpeed(1.5f)
        runCurrent()
        assertEquals(SegmentRef(0, 1), sink.queue.first().ref)
        assertEquals("c0s1.", host.synthesized.first().first)
        assertEquals(1.5f, host.synthesized.first().second.speed)
    }

    @Test
    fun producerBurstsToTheHighWatermarkThenIdlesUntilTheLowOne() = runTest {
        host.audioMs = 25_000 // QUALITY: high 60 s, low 20 s
        val engine = engine(10)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        assertEquals(3, host.synthesized.size) // 75 s buffered ≥ 60 s: stop

        sink.hearNext() // 50 s left: above low, still idle
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(3, host.synthesized.size)

        sink.hearNext() // 25 s
        sink.hearNext() // 0 s: below low, burst again
        advanceTimeBy(SynthesisPipeline.WATERMARK_POLL_MS + 1)
        runCurrent()
        assertEquals(6, host.synthesized.size)
    }

    @Test
    fun stopGoesIdleAndKeepsTheLastSpokenSegment() = runTest {
        val engine = engine(4)
        engine.play(FakeBook.id, SegmentRef(0, 1))
        runCurrent()
        sink.hearNext()
        engine.stop()
        runCurrent()
        assertEquals(PlaybackStatus.IDLE, engine.status)
        assertEquals(SegmentRef(0, 1), engine.state.value.current)
        assertTrue(sink.queue.isEmpty())
    }

    @Test
    fun noInstalledModelIsAnError() = runTest {
        val (book, chapters) = FakeBook.book(2)
        val engine = PlaybackEngine(
            backgroundScope, host, sink, { book }, { _, i -> chapters(i) }, { Settings() }, { emptyList() },
            positions, {},
        )
        engine.play(book.id, SegmentRef(0, 0))
        runCurrent()
        assertEquals(PlaybackStatus.ERROR, engine.state.value.status)
        assertEquals(PlaybackError.NO_MODEL, engine.state.value.error)
        assertNull(sink.queue.firstOrNull())
    }

    // ---- Phase 5 ----

    @Test
    fun governorLightDegradesQualityFromTheNextSegment() = runTest {
        val engine = engine(6)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        runCurrent()
        assertFalse(engine.state.value.degraded)
        host.synthesized.clear()

        governor!!.onSignals(ResourceGovernor.Signals(thermal = ResourceGovernor.Thermal.MODERATE))
        engine.skip(+1) // the producer reads the level at its next segment boundary
        runCurrent()

        assertTrue(engine.state.value.degraded)
        assertEquals(ResourceGovernor.LIGHT_STEPS, host.synthesized.first().second.numSteps)
        assertEquals(1, host.lastProfile!!.numThreads) // the one reload §3.5 allows
        assertEquals("loaded before its first timed synthesis", 1, host.acquired.last().numThreads)
    }

    @Test
    fun aGovernorReloadIsNotTimedAsSynthesis() = runTest {
        host.audioMs = 4_000 // long enough to count towards the rolling RTF
        host.loadMs = 10_000 // a slow numThreads reload
        val engine = engine(6) // segments 1..5 after the skip: all of them stay in the RTF window
        engine.play(FakeBook.id, SegmentRef(0, 0))
        advanceTimeBy(host.loadMs + 1) // the first load
        runCurrent()
        sink.hearNext()
        runCurrent()
        governor!!.onSignals(ResourceGovernor.Signals(thermal = ResourceGovernor.Thermal.MODERATE))
        engine.skip(+1)
        advanceTimeBy(host.loadMs + 1)
        runCurrent()

        assertTrue(engine.state.value.degraded)
        assertTrue("segments synthesized after the reload", host.synthesized.size >= ResourceGovernor.MIN_RTF_SAMPLES)
        // Synthesis itself takes no virtual time: had the 10 s reload been timed, the RTF would read ≥ 0.8.
        assertEquals(0.0, governor!!.rollingRtf()!!, 1e-9)
    }

    // ---- Voice (speaker) selection ----

    @Test
    fun thePersistedSpeakerForTheBooksLanguageReachesSynthesis() = runTest {
        settings = settings.copy(qualityVoiceIds = mapOf(BookLanguage.EN to 7, BookLanguage.TR to 2))
        val engine = engine(4)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        assertTrue(host.synthesized.isNotEmpty())
        assertTrue("EN book uses the EN speaker", host.synthesized.all { it.second.voiceId == 7 })
    }

    @Test
    fun theEcoSpeakerIsKeptApartFromTheQualityOne() = runTest {
        settings = Settings(engine = EngineKind.ECO, qualityVoiceIds = mapOf(BookLanguage.EN to 7), ecoVoiceIds = mapOf(BookLanguage.EN to 3))
        val engine = engine(4)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        assertTrue(host.synthesized.all { it.second.voiceId == 3 })
    }

    @Test
    fun aVoiceChangeWhilePlayingRestartsTheCurrentSentenceWithIt() = runTest {
        val engine = engine(8)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        sink.hearNext()
        runCurrent()
        assertEquals(0, host.synthesized.last().second.voiceId)
        host.synthesized.clear()

        settings = settings.copy(qualityVoiceIds = mapOf(BookLanguage.EN to 4))
        engine.voiceChanged()
        runCurrent()

        assertEquals(SegmentRef(0, 1), sink.queue.first().ref) // the sentence being heard, again
        assertEquals("c0s1.", host.synthesized.first().first) // not served from the ring at the old voice
        assertTrue(host.synthesized.all { it.second.voiceId == 4 })
    }

    @Test
    fun anUnchangedVoiceDoesNotRestart() = runTest {
        val engine = engine(8)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        val flushes = sink.flushes
        engine.voiceChanged()
        runCurrent()
        assertEquals(flushes, sink.flushes)
    }

    @Test
    fun hotSwitchesToEcoAtTheNextSentenceStartAndNeverBack() = runTest {
        val engine = engine(8)
        val events = mutableListOf<PlaybackEvent>()
        backgroundScope.launch { engine.events.collect { events += it } }
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        runCurrent()

        governor!!.onSignals(ResourceGovernor.Signals(thermal = ResourceGovernor.Thermal.SEVERE))
        runCurrent()
        assertEquals(EngineKind.QUALITY, engine.state.value.engine) // never mid-sentence

        sink.hearNext() // segment 1 starts: the boundary
        runCurrent()
        assertEquals(EngineKind.ECO, engine.state.value.engine)
        assertEquals(SegmentRef(0, 1), sink.queue.first().ref)
        assertEquals(listOf<PlaybackEvent>(PlaybackEvent.AutoEco), events)
        assertTrue("an automatic switch is not the user's saved choice", savedEngines.isEmpty())

        governor!!.onSignals(ResourceGovernor.Signals()) // cooled down
        advanceTimeBy(10 * ResourceGovernor.RECOVERY_MS)
        repeat(3) { sink.hearNext(); runCurrent() }
        assertEquals(EngineKind.ECO, engine.state.value.engine)
    }

    @Test
    fun hotWithoutAutoEcoStaysOnLightQuality() = runTest {
        settings = settings.copy(autoEco = false)
        val engine = engine(6)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        governor!!.onSignals(ResourceGovernor.Signals(thermal = ResourceGovernor.Thermal.SEVERE))
        runCurrent()
        sink.hearNext()
        runCurrent()
        assertEquals(EngineKind.QUALITY, engine.state.value.engine)
        engine.skip(+1)
        runCurrent()
        assertTrue(engine.state.value.degraded)
    }

    @Test
    fun previousSentenceComesFromTheRingWithoutSynthesis() = runTest {
        val engine = engine(8)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        repeat(4) { sink.hearNext(); runCurrent() } // heard 0..3
        host.synthesized.clear()

        repeat(3) {
            engine.skip(-1)
            runCurrent()
        }
        assertEquals(SegmentRef(0, 0), sink.queue.first().ref)
        assertTrue("◀ ×3 re-synthesized ${host.synthesized}", host.synthesized.none { it.first in setOf("c0s0.", "c0s1.", "c0s2.", "c0s3.") })
    }

    @Test
    fun resumeAfterALongPauseReplaysTheSentenceFromTheRing() = runTest {
        val engine = engine(6)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        sink.hearNext()
        runCurrent()
        engine.pause()
        runCurrent()
        advanceTimeBy(PlaybackEngine.REPLAY_AFTER_PAUSE_MS + 1)
        host.synthesized.clear()

        engine.resume()
        runCurrent()
        assertEquals(SegmentRef(0, 1), sink.queue.first().ref)
        assertTrue(host.synthesized.none { it.first == "c0s1." })
        assertTrue(sink.playing)
    }

    @Test
    fun fiveMinutesPausedReleasesTheEngineAndPlayBuffersAgain() = runTest {
        val engine = engine(6)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        runCurrent()
        engine.pause()
        runCurrent()
        advanceTimeBy(PlaybackEngine.IDLE_RELEASE_MS - 1)
        runCurrent()
        assertEquals(0, host.releases)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(1, host.releases)
        assertTrue(sink.queue.isEmpty())

        engine.resume()
        runCurrent()
        assertEquals(PlaybackStatus.BUFFERING, engine.status)
        assertEquals(SegmentRef(0, 0), sink.hearNext().ref)
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, engine.status)
    }

    @Test
    fun resumingBeforeTheIdleTimeoutKeepsTheEngine() = runTest {
        val engine = engine(4)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        engine.pause()
        runCurrent()
        advanceTimeBy(60_000)
        engine.resume()
        runCurrent()
        advanceTimeBy(PlaybackEngine.IDLE_RELEASE_MS)
        runCurrent()
        assertEquals(0, host.releases)
    }

    @Test
    fun endOfChapterSleepStopsAtTheChapterBoundary() = runTest {
        val engine = engine(2, 2)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        // A restart after setting it: the producer re-reads the timer and queues nothing past chapter 0.
        engine.setSleepTimer(SleepTimer.EndOfChapter)
        host.synthesized.clear()
        engine.skip(0)
        runCurrent()
        assertEquals(listOf(SegmentRef(0, 0), SegmentRef(0, 1)), sink.queue.map { it.ref })
        assertEquals(SleepTimer.EndOfChapter, engine.sleepTimer.value)

        sink.hearNext()
        sink.hearNext()
        runCurrent()
        sink.drain()
        runCurrent()
        assertEquals(PlaybackStatus.PAUSED, engine.status)
        assertEquals(SegmentRef(0, 1), engine.state.value.current)
        assertNull(engine.sleepTimer.value)
        assertTrue(host.synthesized.none { it.first.startsWith("c1") })
    }

    @Test
    fun endOfChapterSleepSetLateStopsAtTheFirstFrameOfTheNextChapter() = runTest {
        val engine = engine(2, 2)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent() // all four segments are already queued
        sink.hearNext()
        engine.setSleepTimer(SleepTimer.EndOfChapter)
        runCurrent()
        sink.hearNext()
        sink.hearNext() // chapter 1 begins
        runCurrent()
        assertEquals(PlaybackStatus.PAUSED, engine.status)
        assertEquals(SegmentRef(0, 1), engine.state.value.current)
    }

    @Test
    fun minutesSleepFadesOutThenPauses() = runTest {
        host.audioMs = 30_000
        val engine = engine(40)
        engine.play(FakeBook.id, SegmentRef(0, 0))
        runCurrent()
        sink.hearNext()
        runCurrent()
        engine.setSleepTimer(SleepTimer.Minutes(1))
        runCurrent()
        assertEquals(testScheduler.currentTime + 60_000, engine.state.value.sleepAtMillis)

        advanceTimeBy(60_000 - SleepTimerJob.FADE_MS - 1)
        assertEquals(PlaybackStatus.PLAYING, engine.status)
        assertTrue(sink.volumes.none { it < 1f })
        advanceTimeBy(SleepTimerJob.FADE_MS + 200)
        runCurrent()
        assertEquals(PlaybackStatus.PAUSED, engine.status)
        assertTrue(sink.volumes.any { it in 0.01f..0.99f })
        assertEquals(1f, sink.volumes.last()) // restored for the next play, after the pause
        assertNull(engine.state.value.sleepAtMillis)
    }
}
