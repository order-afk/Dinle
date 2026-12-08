package app.dinle.core.text

/** Reads golden files from src/test/resources/golden/. Format notes live in each file's header. */
internal object Golden {
    data class SegmentCase(val input: String, val expected: List<String>)

    fun lines(name: String): List<String> {
        val stream = Golden::class.java.getResourceAsStream("/golden/$name") ?: error("missing golden file $name")
        return stream.bufferedReader(Charsets.UTF_8).readLines().filterNot { it.startsWith("#") }
    }

    fun segmentCases(name: String): List<SegmentCase> {
        val cases = mutableListOf<SegmentCase>()
        var input: String? = null
        val expected = mutableListOf<String>()
        fun close() {
            input?.let { cases += SegmentCase(it, expected.toList()) }
            input = null
            expected.clear()
        }
        for (line in lines(name)) {
            when {
                line.startsWith("> ") -> { close(); input = line.removePrefix("> ") }
                line.isBlank() -> close()
                else -> expected += line
            }
        }
        close()
        check(cases.isNotEmpty()) { "no cases in $name" }
        return cases
    }

    /** Rows of "a | b | c"; split on " | " so values may contain bare '|'-free text with spaces. */
    fun rows(name: String): List<List<String>> =
        lines(name).filter { it.isNotBlank() }.map { row -> row.split(" | ").map { it.trim() } }
}
