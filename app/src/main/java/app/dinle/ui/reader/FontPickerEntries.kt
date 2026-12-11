package app.dinle.ui.reader

import androidx.annotation.StringRes
import app.dinle.R
import app.dinle.fonts.CustomFont
import app.dinle.fonts.FontCatalog
import app.dinle.fonts.FontCategory
import app.dinle.fonts.FontImportResult
import app.dinle.fonts.FontRejection
import app.dinle.fonts.ReaderFont

/** One line of the font picker's list: a section title, a bundled font or an imported one. */
sealed interface FontPickerEntry {
    /** A stable LazyColumn key. */
    val key: String

    data class Section(val category: FontCategory) : FontPickerEntry {
        override val key: String get() = "section:${category.name}"
    }

    data class BuiltIn(val font: ReaderFont) : FontPickerEntry {
        override val key: String get() = font.id
    }

    data class Custom(val font: CustomFont) : FontPickerEntry {
        override val key: String get() = font.id
    }
}

/**
 * v1.4 spec §4.3: My fonts first (only when there are any), then Serif, Sans-serif, Accessibility, Monospace and
 * Decorative, each with its fonts in catalog order. A section with no font is left out.
 */
fun fontPickerEntries(custom: List<CustomFont>, builtIns: List<ReaderFont> = FontCatalog.builtIns): List<FontPickerEntry> =
    buildList {
        if (custom.isNotEmpty()) {
            add(FontPickerEntry.Section(FontCategory.CUSTOM))
            custom.forEach { add(FontPickerEntry.Custom(it)) }
        }
        FontCategory.entries.filter { it != FontCategory.CUSTOM }.forEach { category ->
            val fonts = builtIns.filter { it.category == category }
            if (fonts.isNotEmpty()) {
                add(FontPickerEntry.Section(category))
                fonts.forEach { add(FontPickerEntry.BuiltIn(it)) }
            }
        }
    }

@StringRes
fun FontCategory.titleRes(): Int = when (this) {
    FontCategory.CUSTOM -> R.string.font_section_custom
    FontCategory.SERIF -> R.string.font_section_serif
    FontCategory.SANS_SERIF -> R.string.font_section_sans
    FontCategory.ACCESSIBILITY -> R.string.font_section_accessibility
    FontCategory.MONOSPACE -> R.string.font_section_monospace
    FontCategory.DECORATIVE -> R.string.font_section_decorative
}

/** The sheet's message line after an import: a string and, for a stored font, its name as the `%1$s` argument. */
data class FontImportMessage(@param:StringRes val text: Int, val fontName: String? = null)

fun FontImportResult.message(): FontImportMessage = when (this) {
    is FontImportResult.Added -> FontImportMessage(R.string.font_import_added, font.displayName)
    is FontImportResult.AlreadyPresent -> FontImportMessage(R.string.font_import_already, font.displayName)
    is FontImportResult.Rejected -> FontImportMessage(
        when (reason) {
            FontRejection.TOO_LARGE -> R.string.font_import_too_large
            FontRejection.NOT_A_FONT -> R.string.font_import_not_a_font
            FontRejection.UNREADABLE -> R.string.font_import_unreadable
        },
    )
}

/** The font to select after an import: the imported one, also when it was already there (the user picked it). */
fun FontImportResult.fontIdToSelect(): String? = when (this) {
    is FontImportResult.Added -> font.id
    is FontImportResult.AlreadyPresent -> font.id
    is FontImportResult.Rejected -> null
}

/** v1.4 spec §4.2: what the document picker offers. Providers label fonts inconsistently, hence the long list. */
val FONT_IMPORT_MIME_TYPES: Array<String> = arrayOf(
    "font/ttf",
    "font/otf",
    "font/sfnt",
    "application/x-font-ttf",
    "application/x-font-otf",
    "application/vnd.ms-opentype",
    "application/octet-stream",
)
