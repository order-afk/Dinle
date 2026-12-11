package app.dinle.fonts

import androidx.compose.ui.text.font.FontFamily
import app.dinle.ui.theme.Literata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v1.4 spec §2 and §4.1: the 14 bundled fonts, their ids and order, and no shipped font left unused. */
class FontCatalogTest {

    @Test
    fun fourteenBuiltInsInSpecOrder() {
        val expected = listOf(
            "builtin:literata", "builtin:merriweather", "builtin:source_serif_4", "builtin:lora", "builtin:roboto",
            "builtin:source_sans_3", "builtin:pt_sans", "builtin:noto_sans", "builtin:atkinson_hyperlegible",
            "builtin:opendyslexic", "builtin:roboto_mono", "builtin:source_code_pro", "builtin:alice", "builtin:comfortaa",
        )
        assertEquals(expected, FontCatalog.builtIns.map { it.id })
        assertEquals(14, FontCatalog.builtIns.map { it.id }.toSet().size)
    }

    @Test
    fun defaultIsLiterataAndFirst() {
        assertEquals("builtin:literata", FontCatalog.DEFAULT_ID)
        assertEquals(FontCatalog.DEFAULT_ID, FontCatalog.builtIns.first().id)
        assertSame(Literata, FontCatalog.default.family)
        assertEquals("Literata", FontCatalog.default.displayName)
    }

    @Test
    fun categoriesFollowTheSpecTable() {
        val byCategory = FontCatalog.builtIns.groupBy({ it.category }, { it.displayName })
        assertEquals(listOf("Literata", "Merriweather", "Source Serif 4", "Lora"), byCategory[FontCategory.SERIF])
        assertEquals(listOf("Roboto", "Source Sans 3", "PT Sans", "Noto Sans"), byCategory[FontCategory.SANS_SERIF])
        assertEquals(listOf("Atkinson Hyperlegible", "OpenDyslexic"), byCategory[FontCategory.ACCESSIBILITY])
        assertEquals(listOf("Roboto Mono", "Source Code Pro"), byCategory[FontCategory.MONOSPACE])
        assertEquals(listOf("Alice", "Comfortaa"), byCategory[FontCategory.DECORATIVE])
        assertNull(byCategory[FontCategory.CUSTOM])
    }

    @Test
    fun lookupByIdAndRobotoIsTheSystemSans() {
        assertEquals("Lora", FontCatalog.builtIn("builtin:lora")?.displayName)
        assertSame(FontFamily.SansSerif, FontCatalog.builtIn("builtin:roboto")?.family)
        assertNull(FontCatalog.builtIn("builtin:comic_sans"))
        assertNull(FontCatalog.builtIn("lora"))
        assertNull(FontCatalog.builtIn(""))
    }

    @Test
    fun everyBundledFontButLiterataIsReferencedByTheCatalog() {
        // Gradle runs unit tests with the module directory as the working directory.
        val fontDir = File("src/main/res/font")
        val source = File("src/main/java/app/dinle/fonts/FontCatalog.kt").readText()
        val names = fontDir.listFiles().orEmpty().map { it.nameWithoutExtension }.filterNot { it.startsWith("literata_") }
        assertEquals(36, names.size)
        // \b: "noto_sans_bold_italic" must not count as a use of "noto_sans_bold".
        val unused = names.filterNot { Regex("""R\.font\.$it\b""").containsMatchIn(source) }
        assertTrue("fonts shipped but not in the catalog: $unused", unused.isEmpty())
    }
}
