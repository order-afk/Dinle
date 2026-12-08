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

    /** From the next segment on, the run synthesizes at governor [level] (§3.5); sent when it changes. */
    data class Applied(override val epoch: Int, val level: ResourceGovernor.Level) : ProducerEvent

    /** An end-of-chapter sleep timer stopped the run before the next chapter. */
    data class SleepLimit(override val epoch: Int) : ProducerEvent
}

/**
 * The producer (§3.3): synthesizes segments ahead of the sink until [Watermarks.highMs] is buffered, then sleeps
 * until the buffer falls below [Watermarks.lowMs]. Bursts let the CPU idle (and cool) between them.
 * Inference itself runs on the tts-synth thread inside [EngineHost.synthesize]; this loop only orchestrates.
 *
 * Phase 5: before each segment it reads the [governor] level (so quality changes only between sentences) and
 * looks in [ring] for PCM already made with the same settings; [stopsBefore] is the end-of-chapter sleep timer.
 */
class SynthesisPipeline(
    private val host: EngineHost,
    private val sink: AudioSink,
    private val clock: () -> Long,
    private val governor: ResourceGovernor,
    private val ring: PlayedRing,
    private val stopsBefore: (SegmentRef) -> Boolean = { false },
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
        val kind = run.profile.kind
        val marks = Watermarks.forKind(kind)
        var applied: ResourceGovernor.Level? = null
        var loaded: EngineProfile? = null
        var ref: SegmentRef? = run.from
        while (ref != null) {
            if (sink.bufferedMs >= marks.highMs) {
                while (sink.bufferedMs >= marks.lowMs) delay(WATERMARK_POLL_MS)
            }
            if (stopsBefore(ref)) {
                if (isCurrent(run.epoch)) onEvent(ProducerEvent.SleepLimit(run.epoch))
                return
            }
            // §3.5: the level is read here, between segments, so a change never lands mid-sentence.
            val level = governor.evaluate()
            if (level != applied) {
                applied = level
                onEvent(ProducerEvent.Applied(run.epoch, level))
            }
            // LIGHT changes numThreads: EngineHost.synthesize reloads the engine for the new profile (one reload).
            val profile = ResourceGovernor.profileFor(run.profile, level)
            val params = ResourceGovernor.paramsFor(kind, run.params, level)
            val key = PcmKey(profile, params)
            val item = run.source.item(ref) ?: break
            val text = item.segment.speakText
            val pcm = if (text.isBlank()) {
                ShortArray(0) // nothing to say (a lone symbol): keep the highlight step and the gap
            } else {
                ring.take(ref, key) ?: run {
                    // Load (or reload, after a governor step changed numThreads) before the clock starts: a
                    // multi-second load timed as synthesis made one segment look slow and re-tripped LIGHT.
                    if (profile != loaded) {
                        host.acquire(profile)
                        loaded = profile
                    }
                    val started = clock()
                    // The native generate polls this between steps; a restart makes it return null within one step.
                    val out = host.synthesize(profile, text, params) { !isCurrent(run.epoch) } ?: return
                    val synthMs = clock() - started
                    val audioMs = out.size * 1000L / run.sampleRate
                    if (recordRtf(synthMs, audioMs) != null) {
                        governor.onSegment(kind, synthMs, audioMs, sink.bufferedMs, marks.lowMs)
                    }
                    out
                }
            }
            // A late result of a superseded run must never reach the sink (it also drops stale epochs itself).
            if (!isCurrent(run.epoch)) return
            ring.put(ref, key, pcm)
            sink.enqueue(PcmChunk(run.epoch, ref, item.segment.start, pcm, item.endsBlock, item.isHeading))
            ref = run.source.next(ref)
        }
        if (isCurrent(run.epoch)) onEvent(ProducerEvent.Finished(run.epoch))
    }

    /** Updates the rolling mean and returns this segment's RTF (null for an empty result). */
    private fun recordRtf(synthMs: Long, audioMs: Long): Double? {
        if (audioMs <= 0) return null
        val rtf = synthMs.toDouble() / audioMs
        meanRtf = if (meanRtf == 0.0) rtf else meanRtf * (1 - RTF_WEIGHT) + rtf * RTF_WEIGHT
        return rtf
    }

    companion object {
        const val WATERMARK_POLL_MS: Long = 250
        private const val RTF_WEIGHT = 0.2
    }
}
