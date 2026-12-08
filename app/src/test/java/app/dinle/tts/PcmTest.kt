package app.dinle.tts

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PcmTest {
    @Test fun convertsAndClamps() {
        val pcm = Pcm.toPcm16(floatArrayOf(0f, 1f, -1f, 0.5f, 2f, -3f, Float.NaN))
        assertArrayEquals(shortArrayOf(0, 32767, -32767, 16384, 32767, -32767, 0), pcm)
    }

    @Test fun trimsLeadingAndTrailingSilenceKeeping20ms() {
        val rate = 1000 // 1 sample = 1 ms, so 20 ms padding = 20 samples
        val samples = FloatArray(200)
        for (i in 100 until 120) samples[i] = 0.5f
        val out = Pcm.trimSilence(samples, rate)
        assertEquals(20 + 20 + 20, out.size)
        assertEquals(0f, out[19])
        assertEquals(0.5f, out[20])
        assertEquals(0.5f, out[39])
        assertEquals(0f, out[40])
    }

    @Test fun paddingIsClippedAtTheEdges() {
        val rate = 1000
        val samples = FloatArray(30)
        for (i in 5 until 25) samples[i] = 0.3f
        assertEquals(30, Pcm.trimSilence(samples, rate).size)
    }

    @Test fun quietNoiseCountsAsSilence() {
        val rate = 1000
        val samples = FloatArray(100) { 0.001f }
        samples[50] = -0.4f
        assertEquals(41, Pcm.trimSilence(samples, rate).size)
    }

    @Test fun allSilenceBecomesEmpty() {
        assertEquals(0, Pcm.trimSilence(FloatArray(500), 22_050).size)
        assertEquals(0, Pcm.toTrimmedPcm16(FloatArray(500), 22_050).size)
    }
}
