package app.dinle.ui.reader

import app.dinle.R
import app.dinle.fonts.CustomFont
import app.dinle.fonts.FontCatalog
import app.dinle.fonts.FontCategory
import app.dinle.fonts.FontImportResult
import app.dinle.fonts.FontRejection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** v1.4 spec §4.2–§4.3: the picker's section order, its rows, and what an import shows and selects. */
class FontPickerEntriesTest {
    private val sha = "a".repeat(64)
    private val custom = CustomFont(sha, "My Face", "ttf", 1234L, 1L)

    private fun sections(entries: List<FontPickerEntry>): List<FontCategory> =
        entries.filterIsInstance<FontPickerEntry.Section>().map { it.category }

    @Test
    fun noCustomSectionWithoutImportedFonts() {
        val entries = fontPickerEntries(emptyList())
        assertEquals(
            listOf(FontCategory.SERIF, FontCategory.SANS_SERIF, FontCategory.ACCESSIBILITY, FontCategory.MONOSPACE, FontCategory.DECORATIVE),
            sections(entries),
        )
        assertFalse(entries.any { it is FontPickerEntry.Custom })
    }

    @Test
    fun customSectionComesFirstWithItsFonts() {
        val entries = fontPickerEntries(listOf(custom))
        assertEquals(FontPickerEntry.Section(FontCategory.CUSTOM), entries[0])
        assertEquals(FontPickerEntry.Custom(custom), entries[1])
        assertEquals(FontPickerEntry.Section(FontCategory.SERIF), entries[2])
    }

    @Test
    fun everyBuiltInAppearsOnceUnderItsSectionInCatalogOrder() {
        val entries = fontPickerEntries(listOf(custom))
        val builtIns = entries.filterIsInstance<FontPickerEntry.BuiltIn>().map { it.font }
        assertEquals(FontCatalog.builtIns.sortedBy { it.category.ordinal }, builtIns)
        var section: FontCategory? = null
        entries.forEach { e ->
            when (e) {
                is FontPickerEntry.Section -> section = e.category
                is FontPickerEntry.BuiltIn -> assertEquals(e.font.displayName, e.font.category, section)
                is FontPickerEntry.Custom -> assertEquals(FontCategory.CUSTOM, section)
            }
        }
    }

    @Test
    fun keysAreUnique() {
        val keys = fontPickerEntries(listOf(custom)).map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertEquals("custom:$sha", FontPickerEntry.Custom(custom).key)
    }

    @Test
    fun everyCategoryHasATitle() {
        val titles = FontCategory.entries.map { it.titleRes() }
        assertEquals(titles.size, titles.toSet().size)
        assertEquals(R.string.font_section_sans, FontCategory.SANS_SERIF.titleRes())
    }

    @Test
    fun importOutcomesMapToTheirMessages() {
        assertEquals(FontImportMessage(R.string.font_import_added, "My Face"), FontImportResult.Added(custom).message())
        assertEquals(FontImportMessage(R.string.font_import_already, "My Face"), FontImportResult.AlreadyPresent(custom).message())
        assertEquals(FontImportMessage(R.string.font_import_too_large), FontImportResult.Rejected(FontRejection.TOO_LARGE).message())
        assertEquals(FontImportMessage(R.string.font_import_not_a_font), FontImportResult.Rejected(FontRejection.NOT_A_FONT).message())
        assertEquals(FontImportMessage(R.string.font_import_unreadable), FontImportResult.Rejected(FontRejection.UNREADABLE).message())
    }

    @Test
    fun anImportedFontBecomesSelected() {
        assertEquals("custom:$sha", FontImportResult.Added(custom).fontIdToSelect())
        assertEquals("custom:$sha", FontImportResult.AlreadyPresent(custom).fontIdToSelect())
        FontRejection.entries.forEach { assertNull(FontImportResult.Rejected(it).fontIdToSelect()) }
    }

    @Test
    fun mimeTypesMatchTheSpec() {
        assertEquals(
            listOf(
                "font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/x-font-otf",
                "application/vnd.ms-opentype", "application/octet-stream",
            ),
            FONT_IMPORT_MIME_TYPES.toList(),
        )
    }
}
