package app.dinle.ui.reader.paging

import org.junit.Assert.assertEquals
import org.junit.Test

class TapZonesTest {
    private val width = 400f

    @Test
    fun leftQuarterTurnsBack() {
        assertEquals(TapZone.PREVIOUS_PAGE, tapZone(0f, width))
        assertEquals(TapZone.PREVIOUS_PAGE, tapZone(99.9f, width))
    }

    @Test
    fun middleHalfTogglesChromeBoundariesIncluded() {
        assertEquals(TapZone.TOGGLE_CHROME, tapZone(100f, width)) // exactly 25 %
        assertEquals(TapZone.TOGGLE_CHROME, tapZone(200f, width))
        assertEquals(TapZone.TOGGLE_CHROME, tapZone(300f, width)) // exactly 75 %
    }

    @Test
    fun rightQuarterTurnsForward() {
        assertEquals(TapZone.NEXT_PAGE, tapZone(300.1f, width))
        assertEquals(TapZone.NEXT_PAGE, tapZone(400f, width))
    }

    @Test
    fun degenerateInputNeverTurnsAPage() {
        assertEquals(TapZone.TOGGLE_CHROME, tapZone(10f, 0f))
        assertEquals(TapZone.TOGGLE_CHROME, tapZone(Float.NaN, width))
    }
}
