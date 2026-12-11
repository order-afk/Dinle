package app.dinle.core.text

import app.dinle.core.model.BookLanguage

/** One rule of a starter pack: a global rule's source, replacement and case setting. */
data class StarterRule(val source: String, val replacement: String, val caseSensitive: Boolean = false)

/** A one-tap set of global rules for [language] (v1.4.1 §3.2). [id] is stable: the app keys its UI on it. */
data class StarterPack(val id: String, val language: BookLanguage, val rules: List<StarterRule>)

/**
 * v1.4.1 §3.2: the starter packs the dictionary offers when the user asks for them; nothing is ever seeded on its own,
 * so a rule the user deleted stays deleted across updates and restores.
 *
 * Checked against [Abbreviations]: `vb.`, `bkz.`, `vs.` (TR) and `e.g.`, `i.e.`, `etc.`, `vs.` (EN) are spoken the same
 * by the normalizer already; they are here so the dictionary shows them and the user can change how they sound (rules
 * run before the normalizer). Two would clash: the normalizer reads the title `Sn.` as "Sayın", and `Haz.` is also the
 * month (Haziran), so `sn.` and `haz.` match only as written, in lowercase.
 */
object StarterPronunciationPacks {
    val turkish: StarterPack = StarterPack(
        id = "tr",
        language = BookLanguage.TR,
        rules = listOf(
            StarterRule("vb.", "ve benzeri"),
            StarterRule("bkz.", "bakınız"),
            StarterRule("ör.", "örneğin"),
            StarterRule("yy.", "yüzyıl"),
            StarterRule("vs.", "vesaire"),
            StarterRule("dk.", "dakika"),
            StarterRule("sn.", "saniye", caseSensitive = true),
            StarterRule("çev.", "çeviren"),
            StarterRule("haz.", "hazırlayan", caseSensitive = true),
            StarterRule("krş.", "karşılaştırınız"),
        ),
    )

    val english: StarterPack = StarterPack(
        id = "en",
        language = BookLanguage.EN,
        rules = listOf(
            StarterRule("e.g.", "for example"),
            StarterRule("i.e.", "that is"),
            StarterRule("etc.", "et cetera"),
            StarterRule("vs.", "versus"),
            StarterRule("viz.", "namely"),
            StarterRule("et al.", "et alia"),
            StarterRule("a.k.a.", "also known as"),
            StarterRule("cf.", "compare"),
        ),
    )

    /** Turkish first, as in the dictionary's language sections. */
    val all: List<StarterPack> = listOf(turkish, english)
}
