package app.dinle.core.backup

import java.math.BigDecimal

/*
 * A tiny strict RFC 8259 JSON engine for backups (spec §5.3). :core may not use org.json or kotlinx.serialization,
 * and the integrity hash needs a canonical writer anyway: compact, object keys sorted, non-ASCII written raw.
 */

sealed interface JsonValue

data object JsonNull : JsonValue

data class JsonBool(val value: Boolean) : JsonValue

/** [raw] is the exact RFC 8259 number text, so a value is never rounded between parse and write. */
data class JsonNumber(val raw: String) : JsonValue {

    /** Exact integral value; "1e5" and "2.0" are accepted, "1.5" and anything past Long range are not. */
    fun toLong(): Long {
        val decimal: BigDecimal = toBigDecimal()
        // precision - scale = digits before the point; checking it first keeps "1e999999999" from being expanded.
        if (decimal.signum() != 0 && decimal.precision() - decimal.scale() > MAX_LONG_DIGITS) {
            throw BackupJsonException("number $raw is out of Long range")
        }
        return try {
            decimal.longValueExact()
        } catch (e: ArithmeticException) {
            throw BackupJsonException("number $raw is not a Long")
        }
    }

    fun toInt(): Int {
        val value: Long = toLong()
        if (value < Int.MIN_VALUE || value > Int.MAX_VALUE) throw BackupJsonException("number $raw is out of Int range")
        return value.toInt()
    }

    fun toDouble(): Double {
        val value: Double = raw.toDoubleOrNull() ?: throw BackupJsonException("number $raw is not a Double")
        if (value.isInfinite() || value.isNaN()) throw BackupJsonException("number $raw is out of Double range")
        return value
    }

    internal fun toBigDecimal(): BigDecimal = try {
        BigDecimal(raw)
    } catch (e: NumberFormatException) {
        throw BackupJsonException("number $raw is out of range")
    }

    private companion object {
        const val MAX_LONG_DIGITS: Int = 19
    }
}

data class JsonString(val value: String) : JsonValue

data class JsonArray(val items: List<JsonValue>) : JsonValue

data class JsonObject(val fields: Map<String, JsonValue>) : JsonValue

class BackupJsonException(message: String) : Exception(message)

object BackupJson {
    const val MAX_DEPTH: Int = 32

    fun parse(text: String, maxDepth: Int = MAX_DEPTH): JsonValue = BackupJsonParser(text, maxDepth).parseDocument()

    fun write(value: JsonValue): String = StringBuilder().also { writeTo(it, value) }.toString()

    fun number(value: Long): JsonNumber = JsonNumber(value.toString())

    fun number(value: Int): JsonNumber = JsonNumber(value.toString())

    /** Kotlin's Double.toString ("1.0", "0.37", "1.0E10") is valid JSON and locale-independent. */
    fun number(value: Double): JsonNumber {
        if (value.isNaN() || value.isInfinite()) throw BackupJsonException("JSON has no NaN or Infinity: $value")
        return JsonNumber(value.toString())
    }

    private fun writeTo(out: StringBuilder, value: JsonValue) {
        when (value) {
            JsonNull -> out.append("null")
            is JsonBool -> out.append(if (value.value) "true" else "false")
            is JsonNumber -> out.append(value.raw)
            is JsonString -> writeString(out, value.value)
            is JsonArray -> {
                out.append('[')
                value.items.forEachIndexed { i, item ->
                    if (i > 0) out.append(',')
                    writeTo(out, item)
                }
                out.append(']')
            }
            is JsonObject -> {
                out.append('{')
                // Sorted keys make the output independent of map insertion order: the hash depends on it.
                value.fields.keys.sorted().forEachIndexed { i, key ->
                    if (i > 0) out.append(',')
                    writeString(out, key)
                    out.append(':')
                    writeTo(out, value.fields.getValue(key))
                }
                out.append('}')
            }
        }
    }

    private fun writeString(out: StringBuilder, s: String) {
        out.append('"')
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\b' -> out.append("\\b")
                c == '\u000C' -> out.append("\\f")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c < ' ' -> out.append("\\u00").append(HEX[c.code ushr 4]).append(HEX[c.code and 0xf])
                c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate() -> {
                    out.append(c).append(s[i + 1])
                    i++
                }
                // A lone surrogate cannot be encoded as UTF-8 and the parser refuses it, so it becomes U+FFFD.
                c.isSurrogate() -> out.append('�')
                else -> out.append(c)
            }
            i++
        }
        out.append('"')
    }

    private val HEX: CharArray = "0123456789abcdef".toCharArray()
}

/** Recursion is bounded by maxDepth (one frame per nesting level), never by input length. */
private class BackupJsonParser(private val text: String, private val maxDepth: Int) {
    private var pos: Int = 0

    fun parseDocument(): JsonValue {
        if (text.startsWith('﻿')) pos = 1
        skipWhitespace()
        val value: JsonValue = parseValue(0)
        skipWhitespace()
        if (pos != text.length) fail("trailing characters after the top-level value")
        return value
    }

    private fun parseValue(depth: Int): JsonValue {
        if (pos >= text.length) fail("unexpected end of input")
        return when (val c = text[pos]) {
            '{' -> parseObject(depth + 1)
            '[' -> parseArray(depth + 1)
            '"' -> JsonString(parseString())
            't' -> literal("true", JsonBool(true))
            'f' -> literal("false", JsonBool(false))
            'n' -> literal("null", JsonNull)
            else -> if (c == '-' || c in '0'..'9') parseNumber() else fail("unexpected character '$c'")
        }
    }

    private fun parseObject(depth: Int): JsonObject {
        checkDepth(depth)
        pos++ // '{'
        val fields = LinkedHashMap<String, JsonValue>()
        skipWhitespace()
        if (peek() == '}') {
            pos++
            return JsonObject(fields)
        }
        while (true) {
            skipWhitespace()
            if (peek() != '"') fail("expected an object key")
            val key: String = parseString()
            if (fields.containsKey(key)) fail("duplicate key \"$key\"")
            skipWhitespace()
            expect(':')
            skipWhitespace()
            fields[key] = parseValue(depth)
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return JsonObject(fields)
                }
                else -> fail("expected ',' or '}'")
            }
        }
    }

    private fun parseArray(depth: Int): JsonArray {
        checkDepth(depth)
        pos++ // '['
        val items = ArrayList<JsonValue>()
        skipWhitespace()
        if (peek() == ']') {
            pos++
            return JsonArray(items)
        }
        while (true) {
            skipWhitespace()
            items.add(parseValue(depth))
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return JsonArray(items)
                }
                else -> fail("expected ',' or ']'")
            }
        }
    }

    private fun checkDepth(depth: Int) {
        if (depth > maxDepth) fail("nesting deeper than $maxDepth")
    }

    private fun parseString(): String {
        pos++ // opening quote
        val sb = StringBuilder()
        while (true) {
            if (pos >= text.length) fail("unterminated string")
            val c = text[pos++]
            when {
                c == '"' -> return sb.toString()
                c == '\\' -> parseEscape(sb)
                c < ' ' -> fail("unescaped control character in string")
                c.isHighSurrogate() -> {
                    if (pos < text.length && text[pos].isLowSurrogate()) {
                        sb.append(c).append(text[pos++])
                    } else {
                        fail("lone surrogate in string")
                    }
                }
                c.isLowSurrogate() -> fail("lone surrogate in string")
                else -> sb.append(c)
            }
        }
    }

    private fun parseEscape(sb: StringBuilder) {
        if (pos >= text.length) fail("unterminated escape")
        when (val e = text[pos++]) {
            '"' -> sb.append('"')
            '\\' -> sb.append('\\')
            '/' -> sb.append('/')
            'b' -> sb.append('\b')
            'f' -> sb.append('\u000C')
            'n' -> sb.append('\n')
            'r' -> sb.append('\r')
            't' -> sb.append('\t')
            'u' -> {
                val unit: Char = parseHex4()
                when {
                    unit.isHighSurrogate() -> {
                        if (pos + 1 < text.length && text[pos] == '\\' && text[pos + 1] == 'u') {
                            pos += 2
                            val low: Char = parseHex4()
                            if (!low.isLowSurrogate()) fail("high surrogate not followed by a low surrogate")
                            sb.append(unit).append(low)
                        } else {
                            fail("lone high surrogate escape")
                        }
                    }
                    unit.isLowSurrogate() -> fail("lone low surrogate escape")
                    else -> sb.append(unit)
                }
            }
            else -> fail("invalid escape '\\$e'")
        }
    }

    private fun parseHex4(): Char {
        if (pos + 4 > text.length) fail("truncated \\u escape")
        var v = 0
        repeat(4) {
            val d: Int = Character.digit(text[pos], 16)
            // Character.digit also accepts non-ASCII digits; JSON allows only [0-9a-fA-F].
            if (d < 0 || text[pos].code > 0x7f) fail("invalid hex digit in \\u escape")
            v = v * 16 + d
            pos++
        }
        return v.toChar()
    }

    private fun parseNumber(): JsonNumber {
        val start: Int = pos
        if (peek() == '-') pos++
        when {
            peek() == '0' -> {
                pos++
                if (peek()?.let { it in '0'..'9' } == true) fail("leading zero in number")
            }
            peek()?.let { it in '1'..'9' } == true -> skipDigits()
            else -> fail("invalid number")
        }
        if (peek() == '.') {
            pos++
            if (skipDigits() == 0) fail("digit expected after '.'")
        }
        if (peek() == 'e' || peek() == 'E') {
            pos++
            if (peek() == '+' || peek() == '-') pos++
            if (skipDigits() == 0) fail("digit expected in exponent")
        }
        return JsonNumber(text.substring(start, pos))
    }

    private fun skipDigits(): Int {
        val start: Int = pos
        while (pos < text.length && text[pos] in '0'..'9') pos++
        return pos - start
    }

    private fun literal(word: String, value: JsonValue): JsonValue {
        if (!text.startsWith(word, pos)) fail("invalid literal")
        pos += word.length
        return value
    }

    private fun skipWhitespace() {
        while (pos < text.length) {
            val c = text[pos]
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') pos++ else return
        }
    }

    private fun peek(): Char? = if (pos < text.length) text[pos] else null

    private fun expect(c: Char) {
        if (peek() != c) fail("expected '$c'")
        pos++
    }

    private fun fail(message: String): Nothing = throw BackupJsonException("$message at offset $pos")
}
