package app.dinle.core.text

import app.dinle.core.model.BookLanguage

/**
 * Per-language abbreviation data (§3.2).
 * [nonBreaking]: tokens (lowercased with the book locale, without the final dot) after which a "." never ends a sentence.
 * [expansions]: written form → spoken form, matched as whole tokens by [SpeechNormalizer].
 */
object Abbreviations {
    private val enNonBreaking: Set<String> = setOf(
        "mr", "mrs", "ms", "dr", "prof", "jr", "sr", "st", "vs", "e.g", "i.e", "a.m", "p.m", "fig", "vol", "no", "mt",
    )

    private val trNonBreaking: Set<String> = setOf(
        "dr", "prof", "doç", "av", "sn", "bkz", "vb", "vs", "örn", "m.ö", "m.s", "hz", "cad", "sok", "mah",
        "yrd", "op", "s", "sf", "no", "bl",
    )

    // Insertion order matters: longer keys that contain shorter ones come first.
    private val trExpansions: Map<String, String> = linkedMapOf(
        "M.Ö." to "milattan önce",
        "M.S." to "milattan sonra",
        "Prof." to "Profesör",
        "Doç." to "Doçent",
        "Dr." to "Doktor",
        "Av." to "Avukat",
        "Sn." to "Sayın",
        "bkz." to "bakınız",
        "vb." to "ve benzeri",
        "vs." to "vesaire",
        "örn." to "örneğin",
        "Hz." to "Hazreti",
        "Cad." to "Caddesi",
        "Sok." to "Sokağı",
        "Mah." to "Mahallesi",
    )

    private val enExpansions: Map<String, String> = linkedMapOf(
        "Mrs." to "Missus",
        "Mr." to "Mister",
        "Ms." to "Miz",
        "Dr." to "Doctor",
        "Prof." to "Professor",
        "e.g." to "for example",
        "i.e." to "that is",
        "etc." to "et cetera",
        "vs." to "versus",
        "Jr." to "Junior",
    )

    fun nonBreaking(language: BookLanguage): Set<String> = when (language) {
        BookLanguage.EN -> enNonBreaking
        BookLanguage.TR -> trNonBreaking
    }

    fun expansions(language: BookLanguage): Map<String, String> = when (language) {
        BookLanguage.EN -> enExpansions
        BookLanguage.TR -> trExpansions
    }
}
