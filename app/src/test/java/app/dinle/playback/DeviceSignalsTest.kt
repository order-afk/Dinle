package app.dinle.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Device bug: `dumpsys battery unplug` at 15 % left EXTRA_STATUS at CHARGING/FULL, so "Save battery" never applied. */
class DeviceSignalsTest {
    @Test
    fun onlyAPlugSourceMeansExternalPower() {
        assertFalse("unplugged (EXTRA_PLUGGED 0), whatever EXTRA_STATUS says", DeviceSignals.onPower(0))
        assertFalse("extra missing", DeviceSignals.onPower(-1))
        assertTrue(DeviceSignals.onPower(1)) // BATTERY_PLUGGED_AC
        assertTrue(DeviceSignals.onPower(2)) // USB
        assertTrue(DeviceSignals.onPower(4)) // WIRELESS
        assertTrue(DeviceSignals.onPower(8)) // DOCK
    }

    @Test
    fun percentOfTheScale() {
        assertEquals(15, DeviceSignals.percent(15, 100))
        assertEquals(50, DeviceSignals.percent(128, 256))
        assertNull(DeviceSignals.percent(-1, 100))
        assertNull(DeviceSignals.percent(15, 0))
    }
}
