package app.dinle.fonts

import androidx.compose.ui.text.font.FontFamily
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.dinle.core.backup.Sha256
import app.dinle.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException

/** v1.4 spec §4.2: import, dedupe, delete, the atomic index and restore adoption. */
class CustomFontRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val fontsDir: File get() = File(tmp.root, "files/fonts")
    private val tempDir: File get() = File(tmp.root, "cache/font_import")
    private var now = 1_000L

    private class Env(val repo: CustomFontRepository, val settings: SettingsRepository)

    /** One DataStore per test file, closed afterwards (as in SettingsRepositoryTest). */
    private fun withRepo(probe: (File) -> Boolean = { true }, block: suspend Env.() -> Unit): Unit = runBlocking {
        val job = SupervisorJob()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            File(tmp.root, "settings.preferences_pb")
        }
        try {
            val settings = SettingsRepository(store)
            Env(newRepo(settings, probe), settings).block()
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun newRepo(settings: SettingsRepository, probe: (File) -> Boolean = { true }) = CustomFontRepository(
        fontsDir = fontsDir,
        tempDir = tempDir,
        settings = settings,
        validator = CustomFontValidator(probe),
        clock = { now++ },
        familyLoader = { FontFamily.Serif },
    )

    private suspend fun CustomFontRepository.importBytes(bytes: ByteArray, name: String? = "Garamond.ttf"): FontImportResult =
        importStream(open = { ByteArrayInputStream(bytes) }, displayName = name)

    private fun indexText(): String = File(fontsDir, "index.json").readText()

    @Test
    fun importAddsTheFileAndAnIndexRow() = withRepo {
        val bytes = FontBytes.ttf(seed = 1)
        val font = (repo.importBytes(bytes, "  Garamond Premier.ttf ") as FontImportResult.Added).font
        val sha = Sha256.hex(bytes)
        assertEquals(CustomFont(sha, "Garamond Premier", "ttf", bytes.size.toLong(), 1_000L), font)
        assertEquals("custom:$sha", font.id)
        assertEquals(File(fontsDir, "$sha.ttf"), repo.fileFor(font))
        assertTrue(repo.fileFor(font).readBytes().contentEquals(bytes))
        assertEquals(listOf(font), repo.fonts.value)
        assertEquals(listOf(font), repo.fontsSnapshot())
        assertEquals(
            """{"fonts":[{"addedAt":1000,"byteSize":64,"displayName":"Garamond Premier","ext":"ttf","sha256":"$sha"}],"version":1}""",
            indexText(),
        )
        assertTrue(tempDir.list().orEmpty().isEmpty())
        assertFalse(File(fontsDir, "index.json.tmp").exists())
    }

    @Test
    fun otfExtensionComesFromTheMagicNotTheName() = withRepo {
        val font = (repo.importBytes(FontBytes.otf(seed = 2), "looks-like.ttf") as FontImportResult.Added).font
        assertEquals("otf", font.ext)
        assertTrue(File(fontsDir, "${font.sha256}.otf").isFile)
    }

    @Test
    fun reimportingTheSameBytesIsAlreadyPresent() = withRepo {
        val bytes = FontBytes.ttf(seed = 3)
        val first = (repo.importBytes(bytes, "A.ttf") as FontImportResult.Added).font
        assertEquals(FontImportResult.AlreadyPresent(first), repo.importBytes(bytes, "B.ttf"))
        assertEquals(listOf(first), repo.fonts.value)
        assertEquals(listOf("${first.sha256}.ttf", "index.json"), fontsDir.list()!!.sorted())
        assertTrue(tempDir.list().orEmpty().isEmpty())
    }

    @Test
    fun displayNameFallsBackAndIsCut() = withRepo {
        val blank = (repo.importBytes(FontBytes.ttf(seed = 4), "   ") as FontImportResult.Added).font
        assertEquals("Font ${blank.sha256.take(8)}", blank.displayName)
        val none = (repo.importBytes(FontBytes.ttf(seed = 5), null) as FontImportResult.Added).font
        assertEquals("Font ${none.sha256.take(8)}", none.displayName)
        val long = (repo.importBytes(FontBytes.ttf(seed = 6), "x".repeat(100) + ".otf") as FontImportResult.Added).font
        assertEquals("x".repeat(64), long.displayName)
        assertEquals(listOf(blank, none, long), repo.fonts.value) // ordered by addedAt
    }

    @Test
    fun rejectionsStoreNothing() = withRepo(probe = { false }) {
        assertEquals(FontImportResult.Rejected(FontRejection.UNREADABLE), repo.importBytes(FontBytes.ttf()))
        assertEquals(FontImportResult.Rejected(FontRejection.NOT_A_FONT), repo.importBytes(ByteArray(100)))
        assertEquals(emptyList<CustomFont>(), repo.fonts.value)
        assertFalse(File(fontsDir, "index.json").exists())
        assertTrue(tempDir.list().orEmpty().isEmpty())
    }

    @Test
    fun aDocumentThatCannotBeOpenedIsUnreadable() = withRepo {
        val result = repo.importStream(open = { throw FileNotFoundException("revoked") }, displayName = "x.ttf")
        assertEquals(FontImportResult.Rejected(FontRejection.UNREADABLE), result)
    }

    @Test
    fun deleteRemovesTheFileAndTheRow() = withRepo {
        val keep = (repo.importBytes(FontBytes.ttf(seed = 7), "Keep.ttf") as FontImportResult.Added).font
        val gone = (repo.importBytes(FontBytes.ttf(seed = 8), "Gone.ttf") as FontImportResult.Added).font
        settings.update { it.copy(fontId = keep.id) }
        repo.delete(gone.sha256)
        assertFalse(repo.fileFor(gone).exists())
        assertTrue(repo.fileFor(keep).isFile)
        assertEquals(listOf(keep), repo.fonts.value)
        assertFalse(indexText().contains(gone.sha256))
        assertEquals(keep.id, settings.settings.first().fontId) // another font in use: left alone
    }

    @Test
    fun deletingTheActiveFontResetsTheReaderToLiterata() = withRepo {
        val font = (repo.importBytes(FontBytes.ttf(seed = 9)) as FontImportResult.Added).font
        settings.update { it.copy(fontId = font.id) }
        repo.delete(font.sha256)
        assertEquals(FontCatalog.DEFAULT_ID, settings.settings.first().fontId)
        assertEquals(emptyList<CustomFont>(), repo.fonts.value)
        assertSame(FontCatalog.default, resolveReaderFont(font.id, repo.fonts.value, repo::loadFamily))
    }

    @Test
    fun indexSurvivesANewRepository() = withRepo {
        val a = (repo.importBytes(FontBytes.ttf(seed = 10), "A.ttf") as FontImportResult.Added).font
        val b = (repo.importBytes(FontBytes.otf(seed = 11), "B.otf") as FontImportResult.Added).font
        assertEquals(listOf(a, b), newRepo(settings).fonts.value)
    }

    @Test
    fun aCorruptIndexReadsAsEmptyAndIsRebuiltOnWrite() = withRepo {
        fontsDir.mkdirs()
        File(fontsDir, "index.json").writeText("{\"fonts\":[{\"sha256\":")
        assertEquals(emptyList<CustomFont>(), repo.fonts.value)
        val font = (repo.importBytes(FontBytes.ttf(seed = 12)) as FontImportResult.Added).font
        assertEquals(listOf(font), newRepo(settings).fonts.value)
    }

    @Test
    fun rowsWithoutTheirFileAndMalformedRowsAreDropped() = withRepo {
        val present = "1".repeat(64)
        val missing = "2".repeat(64)
        fontsDir.mkdirs()
        File(fontsDir, "$present.otf").writeBytes(FontBytes.otf())
        File(fontsDir, "index.json").writeText(
            """{"fonts":[""" +
                """{"addedAt":5,"byteSize":64,"displayName":"Here","ext":"otf","sha256":"$present"},""" +
                """{"addedAt":6,"byteSize":64,"displayName":"Gone","ext":"ttf","sha256":"$missing"},""" +
                """{"addedAt":7,"byteSize":64,"displayName":"Bad","ext":"woff","sha256":"$present"},""" +
                """{"addedAt":8,"byteSize":64,"displayName":"Bad","ext":"ttf","sha256":"../../etc"}""" +
                """],"version":1}""",
        )
        assertEquals(listOf(CustomFont(present, "Here", "otf", 64L, 5L)), repo.fonts.value)
    }

    @Test
    fun aFileWithoutARowIsIgnored() = withRepo {
        fontsDir.mkdirs()
        File(fontsDir, "${"3".repeat(64)}.ttf").writeBytes(FontBytes.ttf())
        assertEquals(emptyList<CustomFont>(), repo.fonts.value)
    }

    @Test
    fun adoptVerifiedCopiesAStagedFontAndKeepsTheSource() = withRepo {
        val bytes = FontBytes.otf(seed = 13)
        val staged = tmp.newFile("staged.otf").apply { writeBytes(bytes) }
        val font = (repo.adoptVerified(staged, "Restored.Name", addedAt = 42L) as FontImportResult.Added).font
        assertEquals(CustomFont(Sha256.hex(bytes), "Restored.Name", "otf", bytes.size.toLong(), 42L), font)
        assertTrue(repo.fileFor(font).readBytes().contentEquals(bytes))
        assertTrue(staged.isFile) // the restore owns its staging and releases it
        assertEquals(listOf(font), repo.fonts.value)
        assertTrue(indexText().contains("\"addedAt\":42"))
    }

    @Test
    fun adoptVerifiedDedupesAndUsesTheClockWithoutAddedAt() = withRepo {
        val bytes = FontBytes.ttf(seed = 14)
        val imported = (repo.importBytes(bytes, "Mine.ttf") as FontImportResult.Added).font
        val staged = tmp.newFile("same.ttf").apply { writeBytes(bytes) }
        assertEquals(FontImportResult.AlreadyPresent(imported), repo.adoptVerified(staged, "Other"))
        val fresh = tmp.newFile("fresh.ttf").apply { writeBytes(FontBytes.ttf(seed = 15)) }
        val added = (repo.adoptVerified(fresh, "") as FontImportResult.Added).font
        assertEquals(1_001L, added.addedAt)
        assertEquals("Font ${added.sha256.take(8)}", added.displayName)
    }

    @Test
    fun adoptVerifiedRejectsWhatTheValidatorRejects() = withRepo(probe = { false }) {
        val staged = tmp.newFile("bad.ttf").apply { writeBytes(FontBytes.ttf()) }
        assertEquals(FontImportResult.Rejected(FontRejection.UNREADABLE), repo.adoptVerified(staged, "Bad"))
        val notFont = tmp.newFile("zip.ttf").apply { writeBytes(ByteArray(64) { 0x50 }) }
        assertEquals(FontImportResult.Rejected(FontRejection.NOT_A_FONT), repo.adoptVerified(notFont, "Zip"))
        val absent = File(tmp.root, "absent.ttf")
        assertEquals(FontImportResult.Rejected(FontRejection.UNREADABLE), repo.adoptVerified(absent, "Absent"))
        assertEquals(emptyList<CustomFont>(), repo.fonts.value)
        assertFalse(fontsDir.exists() && fontsDir.list().orEmpty().isNotEmpty())
    }

    @Test
    fun atomicWriteLeavesNoTempIndex() = withRepo {
        repeat(3) { repo.importBytes(FontBytes.ttf(seed = 20 + it), "F$it.ttf") }
        repo.delete(repo.fonts.value.first().sha256)
        assertFalse(File(fontsDir, "index.json.tmp").exists())
        assertEquals(2, newRepo(settings).fonts.value.size)
    }

    @Test
    fun cleanTempEmptiesTheImportStaging() = withRepo {
        tempDir.mkdirs()
        File(tempDir, "font-123.part").writeBytes(ByteArray(10))
        File(tempDir, "nested").mkdirs()
        repo.cleanTemp()
        assertTrue(tempDir.list().orEmpty().isEmpty())
    }

    @Test
    fun loadFamilyNeedsTheFile() = withRepo {
        val font = (repo.importBytes(FontBytes.ttf(seed = 30)) as FontImportResult.Added).font
        assertSame(FontFamily.Serif, repo.loadFamily(font))
        repo.fileFor(font).delete()
        assertNull(repo.loadFamily(font.copy(sha256 = "f".repeat(64))))
    }
}
