package app.dinle.playback

import app.dinle.core.model.BookLanguage
import app.dinle.core.tts.EngineKind
import app.dinle.core.tts.EngineProfile
import app.dinle.core.tts.SynthesisParams
import app.dinle.playback.ResourceGovernor.Level
import app.dinle.playback.ResourceGovernor.Signals
import app.dinle.playback.ResourceGovernor.Thermal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every row of the §3.5 table, plus the 120 s one-step-at-a-time recovery. */
class ResourceGovernorTest {
    private var now = 0L
    private var headroom: Float? = null
    private val governor = ResourceGovernor(clock = { now }, headroom = { headroom })

    private fun level(): Level = governor.evaluate()

    @Test
    fun normalWhenCoolPluggedAndFull() {
        governor.onSignals(Signals(thermal = Thermal.LIGHT, batteryPercent = 80))
        assertEquals(Level.NORMAL, level())
        governor.onSignals(Signals(batteryPercent = 10, charging = true)) // low but charging
        assertEquals(Level.NORMAL, level())
    }

    @Test
    fun moderateThermalIsLight() {
        governor.onSignals(Signals(thermal = Thermal.MODERATE))
        assertEquals(Level.LIGHT, level())
    }

    @Test
    fun highThermalHeadroomIsLight() {
        headroom = 0.86f
        assertEquals(Level.LIGHT, level())
    }

    @Test
    fun nanHeadroomIsIgnored() {
        headroom = Float.NaN
        assertEquals(Level.NORMAL, level())
    }

    @Test
    fun headroomIsPolledAtMostEvery10Seconds() {
        var polls = 0
        val g = ResourceGovernor(clock = { now }, headroom = { polls++; 0.1f })
        g.evaluate()
        now += 5_000
        g.evaluate()
        assertEquals(1, polls)
        now += 5_000
        g.evaluate()
        assertEquals(2, polls)
    }

    @Test
    fun powerSaveIsLight() {
        governor.onSignals(Signals(powerSave = true))
        assertEquals(Level.LIGHT, level())
    }

    @Test
    fun lowBatteryNotChargingIsLight() {
        governor.onSignals(Signals(batteryPercent = 19, charging = false))
        assertEquals(Level.LIGHT, level())
    }

    @Test
    fun slowQualityWhileTheBufferIsLowIsLight() {
        repeat(ResourceGovernor.MIN_RTF_SAMPLES - 1) {
            governor.onSegment(EngineKind.QUALITY, synthMs = 2_800, audioMs = 4_000, bufferedMs = 5_000, lowWaterMs = 20_000)
        }
        assertEquals(Level.NORMAL, level()) // too few segments to call the producer slow
        governor.onSegment(EngineKind.QUALITY, synthMs = 2_800, audioMs = 4_000, bufferedMs = 5_000, lowWaterMs = 20_000)
        assertEquals(Level.LIGHT, level())
    }

    @Test
    fun slowQualityWithAFullBufferStaysNormal() {
        repeat(ResourceGovernor.RTF_WINDOW - 1) {
            governor.onSegment(EngineKind.QUALITY, synthMs = 2_800, audioMs = 4_000, bufferedMs = 30_000, lowWaterMs = 20_000)
        }
        governor.onSegment(EngineKind.QUALITY, synthMs = 2_800, audioMs = 4_000, bufferedMs = 30_000, lowWaterMs = 20_000)
        assertEquals(Level.NORMAL, level())
    }

    @Test
    fun severeThermalIsHot() {
        governor.onSignals(Signals(thermal = Thermal.SEVERE))
        assertEquals(Level.HOT, level())
    }

    @Test
    fun fiveConsecutiveVerySlowSegmentsAreHot() {
        repeat(4) { governor.onSegment(EngineKind.QUALITY, synthMs = 3_800, audioMs = 4_000, bufferedMs = 30_000, lowWaterMs = 20_000) }
        assertEquals(Level.NORMAL, level())
        governor.onSegment(EngineKind.QUALITY, synthMs = 3_800, audioMs = 4_000, bufferedMs = 30_000, lowWaterMs = 20_000)
        assertEquals(Level.HOT, level())
    }

    @Test
    fun aFastSegmentResetsTheSlowCount() {
        repeat(4) { governor.onSegment(EngineKind.QUALITY, synthMs = 3_800, audioMs = 4_000, bufferedMs = 30_000, lowWaterMs = 20_000) }
        governor.onSegment(EngineKind.QUALITY, synthMs = 1_200, audioMs = 4_000, bufferedMs = 30_000, lowWaterMs = 20_000)
        governor.onSegment(EngineKind.QUALITY, synthMs = 3_800, audioMs = 4_000, bufferedMs = 30_000, lowWaterMs = 20_000)
        assertEquals(Level.NORMAL, level())
    }

    @Test
    fun ecoRtfNeverRaisesTheLevel() {
        repeat(10) { governor.onSegment(EngineKind.ECO, synthMs = 6_000, audioMs = 4_000, bufferedMs = 0, lowWaterMs = 8_000) }
        assertEquals(Level.NORMAL, level())
    }

    @Test
    fun recoveryWaits120SecondsAndStepsOneLevelAtATime() {
        governor.onSignals(Signals(thermal = Thermal.SEVERE))
        assertEquals(Level.HOT, level())

        governor.onSignals(Signals()) // cooled down completely
        now += ResourceGovernor.RECOVERY_MS - 1
        assertEquals(Level.HOT, level())
        now += 1
        assertEquals(Level.LIGHT, level()) // one step only
        now += ResourceGovernor.RECOVERY_MS - 1
        assertEquals(Level.LIGHT, level())
        now += 1
        assertEquals(Level.NORMAL, level())
    }

    @Test
    fun aRelapseRestartsTheRecoveryClock() {
        governor.onSignals(Signals(thermal = Thermal.MODERATE))
        assertEquals(Level.LIGHT, level())
        governor.onSignals(Signals())
        now += 100_000
        governor.onSignals(Signals(thermal = Thermal.MODERATE)) // back at the current level
        governor.onSignals(Signals())
        now += 100_000
        assertEquals(Level.LIGHT, level())
        now += 20_000
        assertEquals(Level.NORMAL, level())
    }

    @Test
    fun worseLevelsApplyImmediately() {
        governor.onSignals(Signals(powerSave = true))
        assertEquals(Level.LIGHT, level())
        governor.onSignals(Signals(powerSave = true, thermal = Thermal.SEVERE))
        assertEquals(Level.HOT, level())
    }

    @Test
    fun lightAndHotLowerQualityButLeaveEcoAlone() {
        val q = EngineProfile(EngineKind.QUALITY, "q", numThreads = 2)
        val e = EngineProfile(EngineKind.ECO, "e", numThreads = 1)
        val p = SynthesisParams(BookLanguage.EN)
        assertEquals(1, ResourceGovernor.profileFor(q, Level.LIGHT).numThreads)
        assertEquals(3, ResourceGovernor.paramsFor(EngineKind.QUALITY, p, Level.HOT).numSteps)
        assertEquals(q, ResourceGovernor.profileFor(q, Level.NORMAL))
        assertEquals(e, ResourceGovernor.profileFor(e, Level.HOT))
        assertEquals(p, ResourceGovernor.paramsFor(EngineKind.ECO, p, Level.LIGHT))
        assertTrue(ResourceGovernor.isDegraded(EngineKind.QUALITY, Level.LIGHT))
        assertFalse(ResourceGovernor.isDegraded(EngineKind.ECO, Level.HOT))
    }

    // ---- Short segments and the cool-device false positive (device: Thermal Status 0, Hamlet stuck on "Quality ↓") ----

    private fun segment(synthMs: Long, audioMs: Long, bufferedMs: Long = 0) =
        governor.onSegment(EngineKind.QUALITY, synthMs, audioMs, bufferedMs, lowWaterMs = 20_000)

    @Test
    fun shortCuesWithHighRtfDoNotDegradeACoolPhone() {
        governor.onSignals(Signals(batteryPercent = 80))
        // A play: "HAMLET." / "Who's there?" — fixed per-call cost on ~0.5 s of audio, with an empty buffer at start.
        repeat(50) {
            segment(synthMs = 480, audioMs = 500)
            assertEquals(Level.NORMAL, level())
        }
        assertNull(governor.rollingRtf())
    }

    @Test
    fun shortCuesDoNotDiluteTheRollingRtf() {
        repeat(3) { segment(synthMs = 2_800, audioMs = 4_000) } // 0.7 with a low buffer
        assertEquals(Level.LIGHT, level())
        repeat(20) { segment(synthMs = 50, audioMs = 600) } // very fast cues are not counted either
        assertEquals(0.7, governor.rollingRtf()!!, 1e-9)
    }

    @Test
    fun rollingRtfIsWeightedByAudioLength() {
        segment(synthMs = 1_800, audioMs = 2_000) // 0.9, short-ish
        segment(synthMs = 3_000, audioMs = 10_000) // 0.3
        segment(synthMs = 3_000, audioMs = 10_000) // 0.3
        // (1.8 + 3 + 3) / (2 + 10 + 10) = 0.3545…, not the plain mean 0.5.
        assertEquals(7_800.0 / 22_000.0, governor.rollingRtf()!!, 1e-9)
        assertEquals(Level.NORMAL, level())
    }

    @Test
    fun oneSlowSentenceAmongFastOnesStaysNormal() {
        repeat(5) { segment(synthMs = 1_200, audioMs = 4_000) } // 0.3
        segment(synthMs = 3_600, audioMs = 4_000) // 0.9 once, buffer empty
        assertEquals(Level.NORMAL, level())
    }

    @Test
    fun theRollingWindowKeepsTheLast10Segments() {
        repeat(10) { segment(synthMs = 4_000, audioMs = 4_000, bufferedMs = 30_000) } // 1.0
        repeat(10) { segment(synthMs = 1_000, audioMs = 4_000, bufferedMs = 30_000) } // 0.25
        assertEquals(0.25, governor.rollingRtf()!!, 1e-9)
    }

    @Test
    fun shortCuesNeitherCountNorResetTheHotRun() {
        repeat(4) { segment(synthMs = 3_800, audioMs = 4_000, bufferedMs = 30_000) }
        segment(synthMs = 100, audioMs = 500, bufferedMs = 30_000) // a fast cue in between
        segment(synthMs = 3_800, audioMs = 4_000, bufferedMs = 30_000)
        assertEquals(Level.HOT, level())
    }

    @Test
    fun coolDeviceProseStaysOnFullQualityForAnHour() {
        headroom = 0.4f
        governor.onSignals(Signals(thermal = Thermal.NONE, batteryPercent = 80))
        // Burst-then-idle: the buffer climbs 0→60 s, drains to 20 s, refills; prose at RTF 0.35 with the odd short line.
        var buffered = 0L
        repeat(1_000) { i ->
            val audio = if (i % 7 == 0) 700L else 4_000L
            segment(synthMs = (audio * 0.35).toLong(), audioMs = audio, bufferedMs = buffered)
            buffered = if (buffered >= 60_000) 19_000 else buffered + audio
            now += audio
            assertEquals("segment $i", Level.NORMAL, level())
        }
    }

    @Test
    fun rtfLightRecoversAfterFastSegmentsAnd120Seconds() {
        repeat(3) { segment(synthMs = 2_800, audioMs = 4_000) }
        assertEquals(Level.LIGHT, level())
        repeat(10) { segment(synthMs = 1_200, audioMs = 4_000) } // at LIGHT settings the producer keeps up
        now += ResourceGovernor.RECOVERY_MS - 1
        assertEquals(Level.LIGHT, level())
        now += 1
        assertEquals(Level.NORMAL, level())
    }

    @Test
    fun ecoSegmentsClearTheQualityWindow() {
        repeat(3) { segment(synthMs = 2_800, audioMs = 4_000) }
        governor.onSegment(EngineKind.ECO, synthMs = 400, audioMs = 4_000, bufferedMs = 0, lowWaterMs = 8_000)
        assertNull(governor.rollingRtf())
    }
}
