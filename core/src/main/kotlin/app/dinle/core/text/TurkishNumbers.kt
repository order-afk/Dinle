package app.dinle.core.text

/**
 * Spells Turkish numbers (§3.2) so both engines say them identically. Piper's TR phonemizer and Supertonic
 * read raw digits differently, and neither knows TR thousands dots or the decimal comma.
 * An apostrophe suffix is appended as written: 1914'te → "bin dokuz yüz on dörtte".
 */
object TurkishNumbers {
    private const val MAX_SPELLED: Long = 1_000_000_000_000L
    private const val SUFFIX = "(?:'(\\p{L}+))?"

    private val ones = listOf("", "bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz")
    private val tens = listOf("", "on", "yirmi", "otuz", "kırk", "elli", "altmış", "yetmiş", "seksen", "doksan")
    private val scales = listOf(
        1_000_000_000_000L to "trilyon",
        1_000_000_000L to "milyar",
        1_000_000L to "milyon",
        1_000L to "bin",
    )

    private val thousands = Regex("(?<![\\d.,])\\d{1,3}(?:\\.\\d{3})+(?!\\d)")
    private val time = Regex("(?<![\\d.,:])([01]?\\d|2[0-3])[:.]([0-5]\\d)(?!\\d)$SUFFIX")
    private val percent = Regex("%\\s?(\\d+)(?:,(\\d+))?(?!\\d)$SUFFIX")
    private val decimal = Regex("(?<![\\d,])(\\d+),(\\d+)(?!\\d)$SUFFIX")
    private val ordinalMark = Regex("(?<![\\d.,])(\\d+)\\.(?=\\s)")
    private val integer = Regex("(\\d+)$SUFFIX")

    /** Order matters: each pass consumes digits so later, looser patterns cannot misread them. */
    fun normalize(text: String): String = text
        .replace(thousands) { it.value.replace(".", "") }
        .replace(time) { m ->
            val minutes = m.groupValues[2]
            val words = if (minutes == "00") cardinal(m.groupValues[1].toLong())
            else cardinal(m.groupValues[1].toLong()) + " " + fraction(minutes)
            words + m.groupValues[3]
        }
        .replace(percent) { m -> "yüzde " + number(m.groupValues[1], m.groupValues[2]) + m.groupValues[3] }
        .replace(decimal) { m -> number(m.groupValues[1], m.groupValues[2]) + m.groupValues[3] }
        .replace(ordinalMark) { m -> spell(m.groupValues[1], ordinal = true) }
        .replace(integer) { m -> spell(m.groupValues[1], ordinal = false) + m.groupValues[2] }

    fun cardinal(n: Long): String {
        require(n >= 0) { "negative: $n" }
        if (n == 0L) return "sıfır"
        val words = mutableListOf<String>()
        var rest = n
        for ((scale, name) in scales) {
            val chunk = rest / scale
            if (chunk > 0) {
                // "bin", never "bir bin"; but "bir milyon".
                if (!(chunk == 1L && scale == 1_000L)) words += below1000(chunk.toInt())
                words += name
                rest %= scale
            }
        }
        if (rest > 0) words += below1000(rest.toInt())
        return words.filter { it.isNotEmpty() }.joinToString(" ")
    }

    fun ordinal(n: Long): String {
        val words = cardinal(n)
        val last = words.substringAfterLast(' ')
        return words.dropLast(last.length) + ordinalWord(last)
    }

    private fun below1000(n: Int): String {
        val parts = mutableListOf<String>()
        val h = n / 100
        if (h == 1) parts += "yüz" else if (h > 1) parts += ones[h] + " yüz"
        parts += tens[(n / 10) % 10]
        parts += ones[n % 10]
        return parts.filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun ordinalWord(word: String): String {
        if (word == "dört") return "dördüncü" // consonant softening t→d
        val vowel = when (word.last { it in "aıoueiöü" }) {
            'a', 'ı' -> 'ı'
            'e', 'i' -> 'i'
            'o', 'u' -> 'u'
            else -> 'ü'
        }
        return if (word.last() in "aıoueiöü") "${word}nc$vowel" else "$word${vowel}nc$vowel"
    }

    private fun spell(digits: String, ordinal: Boolean): String {
        val n = digits.toLongOrNull()
        if (n == null || n > MAX_SPELLED) return digits.map { ones[it - '0'].ifEmpty { "sıfır" } }.joinToString(" ")
        return if (ordinal) ordinal(n) else cardinal(n)
    }

    private fun number(whole: String, frac: String): String =
        if (frac.isEmpty()) spell(whole, ordinal = false) else spell(whole, ordinal = false) + " virgül " + fraction(frac)

    /** Leading zeros are spoken ("05" → "sıfır beş"), the rest as one cardinal. */
    private fun fraction(digits: String): String {
        val zeros = digits.takeWhile { it == '0' }
        val rest = digits.drop(zeros.length)
        val words = List(zeros.length) { "sıfır" } + if (rest.isEmpty()) emptyList() else listOf(spell(rest, ordinal = false))
        return words.joinToString(" ")
    }
}
