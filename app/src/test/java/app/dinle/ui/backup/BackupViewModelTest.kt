package app.dinle.ui.backup

import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.dinle.backup.BackupError
import app.dinle.backup.BackupService
import app.dinle.backup.ExportResult
import app.dinle.backup.ExportSummary
import app.dinle.backup.PrepareResult
import app.dinle.backup.RestorePreview
import app.dinle.backup.RestoreResult
import app.dinle.backup.RestoreSummary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackupViewModelTest {
    private class FakeService : BackupService {
        var estimate: Long = 5_000_000
        var applied: Pair<String, Boolean>? = null
        val discarded = mutableListOf<String>()
        var restoreGate: CompletableDeferred<Unit>? = null
        var exportResult: ExportResult = ExportResult.Done(ExportSummary(1, 0, 2, 3, 4, 0))
        var exportedWith: Boolean? = null

        override suspend fun estimateEpubBytes(): Long = estimate
        override suspend fun export(target: Uri, includeEpubs: Boolean): ExportResult = error("not used: tests pass no Uri")
        override suspend fun prepareRestore(source: Uri): PrepareResult = error("not used: tests pass no Uri")
        override suspend fun applyRestore(token: String, restorePreferences: Boolean): RestoreResult {
            restoreGate?.await()
            applied = token to restorePreferences
            return RestoreResult.Done(SUMMARY)
        }
        override suspend fun discard(token: String) {
            discarded += token
        }
    }

    private val service = FakeService()

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.newVm(scope: CoroutineScope = this): BackupViewModel = BackupViewModel(service, scope)

    @Test fun includeEpubsLoadsTheSizeOnce() = runTest {
        val vm = newVm()
        vm.setIncludeEpubs(true)
        advanceUntilIdle()
        assertEquals(5_000_000L, vm.state.value.epubBytes)
        service.estimate = 1
        vm.setIncludeEpubs(false)
        vm.setIncludeEpubs(true)
        advanceUntilIdle()
        assertEquals(5_000_000L, vm.state.value.epubBytes)
    }

    @Test fun exportPassesTheToggleAndReportsDone() = runTest {
        val vm = newVm()
        vm.setIncludeEpubs(true)
        vm.exportWith { include ->
            service.exportedWith = include
            service.exportResult
        }
        assertEquals(ExportPhase.Busy, vm.state.value.export)
        advanceUntilIdle()
        assertEquals(true, service.exportedWith)
        assertTrue(vm.state.value.export is ExportPhase.Done)
    }

    /**
     * Audit regression: the format came from the toggle, not from the document the user created. With the process
     * killed while the picker was open, a fresh ViewModel has the toggle off, so a .dinle.zip got plain JSON.
     */
    @Test fun exportFollowsTheCreatedDocumentsFormat() = runTest {
        val vm = newVm()
        vm.exportWith(includeEpubs = true) { include ->
            service.exportedWith = include
            service.exportResult
        }
        advanceUntilIdle()
        assertEquals(true, service.exportedWith)
        assertEquals(true, vm.state.value.includeEpubs)
    }

    @Test fun exportThatThrowsIsAnExportError() = runTest {
        val vm = newVm()
        vm.exportWith { error("disk full") }
        advanceUntilIdle()
        assertEquals(ExportPhase.Failed(BackupError.EXPORT_FAILED), vm.state.value.export)
    }

    @Test fun rejectedFileShowsItsError() = runTest {
        val vm = newVm()
        vm.prepareWith { PrepareResult.Rejected(BackupError.SCHEMA_TOO_NEW) }
        advanceUntilIdle()
        assertEquals(RestorePhase.Failed(BackupError.SCHEMA_TOO_NEW), vm.state.value.restore)
        vm.acknowledgeRestore()
        assertEquals(RestorePhase.Idle, vm.state.value.restore)
    }

    @Test fun previewThenRestoreWithPreferences() = runTest {
        val vm = newVm()
        vm.prepareWith { PrepareResult.Ready(PREVIEW) }
        advanceUntilIdle()
        assertEquals(RestorePhase.Preview(PREVIEW, restorePrefs = true), vm.state.value.restore)
        val gate = CompletableDeferred<Unit>()
        service.restoreGate = gate
        vm.confirmRestore()
        assertEquals(RestorePhase.Restoring, vm.state.value.restore)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("tok" to true, service.applied)
        assertEquals(RestorePhase.Result(SUMMARY), vm.state.value.restore)
        assertTrue(service.discarded.isEmpty())
    }

    @Test fun untickedOrMissingPreferencesAreNotRestored() = runTest {
        val vm = newVm()
        vm.prepareWith { PrepareResult.Ready(PREVIEW) }
        advanceUntilIdle()
        vm.setRestorePrefs(false)
        vm.confirmRestore()
        advanceUntilIdle()
        assertEquals("tok" to false, service.applied)

        val noPrefs = newVm()
        noPrefs.prepareWith { PrepareResult.Ready(PREVIEW.copy(token = "t2", hasPreferences = false)) }
        advanceUntilIdle()
        noPrefs.confirmRestore()
        advanceUntilIdle()
        assertEquals("t2" to false, service.applied)
    }

    @Test fun cancelAndLeaveDiscardThePreview() = runTest {
        val vm = newVm()
        vm.prepareWith { PrepareResult.Ready(PREVIEW) }
        advanceUntilIdle()
        vm.cancelPreview()
        advanceUntilIdle()
        assertEquals(listOf("tok"), service.discarded)
        assertEquals(RestorePhase.Idle, vm.state.value.restore)

        vm.prepareWith { PrepareResult.Ready(PREVIEW.copy(token = "t2")) }
        advanceUntilIdle()
        vm.leave()
        advanceUntilIdle()
        assertEquals(listOf("tok", "t2"), service.discarded)
        assertEquals(RestorePhase.Idle, vm.state.value.restore)
    }

    @Test fun clearingTheViewModelDiscardsAWaitingPreview() = runTest {
        val store = ViewModelStore()
        val vm = ViewModelProvider(store, viewModelFactory { initializer { BackupViewModel(service, this@runTest) } })[BackupViewModel::class.java]
        vm.prepareWith { PrepareResult.Ready(PREVIEW) }
        advanceUntilIdle()
        store.clear()
        advanceUntilIdle()
        assertEquals(listOf("tok"), service.discarded)
    }

    @Test fun aPreviewThatArrivesAfterClearIsDiscarded() = runTest {
        val store = ViewModelStore()
        val vm = ViewModelProvider(store, viewModelFactory { initializer { BackupViewModel(service, this@runTest) } })[BackupViewModel::class.java]
        val gate = CompletableDeferred<Unit>()
        vm.prepareWith {
            gate.await()
            PrepareResult.Ready(PREVIEW)
        }
        store.clear()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("tok"), service.discarded)
    }

    @Test fun busyBlocksASecondStart() = runTest {
        val vm = newVm()
        val gate = CompletableDeferred<Unit>()
        vm.exportWith {
            gate.await()
            service.exportResult
        }
        var second = false
        vm.prepareWith {
            second = true
            PrepareResult.Ready(PREVIEW)
        }
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(false, second)
        assertNull(service.applied)
        assertEquals(RestorePhase.Idle, vm.state.value.restore)
    }

    @Test fun fontCountsReachTheScreen() = runTest {
        val vm = newVm()
        val withFonts = PREVIEW.copy(fonts = 2)
        vm.prepareWith { PrepareResult.Ready(withFonts) }
        advanceUntilIdle()
        assertEquals(RestorePhase.Preview(withFonts, restorePrefs = true), vm.state.value.restore)
        vm.confirmRestore()
        advanceUntilIdle()
        assertEquals(RestorePhase.Result(SUMMARY), vm.state.value.restore)
        assertEquals(1, (vm.state.value.restore as RestorePhase.Result).summary.fontsAdded)

        service.exportResult = ExportResult.Done(ExportSummary(1, 0, 2, 3, 4, 0, fonts = 3))
        vm.exportWith(includeEpubs = true) { service.exportResult }
        advanceUntilIdle()
        assertEquals(3, (vm.state.value.export as ExportPhase.Done).summary.fonts)
    }

    @Test fun aFontMismatchShowsItsOwnError() = runTest {
        val vm = newVm()
        vm.prepareWith { PrepareResult.Rejected(BackupError.FONT_MISMATCH) }
        advanceUntilIdle()
        assertEquals(RestorePhase.Failed(BackupError.FONT_MISMATCH), vm.state.value.restore)
    }

    private companion object {
        val PREVIEW = RestorePreview("tok", 1_765_000_000_000L, "1.3.0", 3, 0, 5, 7, 2, hasPreferences = true)
        val SUMMARY = RestoreSummary(booksLinked = 1, booksPending = 2, bookmarksAdded = 5, sessionsAdded = 7, rulesAdded = 2, fontsAdded = 1)
    }
}
