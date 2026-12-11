package app.dinle.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v1.4.1 §2.1: only strictly formed, all-uppercase numerals from 1 to 399 are numbers. */
class RomanNumeralsTest {
    @Test fun standardNumerals() {
        val expected = mapOf(
            "I" to 1, "II" to 2, "III" to 3, "IV" to 4, "V" to 5, "IX" to 9, "X" to 10, "XIV" to 14, "XIX" to 19,
            "XL" to 40, "XLIX" to 49, "L" to 50, "XC" to 90, "XCIX" to 99, "C" to 100, "CXXXV" to 135,
            "CCCXCIX" to 399,
        )
        for ((token, n) in expected) assertEquals(token, n, RomanNumerals.value(token))
    }

    @Test fun malformedSequencesAreRejected() {
        for (token in listOf("IIII", "VV", "VX", "IC", "IL", "XXXX", "LL", "CCCC", "IIV", "XM", "VIV", "")) {
            assertNull(token, RomanNumerals.value(token))
        }
    }

    @Test fun lowercaseAndMixedCaseWordsAreNotNumerals() {
        for (token in listOf("i", "iv", "in", "mix", "lid", "dim", "civil", "Iv", "xIV", "Civil")) {
            assertNull(token, RomanNumerals.value(token))
        }
    }

    @Test fun fourHundredAndAboveAreRejected() {
        for (token in listOf("D", "M", "CD", "CM", "MD", "MCMXIV", "CCCC")) assertNull(token, RomanNumerals.value(token))
    }
}
