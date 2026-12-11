package app.dinle.fonts

import android.util.Log
import androidx.compose.ui.text.font.FontFamily

/**
 * v1.4 spec §4.1: the font the reader draws with. A built-in id gives its family; `custom:<sha>` gives the imported
 * font when it is still listed and loads; anything else (unknown id, deleted or unreadable font) gives Literata.
 * Never throws: a bad preference must not keep a book from opening.
 */
fun resolveReaderFont(fontId: String, customFonts: List<CustomFont>, loadCustom: (CustomFont) -> FontFamily?): ReaderFont {
    FontCatalog.builtIn(fontId)?.let { return it }
    val sha = CustomFont.shaOf(fontId) ?: return FontCatalog.default
    val font = customFonts.firstOrNull { it.sha256 == sha } ?: return FontCatalog.default
    val family = try {
        loadCustom(font)
    } catch (e: Exception) {
        Log.w("ReaderFontResolver", "custom font ${font.sha256} failed to load: ${e.message}")
        null
    } ?: return FontCatalog.default
    return ReaderFont(font.id, font.displayName, FontCategory.CUSTOM, family)
}
