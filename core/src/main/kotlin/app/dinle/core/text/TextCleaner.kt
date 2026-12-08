package app.dinle.core.text

import java.text.Normalizer

/**
 * Cleans one block of *display* text (§3.2). Runs before segmentation, so every stored offset is post-clean.
 * NFC matters twice: decomposed "s"+U+0327 would be two display chars, and Supertonic cannot map the combining mark.
 */
object TextCleaner {
    private val invisible = Regex("[­​-‍⁠﻿]")
    private val spaceLike = Regex("[  \t]")
    private val whitespaceRun = Regex("\\s+")

    fun clean(raw: String): String {
        val nfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        return nfc.replace(invisible, "")
            .replace(spaceLike, " ")
            .replace(whitespaceRun, " ")
            .trim()
    }
}
