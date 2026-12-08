package app.dinle.playback

import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.EngineProfile
import app.dinle.core.tts.SynthesisParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * §3.5: turns device signals and measured RTF into a [Level]. Pure logic (no android.*), so the whole table and
 * the hysteresis are unit-tested with fake signals; [DeviceSignals] feeds it on a phone.
 *
 * The producer reads [evaluate] between segments, so a change never lands mid-sentence. Worse levels apply at
 * once; a better level is reached one step at a time, each after [RECOVERY_MS] with the trigger below the current
 * level. The governor never picks an engine: an Auto-Eco switch is the actor's, and nothing switches back.
 */
class ResourceGovernor(
    private val clock: () -> Long,
    /** `PowerManager.getThermalHeadroom(10)` on API 30+, else null. Polled at most every [HEADROOM_POLL_MS]. */
    private val headroom: () -> Float? = { null },
) {
    enum class Level { NORMAL, LIGHT, HOT }

    /** PowerManager thermal status, folded to what the table distinguishes. */
    enum class Thermal { NONE, LIGHT, MODERATE, SEVERE }

    data class Signals(
        val thermal: Thermal = Thermal.NONE,
        val powerSave: Boolean = false,
        val batteryPercent: Int = 100,
        val charging: Boolean = false,
    )

    private val _level = MutableStateFlow(Level.NORMAL)

    /** The level the producer last applied or will apply at the next segment. */
    val level: StateFlow<Level> = _level.asStateFlow()

    private var signals = Signals()
    private var lastHeadroom: Float? = null
    private var headroomPolledAt = Long.MIN_VALUE
    private var rtfLevel = Level.NORMAL
    private var slowSegments = 0
    private val window = ArrayDeque<Pair<Long, Long>>() // (synthMs, audioMs) of counted QUALITY segments
    private var lowerSince: Long? = null

    @Synchronized
    fun onSignals(value: Signals) {
        signals = value
        update()
    }

    /**
     * One synthesized segment: [synthMs] of synthesis for [audioMs] of audio. RTF triggers count only for QUALITY:
     * ECO has nothing cheaper to fall back to, and its RTF must not keep a later manual QUALITY choice degraded.
     *
     * The LIGHT rule reads the §3.5 rolling RTF (last [RTF_WINDOW] segments, weighted by audio length), not one
     * segment. Segments under [MIN_RTF_AUDIO_MS] are left out: a cue such as "HAMLET." costs Supertonic's fixed
     * per-call work (encoders, every flow step, vocoder) for half a second of audio, so its RTF reads high on a
     * cool, idle phone and says nothing about whether the producer keeps up.
     */
    @Synchronized
    fun onSegment(kind: EngineKind, synthMs: Long, audioMs: Long, bufferedMs: Long, lowWaterMs: Long) {
        if (kind != EngineKind.QUALITY) {
            window.clear()
            slowSegments = 0
            rtfLevel = Level.NORMAL
        } else if (audioMs >= MIN_RTF_AUDIO_MS) {
            window.addLast(synthMs to audioMs)
            if (window.size > RTF_WINDOW) window.removeFirst()
            slowSegments = if (synthMs.toDouble() / audioMs > HOT_RTF) slowSegments + 1 else 0
            val rolling = rollingRtf()
            rtfLevel = when {
                slowSegments >= HOT_SEGMENTS -> Level.HOT
                rolling != null && rolling > LIGHT_RTF && bufferedMs < lowWaterMs -> Level.LIGHT
                else -> Level.NORMAL
            }
        }
        update()
    }

    /** Audio-weighted RTF of the last [RTF_WINDOW] counted QUALITY segments; null until [MIN_RTF_SAMPLES]. */
    @Synchronized
    fun rollingRtf(): Double? {
        if (window.size < MIN_RTF_SAMPLES) return null
        return window.sumOf { it.first }.toDouble() / window.sumOf { it.second }
    }

    /** What the next [evaluate] is based on, for logcat when the level changes (device diagnosis). */
    @Synchronized
    fun describe(): String =
        "level=${_level.value} signals=$signals headroom=$lastHeadroom " +
            "rtf=${rollingRtf()?.let { String.format(Locale.ROOT, "%.2f", it) }} (n=${window.size}) " +
            "rtfLevel=$rtfLevel slow=$slowSegments"

    /** Re-reads the time-based parts (headroom, hysteresis) and returns the level to use for the next segment. */
    @Synchronized
    fun evaluate(): Level {
        update()
        return _level.value
    }

    /** The trigger level as of now, before hysteresis. */
    @Synchronized
    fun trigger(): Level {
        pollHeadroom()
        val s = signals
        val fromSignals = when {
            s.thermal == Thermal.SEVERE -> Level.HOT
            s.thermal == Thermal.MODERATE -> Level.LIGHT
            (lastHeadroom ?: 0f) >= LIGHT_HEADROOM -> Level.LIGHT
            s.powerSave -> Level.LIGHT
            s.batteryPercent < LOW_BATTERY_PERCENT && !s.charging -> Level.LIGHT
            else -> Level.NORMAL
        }
        return maxOf(fromSignals, rtfLevel)
    }

    private fun update() {
        val now = clock()
        val trigger = trigger()
        val current = _level.value
        when {
            trigger > current -> {
                _level.value = trigger
                lowerSince = null
            }
            trigger == current -> lowerSince = null
            else -> {
                val since = lowerSince ?: now.also { lowerSince = it }
                if (now - since >= RECOVERY_MS) {
                    _level.value = Level.entries[current.ordinal - 1]
                    // A further step up needs its own 120 s.
                    lowerSince = if (trigger < _level.value) now else null
                }
            }
        }
    }

    private fun pollHeadroom() {
        val now = clock()
        if (headroomPolledAt != Long.MIN_VALUE && now - headroomPolledAt < HEADROOM_POLL_MS) return
        headroomPolledAt = now
        // The platform returns NaN when polled too often or when it has no forecast.
        lastHeadroom = headroom()?.takeUnless { it.isNaN() }
    }

    companion object {
        const val RECOVERY_MS: Long = 120_000
        const val HEADROOM_POLL_MS: Long = 10_000
        const val LIGHT_HEADROOM: Float = 0.85f
        const val LIGHT_RTF: Double = 0.6
        const val HOT_RTF: Double = 0.9
        const val HOT_SEGMENTS: Int = 5

        /** §3.5 "rolling mean over the last 10 segments". */
        const val RTF_WINDOW: Int = 10

        /** Fewer counted segments than this are too few to call the producer slow. */
        const val MIN_RTF_SAMPLES: Int = 3

        /** Shorter audio is dominated by fixed per-call cost; it plays, but its RTF is not counted. */
        const val MIN_RTF_AUDIO_MS: Long = 1_500
        const val LOW_BATTERY_PERCENT: Int = 20

        /** §3.5 LIGHT for QUALITY: fewer flow steps and one thread (one reload). */
        const val LIGHT_STEPS: Int = 3
        const val LIGHT_THREADS: Int = 1

        /** QUALITY above NORMAL runs lighter; ECO has no lighter setting. */
        fun isDegraded(kind: EngineKind, level: Level): Boolean = kind == EngineKind.QUALITY && level != Level.NORMAL

        fun profileFor(profile: EngineProfile, level: Level): EngineProfile =
            if (isDegraded(profile.kind, level)) profile.copy(numThreads = LIGHT_THREADS) else profile

        fun paramsFor(kind: EngineKind, params: SynthesisParams, level: Level): SynthesisParams =
            if (isDegraded(kind, level)) params.copy(numSteps = LIGHT_STEPS) else params
    }
}
