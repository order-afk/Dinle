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
        governor.onSegment(EngineKind.QUALITY, rtf = 0.7, bufferedMs = 5_000, lowWaterMs = 20_000)
        assertEquals(Level.LIGHT, level())
    }

    @Test
    fun slowQualityWithAFullBufferStaysNormal() {
        governor.onSegment(EngineKind.QUALITY, rtf = 0.7, bufferedMs = 30_000, lowWaterMs = 20_000)
        assertEquals(Level.NORMAL, level())
    }

    @Test
    fun severeThermalIsHot() {
        governor.onSignals(Signals(thermal = Thermal.SEVERE))
        assertEquals(Level.HOT, level())
    }

    @Test
    fun fiveConsecutiveVerySlowSegmentsAreHot() {
        repeat(4) { governor.onSegment(EngineKind.QUALITY, rtf = 0.95, bufferedMs = 30_000, lowWaterMs = 20_000) }
        assertEquals(Level.NORMAL, level())
        governor.onSegment(EngineKind.QUALITY, rtf = 0.95, bufferedMs = 30_000, lowWaterMs = 20_000)
        assertEquals(Level.HOT, level())
    }

    @Test
    fun aFastSegmentResetsTheSlowCount() {
        repeat(4) { governor.onSegment(EngineKind.QUALITY, rtf = 0.95, bufferedMs = 30_000, lowWaterMs = 20_000) }
        governor.onSegment(EngineKind.QUALITY, rtf = 0.3, bufferedMs = 30_000, lowWaterMs = 20_000)
        governor.onSegment(EngineKind.QUALITY, rtf = 0.95, bufferedMs = 30_000, lowWaterMs = 20_000)
        assertEquals(Level.NORMAL, level())
    }

    @Test
    fun ecoRtfNeverRaisesTheLevel() {
        repeat(10) { governor.onSegment(EngineKind.ECO, rtf = 1.5, bufferedMs = 0, lowWaterMs = 8_000) }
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
}
