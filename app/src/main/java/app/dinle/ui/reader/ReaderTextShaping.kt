package app.dinle.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.LocaleList
import app.dinle.core.model.BookLanguage

/**
 * How Literata shapes the book's text: the paragraph locale (hyphenation, Turkish casing) and any OpenType overrides.
 *
 * N8: on a phone, Turkish text still drew `fi` as a ligature whose `f` hook swallows the dot on `i`, although the
 * bundled subset keeps `latn/TRK` `locl`; the platform shaper does not reliably pass the paragraph language to
 * HarfBuzz. So Turkish turns `liga`/`clig` off outright, which only loses `ff`/`fl` ligatures that Turkish
 * typesetting does not expect anyway. English keeps the font's default features, ligatures included.
 */
data class ReaderTextShaping(val localeTag: String, val fontFeatureSettings: String?) {
    val localeList: LocaleList get() = LocaleList(localeTag)

    /** Sets the locale and adds the overrides to any features [style] already has (e.g. `tnum`). */
    fun applyTo(style: TextStyle): TextStyle = style.copy(
        localeList = localeList,
        fontFeatureSettings = listOfNotNull(style.fontFeatureSettings, fontFeatureSettings).joinToString(", ").ifEmpty { null },
    )

    companion object {
        const val TURKISH_FEATURES: String = "'liga' 0, 'clig' 0"
        private const val FALLBACK_TAG = "en"

        /**
         * [bookLanguage] is the book's tag (`dc:language` or the user's override); when it is blank or names no
         * language, the UI language [uiLanguageTag] decides.
         */
        fun resolve(bookLanguage: String?, uiLanguageTag: String): ReaderTextShaping {
            val tag = primaryLanguage(bookLanguage) ?: primaryLanguage(uiLanguageTag) ?: FALLBACK_TAG
            return ReaderTextShaping(tag, if (tag == "tr") TURKISH_FEATURES else null)
        }

        /** "tr", "tr-TR", "TR", "tr_TR", "tur" → "tr"; "en-US", "eng" → "en"; another language keeps its own subtag. */
        internal fun primaryLanguage(tag: String?): String? {
            // lowercase() is locale-invariant: "TR" must not become "tr" with a dotless ı on a Turkish phone.
            val primary = tag?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_').orEmpty()
            return when {
                primary == "tr" || primary == "tur" -> "tr"
                primary == "en" || primary == "eng" -> "en"
                // "und" (undetermined) and anything that is not a 2–3 letter subtag name no language.
                primary == "und" || primary.length !in 2..3 || !primary.all { it in 'a'..'z' } -> null
                else -> primary
            }
        }
    }
}

/** The shaping for a book in [language], with the app's current UI language as the fallback. */
@Composable
fun rememberReaderTextShaping(language: BookLanguage?): ReaderTextShaping {
    val uiTag = LocalResources.current.configuration.locales[0].toLanguageTag()
    return remember(language, uiTag) { ReaderTextShaping.resolve(language?.tag, uiTag) }
}
