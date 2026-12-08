package app.dinle.playback

import app.dinle.core.model.SegmentRef
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.EngineProfile
import app.dinle.core.tts.PlaybackError
import app.dinle.core.tts.SynthesisParams
import app.dinle.tts.EngineLoadException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** §3.3 burst-then-idle bounds, in ms of buffered audio. */
data class Watermarks(val lowMs: Long, val highMs: Long) {
    companion object {
        fun forKind(kind: EngineKind): Watermarks = when (kind) {
            EngineKind.QUALITY -> Watermarks(lowMs = 20_000, highMs = 60_000)
            EngineKind.ECO -> Watermarks(lowMs = 8_000, highMs = 20_000)
        }
    }
}

/** What one producer run reports back to the actor. */
sealed interface ProducerEvent {
    val epoch: Int

    /** The book has no segment after the last one queued. */
    data class Finished(override val epoch: Int) : ProducerEvent

    data class Failed(override val epoch: Int, val error: PlaybackError, val cause: Throwable) : ProducerEvent
}

/**
 * The producer (§3.3): synthesizes segments ahead of the sink until [Watermarks.highMs] is buffered, then sleeps
 * until the buffer falls below [Watermarks.lowMs]. Bursts let the CPU idle (and cool) between them.
 * Inference itself runs on the tts-synth thread inside [EngineHost.synthesize]; this loop only orchestrates.
 */
class SynthesisPipeline(
    private val host: EngineHost,
    private val sink: AudioSink,
    private val clock: () -> Long,
) {
    /** One producer run's fixed inputs. A change to any of them goes through PlaybackEngine.restartAt. */
    data class Run(
        val epoch: Int,
        val from: SegmentRef,
        val source: SegmentSource,
        val profile: EngineProfile,
        val params: SynthesisParams,
        val sampleRate: Int,
    )

    /** Real-time factor of recent segments (synthesis time / audio time); Phase 5's governor reads it. */
    @Volatile
    var meanRtf: Double = 0.0
        private set

    fun start(scope: CoroutineScope, run: Run, isCurrent: (epoch: Int) -> Boolean, onEvent: (ProducerEvent) -> Unit): Job =
        scope.launch {
            try {
                produce(run, isCurrent, onEvent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: EngineLoadException) {
                onEvent(ProducerEvent.Failed(run.epoch, e.error, e))
            } catch (e: Exception) {
                onEvent(ProducerEvent.Failed(run.epoch, PlaybackError.SYNTHESIS_FAILED, e))
            }
        }

    private suspend fun produce(run: Run, isCurrent: (Int) -> Boolean, onEvent: (ProducerEvent) -> Unit) {
        val marks = Watermarks.forKind(run.profile.kind)
        var ref: SegmentRef? = run.from
        while (ref != null) {
            if (sink.bufferedMs >= marks.highMs) {
                while (sink.bufferedMs >= marks.lowMs) delay(WATERMARK_POLL_MS)
            }
            val item = run.source.item(ref) ?: break
            val text = item.segment.speakText
            val pcm = if (text.isBlank()) {
                ShortArray(0) // nothing to say (a lone symbol): keep the highlight step and the gap
            } else {
                val started = clock()
                // The native generate polls this between steps; a restart makes it return null within one step.
                val out = host.synthesize(run.profile, text, run.params) { !isCurrent(run.epoch) } ?: return
                recordRtf(clock() - started, out.size * 1000L / run.sampleRate)
                out
            }
            // A late result of a superseded run must never reach the sink (it also drops stale epochs itself).
            if (!isCurrent(run.epoch)) return
            sink.enqueue(PcmChunk(run.epoch, ref, item.segment.start, pcm, item.endsBlock, item.isHeading))
            ref = run.source.next(ref)
        }
        if (isCurrent(run.epoch)) onEvent(ProducerEvent.Finished(run.epoch))
    }

    private fun recordRtf(synthMs: Long, audioMs: Long) {
        if (audioMs <= 0) return
        val rtf = synthMs.toDouble() / audioMs
        meanRtf = if (meanRtf == 0.0) rtf else meanRtf * (1 - RTF_WEIGHT) + rtf * RTF_WEIGHT
    }

    companion object {
        const val WATERMARK_POLL_MS: Long = 250
        private const val RTF_WEIGHT = 0.2
    }
}
