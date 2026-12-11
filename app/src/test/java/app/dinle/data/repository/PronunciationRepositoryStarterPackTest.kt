package app.dinle.data.repository

import app.dinle.core.model.BookId
import app.dinle.core.model.BookLanguage
import app.dinle.core.text.StarterPronunciationPacks
import app.dinle.data.db.PronunciationRuleEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.4.1 §3.3: importing a starter pack adds only what is missing and never touches an existing rule. */
class PronunciationRepositoryStarterPackTest {
    private val tr = StarterPronunciationPacks.turkish
    private val en = StarterPronunciationPacks.english

    private fun global(language: String, source: String, replacement: String, caseSensitive: Boolean = false, enabled: Boolean = true) =
        PronunciationRuleEntity(
            bookId = null, language = language, sourceText = source, replacementText = replacement,
            caseSensitive = caseSensitive, enabled = enabled, createdAtEpochMs = 1L,
        )

    @Test
    fun `a clean import adds every rule as an enabled global rule of the pack's language`() = runTest {
        val dao = FakePronunciationRuleDao()
        val repo = PronunciationRepository(dao, backgroundScope, clock = { 42L })

        assertEquals(StarterPackImportResult(addedCount = 10, skippedCount = 0), repo.importStarterPack(tr))

        val rows = dao.rows.value
        assertEquals(tr.rules.map { it.source }, rows.map { it.sourceText })
        assertEquals(tr.rules.map { it.replacement }, rows.map { it.replacementText })
        assertTrue(rows.all { it.bookId == null && it.language == "tr" && it.enabled && it.createdAtEpochMs == 42L })
        assertEquals(listOf("sn.", "haz."), rows.filter { it.caseSensitive }.map { it.sourceText })
        // One batch insert inside the DAO's transaction; nothing else written.
        assertEquals(listOf("insertAll(10)"), dao.writes)
    }

    @Test
    fun `importing twice adds nothing the second time`() = runTest {
        val dao = FakePronunciationRuleDao()
        val repo = PronunciationRepository(dao, backgroundScope)
        repo.importStarterPack(en)
        val before = dao.rows.value

        assertEquals(StarterPackImportResult(addedCount = 0, skippedCount = 8), repo.importStarterPack(en))
        assertEquals(before, dao.rows.value)
        assertEquals(listOf("insertAll(8)"), dao.writes)
    }

    @Test
    fun `edited and disabled rules with the same source are kept exactly as they are`() = runTest {
        val edited = listOf(
            global("tr", "vb.", "ve bunun gibi"),
            global("tr", "BKZ.", "bakın", caseSensitive = true),
            global("tr", "ör.", "örnek olarak", enabled = false),
        )
        val dao = FakePronunciationRuleDao(edited)
        val repo = PronunciationRepository(dao, backgroundScope)
        val existing = dao.rows.value

        assertEquals(StarterPackImportResult(addedCount = 7, skippedCount = 3), repo.importStarterPack(tr))
        assertEquals(existing, dao.rows.value.take(3))
        assertEquals(10, dao.rows.value.size)
        assertTrue("no update, merge or delete", dao.writes.none { it == "update" || it == "delete" || it == "setEnabled" })
    }

    @Test
    fun `sources match after NFC, trimming and Turkish case folding`() = runTest {
        val dao = FakePronunciationRuleDao(
            listOf(
                global("tr", " çev. ", "çevirmen"), // decomposed ç, padded
                global("tr", "YY.", "yüzyıl"),
                global("tr", "DK.", "dakika", caseSensitive = true),
            ),
        )
        val repo = PronunciationRepository(dao, backgroundScope)

        assertEquals(StarterPackImportResult(addedCount = 7, skippedCount = 3), repo.importStarterPack(tr))
        assertEquals(0, PronunciationRepository.missingCount(tr, dao.rows.value))
    }

    @Test
    fun `book rules and the other language's global rules do not count`() = runTest {
        val dao = FakePronunciationRuleDao(
            listOf(
                PronunciationRuleEntity(
                    bookId = "book000000000000", language = "tr", sourceText = "vb.", replacementText = "ve benzeri",
                    createdAtEpochMs = 1L,
                ),
                global("en", "vs.", "versus"),
            ),
        )
        val repo = PronunciationRepository(dao, backgroundScope)

        assertEquals(StarterPackImportResult(addedCount = 10, skippedCount = 0), repo.importStarterPack(tr))
        assertEquals(StarterPackImportResult(addedCount = 7, skippedCount = 1), repo.importStarterPack(en))
    }

    @Test
    fun `missing counts follow the rules in the dictionary`() = runTest {
        val dao = FakePronunciationRuleDao(listOf(global("en", "E.G.", "for instance"), global("en", "cf.", "compare")))
        assertEquals(6, PronunciationRepository.missingCount(en, dao.rows.value))
        assertEquals(10, PronunciationRepository.missingCount(tr, dao.rows.value))

        PronunciationRepository(dao, backgroundScope).importStarterPack(en)
        assertEquals(0, PronunciationRepository.missingCount(en, dao.rows.value))
        assertEquals("for instance", dao.rows.value.first { it.sourceText == "E.G." }.replacementText)
    }

    @Test
    fun `imported rules reach the playback replacer`() = runTest {
        val dao = FakePronunciationRuleDao()
        val repo = PronunciationRepository(dao, backgroundScope)
        repo.importStarterPack(tr)
        testScheduler.advanceUntilIdle()

        val replacer = repo.replacerFor(BookId("book000000000000"), BookLanguage.TR)
        assertEquals("Ayrıntılar için bakınız Bölüm 2", replacer.apply("Ayrıntılar için bkz. Bölüm 2"))
    }
}
