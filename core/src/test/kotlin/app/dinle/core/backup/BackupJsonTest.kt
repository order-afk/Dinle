package app.dinle.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupJsonTest {

    private fun assertRejected(text: String, maxDepth: Int = BackupJson.MAX_DEPTH) {
        try {
            BackupJson.parse(text, maxDepth)
            fail("expected rejection of: ${text.take(40)}")
        } catch (e: BackupJsonException) {
            // expected
        }
    }

    @Test
    fun nestedValueRoundTrips() {
        val value = JsonObject(
            mapOf(
                "a" to JsonArray(listOf(JsonNull, JsonBool(true), JsonBool(false), BackupJson.number(42))),
                "b" to JsonObject(mapOf("c" to JsonString("d"), "e" to JsonArray(emptyList()))),
                "f" to JsonObject(emptyMap()),
                "g" to BackupJson.number(0.37),
            ),
        )
        val text = BackupJson.write(value)
        assertEquals("""{"a":[null,true,false,42],"b":{"c":"d","e":[]},"f":{},"g":0.37}""", text)
        assertEquals(value, BackupJson.parse(text))
        assertEquals(text, BackupJson.write(BackupJson.parse(text)))
    }

    @Test
    fun keyOrderIsDeterministic() {
        val one = JsonObject(linkedMapOf("b" to JsonNull, "a" to JsonNull, "B" to JsonNull, "ç" to JsonNull))
        val two = JsonObject(linkedMapOf("ç" to JsonNull, "B" to JsonNull, "a" to JsonNull, "b" to JsonNull))
        assertEquals(BackupJson.write(one), BackupJson.write(two))
        assertEquals("""{"B":null,"a":null,"b":null,"ç":null}""", BackupJson.write(one))
    }

    @Test
    fun turkishAndEmojiStayRaw() {
        val s = "Işık ğüşöçİı 😀"
        val text = BackupJson.write(JsonString(s))
        assertEquals("\"$s\"", text)
        assertFalse(text.contains("\\u"))
        assertEquals(JsonString(s), BackupJson.parse(text))
    }

    @Test
    fun escapesAreWrittenAndRead() {
        val s = "q\"b\\n\nt\tc\u0001/x"
        val text = BackupJson.write(JsonString(s))
        assertEquals("\"q\\\"b\\\\n\\nt\\tc\\u0001/x\"", text)
        assertEquals(JsonString(s), BackupJson.parse(text))
        assertEquals(JsonString("\b\u000C\r"), BackupJson.parse("\"\\b\\f\\r\""))
        assertEquals("\"\\b\\f\\r\\u001f\"", BackupJson.write(JsonString("\b\u000C\r\u001F")))
        assertEquals(JsonString("ç/"), BackupJson.parse("\"\\u00E7\\/\""))
        assertEquals(JsonString("😀"), BackupJson.parse("\"\\ud83d\\ude00\""))
        assertEquals(JsonString("😀"), BackupJson.parse("\"\\uD83D\\uDE00\""))
    }

    @Test
    fun loneSurrogatesAreRejected() {
        assertRejected("\"\\ud83d\"")
        assertRejected("\"\\ude00\"")
        assertRejected("\"\\ud83d\\u0041\"")
        assertRejected("\"\uD83D\"")
        assertRejected("\"\uDE00x\"")
    }

    @Test
    fun depthLimit() {
        BackupJson.parse("[".repeat(32) + "]".repeat(32))
        assertRejected("[".repeat(33) + "]".repeat(33))
        BackupJson.parse("{\"a\":".repeat(32) + "1" + "}".repeat(32))
        assertRejected("{\"a\":".repeat(33) + "1" + "}".repeat(33))
        assertRejected("[".repeat(100_000))
        assertRejected("[".repeat(100_000) + "]".repeat(100_000))
    }

    @Test
    fun largeFlatInputParses() {
        val big = (1..200_000).joinToString(",", "[", "]")
        assertEquals(200_000, (BackupJson.parse(big) as JsonArray).items.size)
        val longString = "\"" + "a".repeat(1_000_000) + "\""
        assertEquals(1_000_000, (BackupJson.parse(longString) as JsonString).value.length)
    }

    @Test
    fun malformedInputsAreRejected() {
        listOf(
            "", " ", "[1,]", "{\"a\":1,}", "[,1]", "01", "-01", "+1", ".5", "1.", "1e", "1e+", "-", "NaN", "Infinity",
            "-Infinity", "nul", "tru", "\"a\u0001\"", "\"a\nb\"", "\"\\x\"", "\"\\u12\"", "\"\\u12g4\"", "\"abc",
            "[1] x", "{} {}", "{\"a\":1,\"a\":2}", "{a:1}", "{\"a\" 1}", "['a']", "[1 2]", "\u000B1", "1\u00A0",
            "\uFEFF\uFEFF1", "\"\\u０１２３\"",
        ).forEach { assertRejected(it) }
    }

    @Test
    fun whitespaceAndBomAreAccepted() {
        assertEquals(JsonArray(listOf(BackupJson.number(1))), BackupJson.parse(" \t\r\n[ 1 ]\n"))
        assertEquals(BackupJson.number(1), BackupJson.parse("\uFEFF1"))
    }

    @Test
    fun numbers() {
        assertEquals(Long.MAX_VALUE, (BackupJson.parse(Long.MAX_VALUE.toString()) as JsonNumber).toLong())
        assertEquals(Long.MIN_VALUE, (BackupJson.parse(Long.MIN_VALUE.toString()) as JsonNumber).toLong())
        assertEquals(-42, (BackupJson.parse("-42") as JsonNumber).toInt())
        assertEquals(100_000L, (BackupJson.parse("1e5") as JsonNumber).toLong())
        assertEquals(-0.0005, (BackupJson.parse("-0.5E-3") as JsonNumber).toDouble(), 0.0)
        assertEquals("-0.5E-3", BackupJson.write(BackupJson.parse("-0.5E-3")))
        assertEquals(0L, JsonNumber("-0").toLong())
        assertEquals(2L, JsonNumber("2.0").toLong())
        assertEquals("1.0", BackupJson.number(1.0).raw)
        assertEquals("0.37", BackupJson.number(0.37).raw)
        assertEquals(1.0e10, BackupJson.parse(BackupJson.number(1.0e10).raw).let { (it as JsonNumber).toDouble() }, 0.0)
    }

    @Test
    fun numberConversionsRejectMismatchAndOverflow() {
        listOf(
            { JsonNumber("2147483648").toInt() },
            { JsonNumber("-2147483649").toInt() },
            { JsonNumber("9223372036854775808").toLong() },
            { JsonNumber("1.5").toLong() },
            { JsonNumber("1e999999999").toLong() },
            { JsonNumber("1e400").toDouble() },
            { BackupJson.number(Double.NaN) },
            { BackupJson.number(Double.POSITIVE_INFINITY) },
        ).forEach { block ->
            try {
                block()
                fail("expected BackupJsonException")
            } catch (e: BackupJsonException) {
                assertTrue(e.message!!.isNotEmpty())
            }
        }
    }
}
