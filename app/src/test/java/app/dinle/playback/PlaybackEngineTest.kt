package app.dinle.playback

import app.dinle.core.model.PositionSource
import app.dinle.core.model.SegmentRef
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.PlaybackError
import app.dinle.core.tts.PlaybackStatus
import app.dinle.data.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

    private fun TestScope.engine(vararg segmentCounts: Int): PlaybackEngine {
        val (book, chapters) = FakeBook.book(*segmentCounts)
        return PlaybackEngine(
            scope = backgroundScope,
            host = host,
            sink = sink,
            findBook = { if (it == book.id) book else null },
            chapterText = { _, i -> chapters(i) },
            settings = { Settings(engine = EngineKind.QUALITY) },
            installedModels = { FakeBook.models },
            positions = positions,
            saveEngineChoice = { savedEngines += it },
            clock = { testScheduler.currentTime },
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
}
