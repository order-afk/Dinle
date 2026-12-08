package app.dinle.playback

import app.dinle.core.tts.EngineKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunwayMonitorTest {
    private val monitor = RunwayMonitor().also { it.startRun() }
    private val low = Watermarks.forKind(EngineKind.QUALITY).lowMs

    private fun add(synthMs: Long, audioMs: Long, gapMs: Long = 180, buffered: Long = 0, steps: Int = 5, first: Boolean = false) =
        monitor.add(ResourceGovernor.Sample(EngineKind.QUALITY, steps, synthMs, audioMs + gapMs, buffered, first), low)

    /** Three samples of 4 s added buffer (3 820 ms audio + 180 ms gap) at effective RTF [r]. */
    private fun atRtf(r: Double, buffered: Long) = repeat(3) { add((4_000 * r).toLong(), 3_820, buffered = buffered) }

    @Test
    fun effectiveRtfCountsTheGap() { // M1: "HAMLET." 480 ms synthesis, 500 ms audio, 450 ms block gap
        repeat(3) { add(480, 500, gapMs = 450) }
        assertEquals(480.0 / 950.0, monitor.effectiveRtf()!!, 1e-9)
        assertEquals(0.505, monitor.effectiveRtf()!!, 0.001)
    }

    @Test
    fun nullUntilThreeSamples() { // M2
        repeat(RunwayMonitor.MIN_SAMPLES - 1) { add(1_000, 3_820) }
        assertNull(monitor.effectiveRtf())
        add(1_000, 3_820)
        assertEquals(0.25, monitor.effectiveRtf()!!, 1e-9)
    }

    @Test
    fun windowKeepsTheLastTen() { // M3
        repeat(10) { add(4_000, 3_820) }
        repeat(10) { add(1_000, 3_820) }
        assertEquals(RunwayMonitor.WINDOW, monitor.samples())
        assertEquals(0.25, monitor.effectiveRtf()!!, 1e-9)
    }

    @Test
    fun timeToEmptyTable() { // M4
        fun tte(r: Double, buffered: Long): Long? {
            monitor.startRun()
            atRtf(r, buffered)
            return monitor.timeToEmptyMs()
        }
        assertNull(tte(0.9, 10_000))
        assertNull(tte(1.0, 10_000))
        assertEquals(90_000L, tte(1.25, 18_000))
        assertEquals(90_000L, tte(2.0, 45_000))
    }

    @Test
    fun primedByLowWaterOrByTwentySecondsOfSynthesis() { // M5
        add(500, 3_820, buffered = low - 1)
        assertFalse(monitor.primed())
        add(500, 3_820, buffered = low)
        assertTrue(monitor.primed())

        monitor.startRun()
        repeat(3) { add(5_000, 3_820, buffered = 1_000) }
        assertFalse(monitor.primed()) // 15 s of synthesis
        add(5_000, 3_820, buffered = 1_000)
        assertTrue(monitor.primed()) // 20 s
    }

    @Test
    fun neverAtRiskBeforePriming() { // M6: empty buffer, R 3.0, Σ synth 6 s
        repeat(5) { add(1_200, 220, buffered = 0) }
        assertEquals(3.0, monitor.effectiveRtf()!!, 1e-9)
        assertFalse(monitor.primed())
        assertFalse(monitor.atRisk())
    }

    @Test
    fun floorAfterPriming() { // M7
        add(500, 3_820, buffered = low)
        add(500, 3_820, buffered = RunwayMonitor.FLOOR_MS)
        assertNull(monitor.effectiveRtf())
        assertFalse(monitor.atRisk())
        add(500, 3_820, buffered = RunwayMonitor.FLOOR_MS - 1)
        assertTrue(monitor.atRisk())
    }

    @Test
    fun riskFollowsTheHorizon() {
        add(500, 3_820, buffered = low) // primes
        monitor.startRun()
        repeat(5) { add(5_000, 3_820, buffered = 30_000) } // Σ 25 s primes; R 1.25
        assertFalse(monitor.atRisk())
        add(5_000, 3_820, buffered = 18_000) // TTE exactly 90 s: not yet
        assertFalse(monitor.atRisk())
        add(5_000, 3_820, buffered = 17_999)
        assertTrue(monitor.atRisk())
    }

    @Test
    fun aNewStepCountClearsTheWindow() { // M8
        repeat(5) { add(1_000, 3_820, steps = 5) }
        add(1_000, 3_820, steps = 4)
        assertEquals(1, monitor.samples())
        assertEquals(4, monitor.steps())
        assertNull(monitor.effectiveRtf())
    }

    @Test
    fun startRunClearsWindowAndPriming() { // M9
        repeat(5) { add(1_000, 3_820, buffered = low) }
        assertTrue(monitor.primed())
        monitor.startRun()
        assertEquals(0, monitor.samples())
        assertFalse(monitor.primed())
        assertNull(monitor.steps())
        assertEquals(0L, monitor.lastBufferedMs())
    }

    @Test
    fun firstOfRunPrimesButIsNotTimed() { // M10
        add(RunwayMonitor.PRIME_SYNTH_MS, 3_820, buffered = 0, first = true)
        assertTrue(monitor.primed())
        assertEquals(0, monitor.samples())
        assertEquals(5, monitor.steps())
    }
}
