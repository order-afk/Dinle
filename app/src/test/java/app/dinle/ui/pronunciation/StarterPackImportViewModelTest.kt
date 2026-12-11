package app.dinle.ui.pronunciation

import app.dinle.R
import app.dinle.core.model.Book
import app.dinle.core.model.BookLanguage
import app.dinle.core.text.StarterPronunciationPacks
import app.dinle.core.tts.EngineProfile
import app.dinle.core.tts.PlaybackState
import app.dinle.core.tts.SynthesisParams
import app.dinle.core.tts.TtsEngine
import app.dinle.data.db.PronunciationRuleEntity
import app.dinle.data.repository.FakePronunciationRuleDao
import app.dinle.data.repository.PronunciationRepository
import app.dinle.data.repository.StarterPackImportResult
import app.dinle.playback.EngineHost
import app.dinle.tts.SpeechPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** v1.4.1 §3.4: the dictionary screen's import action, its snackbar text and the packs' "All added" status. */
@OptIn(ExperimentalCoroutinesApi::class)
class StarterPackImportViewModelTest {
    private object NoEngine : EngineHost {
        override suspend fun acquire(profile: EngineProfile): TtsEngine = error("not used")
        override suspend fun synthesize(profile: EngineProfile, text: String, params: SynthesisParams, isCancelled: () -> Boolean): ShortArray? =
            error("not used")
        override suspend fun release() = Unit
    }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(dao: FakePronunciationRuleDao): PronunciationViewModel {
        val preview = SpeechPreview(NoEngine, emptyFlow(), emptyFlow(), MutableStateFlow(PlaybackState()))
        // Unconfined: the repository's table snapshot follows each write at once (advanceUntilIdle skips background work).
        val repository = PronunciationRepository(dao, backgroundScope + UnconfinedTestDispatcher(testScheduler))
        return PronunciationViewModel(repository, flowOf(emptyList<Book>()), preview)
    }

    @Test
    fun `notice text follows the import result`() {
        assertEquals(
            NoticeText.Counted(R.plurals.pron_pack_added, 10, listOf(10)),
            starterPackNotice(StarterPackImportResult(addedCount = 10, skippedCount = 0)),
        )
        assertEquals(
            NoticeText.Counted(R.plurals.pron_pack_added_kept, 1, listOf(1, 7)),
            starterPackNotice(StarterPackImportResult(addedCount = 1, skippedCount = 7)),
        )
        assertEquals(
            NoticeText.Plain(R.string.pron_pack_all_present),
            starterPackNotice(StarterPackImportResult(addedCount = 0, skippedCount = 8)),
        )
    }

    @Test
    fun `importing shows the added count, then that everything is already there`() = runTest {
        val vm = viewModel(FakePronunciationRuleDao())

        vm.importStarterPack(StarterPronunciationPacks.turkish)
        advanceUntilIdle()
        val first = vm.notice.value!!
        assertEquals(NoticeText.Counted(R.plurals.pron_pack_added, 10, listOf(10)), first.text)
        vm.noticeShown(first)

        vm.importStarterPack(StarterPronunciationPacks.turkish)
        advanceUntilIdle()
        assertEquals(NoticeText.Plain(R.string.pron_pack_all_present), vm.notice.value!!.text)
    }

    @Test
    fun `a partial import reports the rules it kept`() = runTest {
        val kept = PronunciationRuleEntity(
            bookId = null, language = BookLanguage.EN.tag, sourceText = "etc.", replacementText = "and so forth",
            createdAtEpochMs = 1L,
        )
        val dao = FakePronunciationRuleDao(listOf(kept))
        val vm = viewModel(dao)

        vm.importStarterPack(StarterPronunciationPacks.english)
        advanceUntilIdle()
        assertEquals(NoticeText.Counted(R.plurals.pron_pack_added_kept, 7, listOf(7, 1)), vm.notice.value!!.text)
        assertEquals("and so forth", dao.rows.value.single { it.sourceText == "etc." }.replacementText)
    }

    @Test
    fun `pack status turns to all added once imported`() = runTest {
        val vm = viewModel(FakePronunciationRuleDao())
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()
        assertEquals(listOf(10, 8), vm.state.value.starterPacks.map { it.missing })

        vm.importStarterPack(StarterPronunciationPacks.english)
        advanceUntilIdle()
        val packs = vm.state.value.starterPacks
        assertEquals(listOf(false, true), packs.map { it.allAdded })
        assertEquals(listOf(10, 8), packs.map { it.total })
    }
}
