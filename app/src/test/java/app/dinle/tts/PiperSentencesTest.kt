package app.dinle.tts

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PiperSentencesTest {
    private fun cps(s: String): IntArray = s.codePoints().toArray()
    private fun str(a: IntArray): String = String(a, 0, a.size)

    // What piper-phonemize returns for "Dr. Smith met 3 friends at 5:30 p.m.": espeak ends a clause at "Dr."
    // but flags the dot as an abbreviation, so that sentence gets no "." phoneme.
    private val drSmith = arrayOf(cps("dˈɑːktɚ"), cps("smˈɪθ mˈɛt θɹˈiː fɹˈɛndz æt fˈaɪv θˈɜːɾi pˌiːˈɛm."))

    @Test fun abbreviationSentenceJoinsTheNextOne() {
        val out = PiperSentences.prepare(drSmith)
        assertEquals(listOf("dˈɑːktɚ smˈɪθ mˈɛt θɹˈiː fɹˈɛndz æt fˈaɪv θˈɜːɾi pˌiːˈɛm."), out.map(::str))
    }

    @Test fun realSentencesStaySeparateAndNoneIsDropped() {
        val raw = arrayOf(cps("wʌn."), cps("tˈuː?"), cps("θɹˈiː!"), cps("fˈɔːɹ"))
        assertEquals(listOf("wʌn.", "tˈuː?", "θɹˈiː!", "fˈɔːɹ"), PiperSentences.prepare(raw).map(::str))
    }

    @Test fun emptySentencesAreSkipped() {
        val raw = arrayOf(IntArray(0), cps("ɐ."), IntArray(0), cps("b."))
        assertEquals(listOf("ɐ.", "b."), PiperSentences.prepare(raw).map(::str))
        assertEquals(emptyList<String>(), PiperSentences.prepare(arrayOf(IntArray(0))).map(::str))
    }

    @Test fun everySentenceIsSynthesizedAndConcatenatedInOrder() {
        val sentences = PiperSentences.prepare(arrayOf(cps("ɐ."), cps("b."), cps("c.")))
        val seen = mutableListOf<String>()
        val out = PiperSentences.synthesizeAll(sentences, isCancelled = { false }) { s ->
            seen += str(s)
            FloatArray(2) { (seen.size).toFloat() }
        }
        assertEquals(listOf("ɐ.", "b.", "c."), seen)
        assertArrayEquals(floatArrayOf(1f, 1f, 2f, 2f, 3f, 3f), out, 0f)
    }

    @Test fun cancellationBetweenSentencesReturnsNull() {
        val sentences = PiperSentences.prepare(arrayOf(cps("ɐ."), cps("b."), cps("c.")))
        var calls = 0
        val out = PiperSentences.synthesizeAll(sentences, isCancelled = { calls >= 1 }) { calls++; FloatArray(1) }
        assertNull(out)
        assertEquals(1, calls)
    }
}
