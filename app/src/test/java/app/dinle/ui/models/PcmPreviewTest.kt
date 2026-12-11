package app.dinle.ui.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.5.0 spec §0: the preview no longer cuts the last syllable ("vardı." heard as "var"). */
class PcmPreviewTest {
    @Test
    fun theClipKeepsEverySampleAndGetsSilenceAfterIt() {
        val clip = ShortArray(44_100) { (it % 100).toShort() }
        val padded = PcmPreview.padTail(clip, 44_100)
        assertEquals(44_100 + 44_100 * PcmPreview.TAIL_PAD_MS.toInt() / 1000, padded.size)
        assertTrue(clip.indices.all { padded[it] == clip[it] })
        assertTrue((clip.size until padded.size).all { padded[it] == 0.toShort() })
    }

    @Test
    fun theWaitCoversThePaddedClipWithRoomForOutputLatency() {
        val frames = 44_100 + 11_025
        assertTrue(PcmPreview.deadlineMs(frames, 44_100) >= 1_250 + 1_000)
    }
}
