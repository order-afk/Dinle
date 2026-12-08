package app.dinle.tts

/**
 * Turns piper-phonemize's per-clause output into the utterances SherpaPiperEngine synthesizes one at a time.
 *
 * Why one sherpa call per sentence: with several sentences sherpa-onnx batches them (maxNumSentences = 1) and
 * only continues to the next batch if the JNI progress callback returns non-zero; a single sentence never takes
 * that path. On device, "Dr. Smith met 3 friends at 5:30 p.m." stopped after "Doctor", i.e. exactly at the first
 * sentence boundary. Driving the loop ourselves makes "speak every sentence" independent of that path.
 *
 * Why merge: espeak ends a sentence at an abbreviation dot ("Dr.", "p.m." before a capital) but marks it as an
 * abbreviation, so piper-phonemize appends no "." phoneme. Such a fragment is joined to the next sentence so it
 * is not spoken with a sentence-final fall ("Doctor." … "Smith").
 */
object PiperSentences {
    private val sentenceEnds: Set<Int> = setOf('.'.code, '?'.code, '!'.code)
    private const val SPACE: Int = ' '.code

    fun prepare(raw: Array<IntArray>): List<IntArray> {
        val out = ArrayList<IntArray>(raw.size)
        var pending: IntArray? = null
        for (sentence in raw) {
            if (sentence.isEmpty()) continue
            val joined = pending?.let { it + SPACE + sentence } ?: sentence
            if (joined.last() in sentenceEnds) {
                out += joined
                pending = null
            } else {
                pending = joined
            }
        }
        pending?.let { out += it }
        return out
    }

    /** Calls [generate] for each sentence in order and concatenates the audio; null once [isCancelled]. */
    fun synthesizeAll(
        sentences: List<IntArray>,
        isCancelled: () -> Boolean,
        generate: (IntArray) -> FloatArray,
    ): FloatArray? {
        val chunks = ArrayList<FloatArray>(sentences.size)
        for (sentence in sentences) {
            if (isCancelled()) return null
            chunks += generate(sentence)
        }
        if (isCancelled()) return null
        val out = FloatArray(chunks.sumOf { it.size })
        var at = 0
        for (c in chunks) {
            c.copyInto(out, at)
            at += c.size
        }
        return out
    }
}
