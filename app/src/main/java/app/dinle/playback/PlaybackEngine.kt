package app.dinle.playback

import android.util.Log
import app.dinle.core.model.Book
import app.dinle.core.model.BookId
import app.dinle.core.model.ChapterText
import app.dinle.core.model.PositionSource
import app.dinle.core.model.ReadingPosition
import app.dinle.core.model.SegmentRef
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.EngineProfile
import app.dinle.core.tts.PlaybackController
import app.dinle.core.tts.PlaybackError
import app.dinle.core.tts.PlaybackState
import app.dinle.core.tts.PlaybackStatus
import app.dinle.core.tts.SleepTimer
import app.dinle.core.tts.SynthesisParams
import app.dinle.data.InstalledModel
import app.dinle.data.Settings
import app.dinle.tts.EngineLoadException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * The one [PlaybackController] (§3.3): a single actor that owns the producer, the sink and the state machine.
 * UI calls and MediaSession calls both become messages in one inbox, and sink/producer callbacks join the same
 * inbox, so every state change happens on the actor, in order.
 *
 * Every Play-from, Skip, SetSpeed and SwitchEngine goes through [restartAt]: epoch++ → cancel and join the
 * producer → flush the sink → (optionally reload the engine) → start the producer at the segment.
 */
class PlaybackEngine(
    private val scope: CoroutineScope,
    private val host: EngineHost,
    private val sink: AudioSink,
    private val findBook: suspend (BookId) -> Book?,
    private val chapterText: suspend (Book, Int) -> ChapterText,
    private val settings: suspend () -> Settings,
    private val installedModels: suspend () -> List<InstalledModel>,
    private val positions: PositionWriter,
    private val saveEngineChoice: suspend (EngineKind) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) : PlaybackController {

    private sealed interface Msg {
        data class Play(val bookId: BookId, val from: SegmentRef) : Msg
        data object Pause : Msg
        data object Resume : Msg
        data class Skip(val delta: Int) : Msg
        data class SwitchEngine(val kind: EngineKind) : Msg
        data class SetSpeed(val speed: Float) : Msg
        data object Stop : Msg
        data class Audible(val epoch: Int, val ref: SegmentRef, val charStart: Int) : Msg
        data class Drained(val epoch: Int) : Msg
        data class SinkFailed(val epoch: Int, val error: Throwable) : Msg
        data class Producer(val event: ProducerEvent) : Msg
    }

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val inbox = Channel<Msg>(Channel.UNLIMITED)
    private val pipeline = SynthesisPipeline(host, sink, clock)

    // Read by the producer's isCancelled lambda on the tts-synth thread; everything below it is actor-confined.
    private val epoch = AtomicInteger(0)
    private var source: SegmentSource? = null
    private var producer: Job? = null
    private var producerFinished = false
    private var playWhenReady = false
    private var kind: EngineKind? = null
    private var profile: EngineProfile? = null
    private var params: SynthesisParams? = null
    private var sampleRate = 0
    private var speed: Float? = null

    /** Real-time factor of recent synthesis; read by Phase 5's governor. */
    val meanRtf: Double get() = pipeline.meanRtf

    init {
        sink.setListener(object : AudioSink.Listener {
            override fun onAudible(epoch: Int, ref: SegmentRef, charStart: Int) {
                inbox.trySend(Msg.Audible(epoch, ref, charStart))
            }

            override fun onDrained(epoch: Int) {
                inbox.trySend(Msg.Drained(epoch))
            }

            override fun onError(epoch: Int, error: Throwable) {
                inbox.trySend(Msg.SinkFailed(epoch, error))
            }
        })
        scope.launch {
            for (msg in inbox) {
                try {
                    handle(msg)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The actor must survive anything one message does; the position is kept for a retry.
                    Log.e(TAG, "playback failed on $msg", e)
                    fail(PlaybackError.SYNTHESIS_FAILED)
                }
            }
        }
    }

    override fun play(bookId: BookId, from: SegmentRef) {
        inbox.trySend(Msg.Play(bookId, from))
    }

    override fun pause() {
        inbox.trySend(Msg.Pause)
    }

    override fun resume() {
        inbox.trySend(Msg.Resume)
    }

    override fun skip(deltaSegments: Int) {
        inbox.trySend(Msg.Skip(deltaSegments))
    }

    override fun switchEngine(kind: EngineKind) {
        inbox.trySend(Msg.SwitchEngine(kind))
    }

    override fun setSpeed(speed: Float) {
        inbox.trySend(Msg.SetSpeed(speed.coerceIn(0.5f, 2.0f)))
    }

    /** Phase 5 (sleep timer is a Phase 4 non-goal). */
    override fun setSleepTimer(timer: SleepTimer?) = Unit

    override fun stop() {
        inbox.trySend(Msg.Stop)
    }

    private suspend fun handle(msg: Msg) {
        when (msg) {
            is Msg.Play -> onPlay(msg.bookId, msg.from)
            Msg.Pause -> onPause()
            Msg.Resume -> onResume()
            is Msg.Skip -> onSkip(msg.delta)
            is Msg.SwitchEngine -> onSwitchEngine(msg.kind)
            is Msg.SetSpeed -> onSetSpeed(msg.speed)
            Msg.Stop -> onStop()
            is Msg.Audible -> onAudible(msg)
            is Msg.Drained -> onDrained(msg.epoch)
            is Msg.SinkFailed -> if (msg.epoch == epoch.get()) {
                Log.e(TAG, "audio output failed", msg.error)
                fail(PlaybackError.AUDIO_OUTPUT_FAILED)
            }
            is Msg.Producer -> onProducer(msg.event)
        }
    }

    private suspend fun onPlay(bookId: BookId, from: SegmentRef) {
        playWhenReady = true
        // §3.3: BUFFERING + playWhenReady from the moment Play is pressed, engine load included, or Media3
        // will not start the foreground service and the cached-app freezer can stall synthesis.
        publish { it.copy(status = PlaybackStatus.PREPARING, bookId = bookId, current = from, error = null) }

        val book = source?.book?.takeIf { it.id == bookId } ?: findBook(bookId)
        if (book == null) {
            playWhenReady = false
            publish { it.copy(status = PlaybackStatus.IDLE) }
            return
        }
        if (source?.book?.id != bookId) {
            source = SegmentSource(book) { chapterText(book, it) }
        }
        val start = source?.normalize(from) ?: return finish()
        val wanted = kind ?: settings().engine
        // Always "acquire": free when resident, and it picks up voice/pause settings changed since the last play.
        restartAt(start, PlaybackStatus.PREPARING) { prepareEngine(wanted) == null }
    }

    private suspend fun onPause() {
        if (_state.value.status !in ACTIVE) return
        playWhenReady = false
        sink.pause()
        publish { it.copy(status = PlaybackStatus.PAUSED) }
        positions.flush()
    }

    private suspend fun onResume() {
        val s = _state.value
        when (s.status) {
            PlaybackStatus.PAUSED -> {
                playWhenReady = true
                sink.play()
                publish { it.copy(status = if (sink.bufferedMs > 0) PlaybackStatus.PLAYING else PlaybackStatus.BUFFERING) }
            }
            PlaybackStatus.IDLE, PlaybackStatus.ERROR -> {
                val bookId = s.bookId ?: return
                onPlay(bookId, s.current ?: SegmentRef(0, 0))
            }
            else -> Unit
        }
    }

    private suspend fun onSkip(delta: Int) {
        val src = source ?: return
        val current = _state.value.current ?: return
        val target = src.offset(current, delta)
        if (engaged()) {
            restartAt(target, PlaybackStatus.BUFFERING)
        } else {
            publish { it.copy(current = target) }
        }
    }

    /** §3.4 hot-switch protocol; a failed load falls back to the previous engine, keeping the position either way. */
    private suspend fun onSwitchEngine(target: EngineKind) {
        val previous = kind
        if (!engaged()) {
            kind = target
            profile = null
            publish { it.copy(engine = target) }
            saveEngineChoice(target)
            return
        }
        if (target == previous) return
        val ref = _state.value.current ?: return
        restartAt(ref, PlaybackStatus.PREPARING) {
            val error = prepareEngine(target, reportFailure = false)
            when {
                error == null -> true
                previous != null && prepareEngine(previous, reportFailure = false) == null -> {
                    publish { it.copy(error = error) } // keeps playing on the previous engine; the UI says why
                    true
                }
                else -> {
                    fail(PlaybackError.MODEL_LOAD_FAILED)
                    false
                }
            }
        }
        kind?.let { saveEngineChoice(it) }
    }

    private suspend fun onSetSpeed(value: Float) {
        speed = value
        params = params?.copy(speed = value)
        val current = _state.value.current
        if (engaged() && current != null) restartAt(current, PlaybackStatus.BUFFERING)
    }

    private suspend fun onStop() {
        playWhenReady = false
        halt()
        publish { it.copy(status = PlaybackStatus.IDLE, bufferedMs = 0) }
        positions.flush()
    }

    private fun onAudible(msg: Msg.Audible) {
        if (msg.epoch != epoch.get()) return // a segment of a superseded run
        val bookId = _state.value.bookId ?: return
        publish {
            it.copy(
                current = msg.ref,
                status = if (playWhenReady) PlaybackStatus.PLAYING else it.status,
                bufferedMs = sink.bufferedMs,
            )
        }
        positions.save(ReadingPosition(bookId, msg.ref.chapterIndex, msg.charStart, PositionSource.TTS, clock()))
    }

    private suspend fun onDrained(drainedEpoch: Int) {
        if (drainedEpoch != epoch.get() || !playWhenReady) return
        if (producerFinished) finish() else publish { it.copy(status = PlaybackStatus.BUFFERING, bufferedMs = 0) }
    }

    private suspend fun onProducer(event: ProducerEvent) {
        if (event.epoch != epoch.get()) return
        when (event) {
            is ProducerEvent.Finished -> {
                producerFinished = true
                // The sink may have drained before the producer noticed the book had ended.
                if (_state.value.status == PlaybackStatus.BUFFERING && sink.bufferedMs == 0L) finish()
            }
            is ProducerEvent.Failed -> {
                Log.e(TAG, "synthesis failed", event.cause)
                fail(event.error)
            }
        }
    }

    /**
     * The one restart path (§3.3). [prepare] runs between the flush and the new producer, for an engine (re)load;
     * it returns false after reporting its own failure. While paused, the restart keeps the state PAUSED.
     */
    private suspend fun restartAt(ref: SegmentRef, status: PlaybackStatus, prepare: (suspend () -> Boolean)? = null) {
        val runEpoch = epoch.incrementAndGet()
        publish { it.copy(status = if (playWhenReady) status else PlaybackStatus.PAUSED, current = ref, error = null) }
        producer?.cancelAndJoin()
        producer = null
        sink.pauseAndFlush(runEpoch)
        producerFinished = false
        if (prepare != null && !prepare()) return
        val run = SynthesisPipeline.Run(
            epoch = runEpoch,
            from = ref,
            source = source ?: return,
            profile = profile ?: return fail(PlaybackError.NO_MODEL),
            params = params ?: return fail(PlaybackError.NO_MODEL),
            sampleRate = sampleRate,
        )
        producer = pipeline.start(scope, run, isCurrent = { it == epoch.get() }) { inbox.trySend(Msg.Producer(it)) }
        if (playWhenReady) sink.play()
    }

    /** Resolves and loads the engine for [target]; returns the error instead of throwing. */
    private suspend fun prepareEngine(target: EngineKind, reportFailure: Boolean = true): PlaybackError? {
        val book = source?.book ?: return PlaybackError.NO_MODEL
        val s = settings()
        val error = run {
            val p = ProfileResolver.profile(target, book.language, s, installedModels()) ?: return@run PlaybackError.NO_MODEL
            val engine = try {
                host.acquire(p)
            } catch (e: EngineLoadException) {
                Log.w(TAG, "cannot load ${p.modelId}: ${e.message}")
                return@run e.error
            }
            kind = target
            profile = p
            params = ProfileResolver.params(target, book.language, s, speed ?: s.speed)
            sampleRate = engine.sampleRate
            sink.reconfigure(engine.sampleRate)
            sink.setPauseScale(s.pauseScale)
            publish { it.copy(engine = target) }
            null
        }
        if (error != null && reportFailure) fail(error)
        return error
    }

    /** Ends the current run: no producer, nothing queued. */
    private suspend fun halt() {
        val e = epoch.incrementAndGet()
        producer?.cancelAndJoin()
        producer = null
        sink.pauseAndFlush(e)
    }

    private suspend fun finish() {
        playWhenReady = false
        halt()
        publish { it.copy(status = PlaybackStatus.ENDED, bufferedMs = 0) }
        positions.flush()
    }

    private suspend fun fail(error: PlaybackError) {
        playWhenReady = false
        halt()
        publish { it.copy(status = PlaybackStatus.ERROR, error = error, bufferedMs = 0) }
        positions.flush()
    }

    /** PREPARING, PLAYING, BUFFERING or PAUSED: a run exists that a skip or switch must restart. */
    private fun engaged(): Boolean = _state.value.status in ACTIVE || _state.value.status == PlaybackStatus.PAUSED

    private inline fun publish(transform: (PlaybackState) -> PlaybackState) = _state.update(transform)

    companion object {
        private const val TAG = "PlaybackEngine"

        /** The statuses that hold the foreground service and the wake lock (§3.3). */
        val ACTIVE: Set<PlaybackStatus> = setOf(PlaybackStatus.PREPARING, PlaybackStatus.PLAYING, PlaybackStatus.BUFFERING)
    }
}
