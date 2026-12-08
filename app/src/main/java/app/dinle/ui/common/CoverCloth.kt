package app.dinle.ui.common

import androidx.compose.ui.graphics.Color
import java.text.Normalizer

/** Spec §4.4: book-cloth colours for generated covers, the same in every theme (covers are objects, not chrome). */
val COVER_CLOTHS: List<Color> = listOf(
    Color(0xFF6E2A22),
    Color(0xFF243447),
    Color(0xFF2F4A3A),
    Color(0xFF8A5E1F),
    Color(0xFF4A5560),
    Color(0xFF24575A),
    Color(0xFF5B4330),
    Color(0xFF7A3E4A),
)

/** Cream text and rule on every cloth (at least 4.5:1, spec §4.5). */
val COVER_CREAM: Color = Color(0xFFF3E9D6)

/** Stable across releases: the same title and author always get the same cloth. */
fun coverClothIndex(title: String, author: String): Int {
    // NFC first, so a decomposed "ü" from one EPUB matches a precomposed one; lowercase() is locale-invariant.
    val key = Normalizer.normalize(title.trim() + "\u001F" + author.trim(), Normalizer.Form.NFC).lowercase()
    return Math.floorMod(key.hashCode(), COVER_CLOTHS.size)
}
