package app.dinle.backup

import androidx.compose.ui.text.font.FontFamily
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.dinle.core.backup.ArchiveFontFile
import app.dinle.core.backup.BackupArchiveReader
import app.dinle.core.backup.BackupArchiveWriter
import app.dinle.core.backup.BackupCustomFont
import app.dinle.core.backup.BackupReaderPreferences
import app.dinle.core.backup.Sha256
import app.dinle.data.Settings
import app.dinle.data.SettingsRepository
import app.dinle.fonts.CustomFont
import app.dinle.fonts.CustomFontRepository
import app.dinle.fonts.CustomFontValidator
import app.dinle.fonts.FontBytes
import app.dinle.fonts.FontCatalog
import app.dinle.fonts.FontImportResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** v1.4 spec §7: fonts out of the repository into a backup, and staged fonts back in through adoptVerified. */
class FontBackupTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val fontsDir: File get() = File(tmp.root, "files/fonts")
    private var now = 1_000L
    private var stores = 0

    /** The real repository over a TemporaryFolder and a file DataStore, as in CustomFontRepositoryTest. */
    private fun withRepo(probe: (File) -> Boolean = { true }, block: suspend (CustomFontRepository) -> Unit): Unit = runBlocking {
        val job = SupervisorJob()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            // One file per repository: two phones in one test must not share a DataStore file.
            File(tmp.root, "settings-${stores++}.preferences_pb")
        }
        try {
            val repo = CustomFontRepository(
                fontsDir = fontsDir,
                tempDir = File(tmp.root, "cache/font_import"),
                settings = SettingsRepository(store),
                validator = CustomFontValidator(probe),
                clock = { now++ },
                familyLoader = { FontFamily.Serif },
            )
            block(repo)
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun staged(bytes: ByteArray, ext: String = "ttf"): Pair<String, File> {
        val sha = Sha256.hex(bytes)
        val dir = File(tmp.root, "cache/restore_staging/token/fonts").apply { mkdirs() }
        return sha to File(dir, "$sha.$ext").apply { writeBytes(bytes) }
    }

    private suspend fun CustomFontRepository.importBytes(bytes: ByteArray, name: String): CustomFont =
        (importStream(open = { ByteArrayInputStream(bytes) }, displayName = name) as FontImportResult.Added).font

    @Test
    fun toBackupDropsAddedAtAndDuplicates() {
        val a = CustomFont("a".repeat(64), "Garamond", "ttf", 100, addedAt = 5)
        val b = CustomFont("b".repeat(64), "Baskerville", "otf", 200, addedAt = 6)
        assertEquals(
            listOf(BackupCustomFont(a.sha256, "Garamond", "ttf", 100), BackupCustomFont(b.sha256, "Baskerville", "otf", 200)),
            FontBackup.toBackup(listOf(a, b, a.copy(displayName = "Again"))),
        )
    }

    @Test
    fun archiveFilesSkipsAMissingFileButTheJsonStillListsIt() = withRepo { repo ->
        val kept = repo.importBytes(FontBytes.ttf(seed = 1), "Kept.ttf")
        val gone = repo.importBytes(FontBytes.otf(seed = 2), "Gone.otf")
        repo.fileFor(gone).delete()
        val fonts = repo.fontsSnapshot()
        assertEquals(listOf(ArchiveFontFile(kept.sha256, "ttf", repo.fileFor(kept))), FontBackup.archiveFiles(fonts, repo::fileFor))
        assertEquals(listOf(kept.sha256, gone.sha256), FontBackup.toBackup(fonts).map { it.sha256 })
    }

    @Test
    fun adoptCountsAddedOnlyAndUsesTheListedName() = withRepo { repo ->
        val existingBytes = FontBytes.ttf(seed = 3)
        repo.importBytes(existingBytes, "Already.ttf")
        val (newSha, newFile) = staged(FontBytes.otf(seed = 4), ext = "otf")
        val (oldSha, oldFile) = staged(existingBytes)
        val (unlistedSha, unlistedFile) = staged(FontBytes.ttf(seed = 5))
        val listed = listOf(BackupCustomFont(newSha, "Restored Serif", "otf", 64), BackupCustomFont(oldSha, "Other name", "ttf", 64))

        val added = FontBackup.adopt(mapOf(newSha to newFile, oldSha to oldFile, unlistedSha to unlistedFile), listed, repo)

        assertEquals(2, added)
        val byName = repo.fontsSnapshot().associate { it.sha256 to it.displayName }
        assertEquals("Restored Serif", byName[newSha])
        assertEquals("Already", byName[oldSha]) // AlreadyPresent keeps the phone's own row
        assertEquals("Font ${unlistedSha.take(8)}", byName[unlistedSha])
        assertTrue(File(fontsDir, "$newSha.otf").isFile)
        // adoptVerified copies: the staged files stay for the staging release to delete.
        assertTrue(newFile.isFile && oldFile.isFile && unlistedFile.isFile)
        assertEquals(setOf(newSha, oldSha, unlistedSha), FontBackup.presentShas(repo))
    }

    @Test
    fun aRejectedFontIsSkippedNotFatal() = withRepo(probe = { file -> file.length() != 99L }) { repo ->
        val (badSha, badFile) = staged(FontBytes.ttf(seed = 6, size = 99))
        val (notFontSha, notFontFile) = staged("definitely not a font".toByteArray())
        val (goodSha, goodFile) = staged(FontBytes.ttf(seed = 7))
        val missing = File(tmp.root, "gone.ttf")
        val added = FontBackup.adopt(
            linkedMapOf(badSha to badFile, notFontSha to notFontFile, "f".repeat(64) to missing, goodSha to goodFile),
            emptyList(),
            repo,
        )
        assertEquals(1, added)
        assertEquals(setOf(goodSha), FontBackup.presentShas(repo))
    }

    @Test
    fun presentShasNeedsTheFile() = withRepo { repo ->
        val font = repo.importBytes(FontBytes.ttf(seed = 8), "A.ttf")
        assertEquals(setOf(font.sha256), FontBackup.presentShas(repo))
        repo.fileFor(font).delete()
        assertEquals(emptySet<String>(), FontBackup.presentShas(repo))
    }

    /**
     * The whole zip path without Android: export the files, stage them through the archive reader, adopt them on a
     * "new phone", then resolve the restored font id (custom present → kept; a .dinle.json → Literata).
     */
    @Test
    fun zipRoundTripRestoresTheFontAndTheFontId() {
        val bytes = FontBytes.otf(seed = 9, size = 2_048)
        lateinit var exported: ByteArray
        lateinit var sha: String
        lateinit var listed: List<BackupCustomFont>
        withRepo { source ->
            val font = source.importBytes(bytes, "Vollkorn.otf")
            sha = font.sha256
            listed = FontBackup.toBackup(source.fontsSnapshot())
            val out = ByteArrayOutputStream()
            BackupArchiveWriter.write(out, "{}", emptyList(), FontBackup.archiveFiles(source.fontsSnapshot(), source::fileFor))
            exported = out.toByteArray()
        }
        fontsDir.deleteRecursively() // the other phone starts without it

        val stagingDir = File(tmp.root, "cache/restore_staging/token")
        val stagedArchive = BackupArchiveReader.read(ByteArrayInputStream(exported), stagingDir)
        assertEquals(setOf(sha), stagedArchive.fonts.keys)
        val prefs = BackupReaderPreferences(fontId = "custom:$sha")

        withRepo { target ->
            // A .dinle.json brings no file: the id cannot be drawn here, so Literata.
            assertEquals(FontCatalog.DEFAULT_ID, PreferencesBackup.applyReaderPreferences(Settings(), prefs, FontBackup.presentShas(target)).fontId)

            assertEquals(1, FontBackup.adopt(stagedArchive.fonts, listed, target))
            assertEquals("custom:$sha", PreferencesBackup.applyReaderPreferences(Settings(), prefs, FontBackup.presentShas(target)).fontId)
            assertEquals("Vollkorn", target.fontsSnapshot().single().displayName)
            assertTrue(File(fontsDir, "$sha.otf").readBytes().contentEquals(bytes))
        }
        // Releasing the token's staging dir releases the staged fonts too.
        stagingDir.deleteRecursively()
        assertFalse(File(tmp.root, "cache/restore_staging/token/fonts").exists())
    }
}
