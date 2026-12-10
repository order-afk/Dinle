package app.dinle.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

/** v1.4.0 polish: the cover page's picture is kept at most 1600 px on its longest edge, never upscaled. */
class CoverDecoderTest {
    @Test fun theLimitIs1600px() {
        assertEquals(1600, CoverDecoder.MAX_EDGE_PX)
    }

    @Test fun largePicturesShrinkKeepingTheirShape() {
        assertEquals(1066 to 1600, CoverDecoder.fittedSize(2000, 3000, 1600))
        assertEquals(1600 to 900, CoverDecoder.fittedSize(3200, 1800, 1600))
    }

    @Test fun smallPicturesStayAsTheyAre() {
        assertEquals(400 to 600, CoverDecoder.fittedSize(400, 600, 1600))
        assertEquals(1600 to 1600, CoverDecoder.fittedSize(1600, 1600, 1600))
    }

    @Test fun extremeShapesKeepAtLeastOnePixel() {
        assertEquals(1600 to 1, CoverDecoder.fittedSize(100_000, 10, 1600))
        assertEquals(0 to 0, CoverDecoder.fittedSize(0, 0, 1600))
    }
}
