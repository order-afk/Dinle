package app.dinle.ui.backup

import app.dinle.R
import app.dinle.backup.BackupError
import app.dinle.backup.RestorePreview
import app.dinle.backup.RestoreSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BackupUiStateTest {
    @Test fun everyErrorMapsToItsOwnString() {
        val expected = mapOf(
            BackupError.NOT_A_BACKUP to R.string.backup_error_not_backup,
            BackupError.SCHEMA_TOO_NEW to R.string.backup_error_schema_too_new,
            BackupError.INTEGRITY_FAILED to R.string.backup_error_integrity,
            BackupError.MALFORMED to R.string.backup_error_malformed,
            BackupError.UNSAFE_ARCHIVE to R.string.backup_error_unsafe_archive,
            BackupError.TOO_LARGE to R.string.backup_error_too_large,
            BackupError.EPUB_MISMATCH to R.string.backup_error_epub_mismatch,
            BackupError.FONT_MISMATCH to R.string.backup_error_font_mismatch,
            BackupError.EXPORT_FAILED to R.string.backup_error_export,
            BackupError.RESTORE_FAILED to R.string.backup_error_restore,
        )
        // A new enum value without a row here fails, so the mapping cannot silently fall behind.
        assertEquals(BackupError.entries.toSet(), expected.keys)
        BackupError.entries.forEach { assertEquals(it.name, expected.getValue(it), backupErrorText(it)) }
        assertEquals(BackupError.entries.size, BackupError.entries.map(::backupErrorText).toSet().size)
    }

    @Test fun fileDateIsCompactAsciiDigits() {
        assertEquals("20261209", backupFileDate(LocalDate.of(2026, 12, 9)))
        assertEquals("20270101", backupFileDate(LocalDate.of(2027, 1, 1)))
    }

    @Test fun fileNameFollowsTheFormat() {
        assertEquals(R.string.backup_file_name_json, backupFileNameRes(includeEpubs = false))
        assertEquals(R.string.backup_file_name_zip, backupFileNameRes(includeEpubs = true))
    }

    @Test fun restoreTypesAcceptEverySpelling() {
        assertTrue("*/*" in RESTORE_MIME_TYPES)
        assertTrue("application/json" in RESTORE_MIME_TYPES)
        assertTrue("application/zip" in RESTORE_MIME_TYPES)
    }

    @Test fun workBlocksTheOtherAction() {
        assertTrue(BackupUiState().canExport)
        assertTrue(BackupUiState().canPickRestore)
        val exporting = BackupUiState(export = ExportPhase.Busy)
        assertFalse(exporting.canPickRestore)
        val restoring = BackupUiState(restore = RestorePhase.Restoring)
        assertFalse(restoring.canExport)
        assertFalse(BackupUiState(restore = RestorePhase.Reading).canExport)
        val preview = BackupUiState(restore = RestorePhase.Preview(PREVIEW))
        assertTrue(preview.canExport)
        assertFalse(preview.canPickRestore)
        assertTrue(BackupUiState(restore = RestorePhase.Failed(BackupError.MALFORMED)).canPickRestore)
    }

    @Test fun includeEpubsDetailAlwaysMentionsTheFonts() {
        assertEquals("Fonts hint", includeEpubsDetail(sizeText = null, fontsHint = "Fonts hint"))
        assertEquals("About 12 MB\nFonts hint", includeEpubsDetail(sizeText = "About 12 MB", fontsHint = "Fonts hint"))
    }

    @Test fun fontRowsAppearOnlyWithFonts() {
        // A v1.3 preview (or a .dinle.json, which never carries font files) has no custom-font row.
        assertFalse(PREVIEW.showsFonts())
        assertFalse(PREVIEW.showsEpubs())
        assertTrue(PREVIEW.copy(fonts = 2).showsFonts())
        assertTrue(PREVIEW.copy(epubs = 1).showsEpubs())
        val summary = RestoreSummary(booksLinked = 1, booksPending = 0, bookmarksAdded = 0, sessionsAdded = 0, rulesAdded = 0)
        assertEquals(0, summary.fontsAdded)
        assertFalse(summary.showsFonts())
        assertTrue(summary.copy(fontsAdded = 1).showsFonts())
    }

    private companion object {
        val PREVIEW = RestorePreview("t", 0L, "1.3.0", 1, 0, 2, 3, 4, hasPreferences = true)
    }
}
