package app.dinle.core.text

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.4.1 §3.2: the starter packs' contents, and that they agree with the normalizer. */
class StarterPronunciationPacksTest {
    private fun replacer(pack: StarterPack) =
        PronunciationReplacer(pack.rules.map { PronunciationRule(it.source, it.replacement, it.caseSensitive, isBookScoped = false) }, pack.language)

    /** The seam as playback runs it: rules on the display text, then the normalizer. */
    private fun spoken(pack: StarterPack, display: String): String =
        replacer(pack).speakText(display, SpeechNormalizer.normalize(display, pack.language))

    @Test fun packSizesMatchTheButtons() {
        assertEquals(10, StarterPronunciationPacks.turkish.rules.size)
        assertEquals(8, StarterPronunciationPacks.english.rules.size)
        assertEquals(listOf("tr", "en"), StarterPronunciationPacks.all.map { it.id })
        assertEquals(listOf(BookLanguage.TR, BookLanguage.EN), StarterPronunciationPacks.all.map { it.language })
    }

    @Test fun noPackRepeatsASource() {
        for (pack in StarterPronunciationPacks.all) {
            val keys = pack.rules.map { it.source.lowercase(pack.language.locale) }
            assertEquals(pack.id, keys.size, keys.toSet().size)
        }
    }

    @Test fun everySourceIsADotTerminatedAbbreviation() {
        for (pack in StarterPronunciationPacks.all) {
            for (rule in pack.rules) {
                assertTrue(rule.source, rule.source.endsWith('.') && rule.source == rule.source.trim())
                assertTrue(rule.replacement, rule.replacement.isNotBlank() && rule.replacement == rule.replacement.trim())
            }
        }
    }

    @Test fun onlyTheClashingTurkishRulesAreCaseSensitive() {
        val sensitive = StarterPronunciationPacks.all.flatMap { p -> p.rules.filter { it.caseSensitive }.map { it.source } }
        assertEquals(listOf("sn.", "haz."), sensitive)
    }

    @Test fun rulesThatTheNormalizerAlsoKnowsSoundTheSame() {
        for (pack in StarterPronunciationPacks.all) {
            val builtIn = Abbreviations.expansions(pack.language)
            for (rule in pack.rules) {
                builtIn[rule.source]?.let { assertEquals("${pack.id} ${rule.source}", it, rule.replacement) }
            }
        }
    }

    @Test fun turkishPackThroughTheSeam() {
        val tr = StarterPronunciationPacks.turkish
        assertEquals("on dokuzuncu yüzyıl.", spoken(tr, "19. yy."))
        assertEquals("beş dakika ve on saniye.", spoken(tr, "5 dk. ve 10 sn."))
        assertEquals("Ahmet Kaya çeviren, Ayşe Demir hazırlayan.", spoken(tr, "Ahmet Kaya çev., Ayşe Demir haz."))
        assertEquals("örneğin elma, karşılaştırınız armut", spoken(tr, "ör. elma, krş. armut"))
    }

    @Test fun capitalizedTitleAndMonthAreNotTakenByTheLowercaseRules() {
        val tr = StarterPronunciationPacks.turkish
        // "Sn." stays the normalizer's "Sayın"; "Haz." (Haziran) is not "hazırlayan".
        assertEquals("Sayın Ahmet beş saniye bekledi.", spoken(tr, "Sn. Ahmet 5 sn. bekledi."))
        assertEquals("on beş Haz. iki bin yirmi", spoken(tr, "15 Haz. 2020"))
    }

    @Test fun englishPackThroughTheSeam() {
        val en = StarterPronunciationPacks.english
        assertEquals("Smith et alia, compare Jones; namely the King.", spoken(en, "Smith et al., cf. Jones; viz. the King."))
        assertEquals("Hamlet, also known as the Dane, versus Laertes.", spoken(en, "Hamlet, a.k.a. the Dane, vs. Laertes."))
    }
}
