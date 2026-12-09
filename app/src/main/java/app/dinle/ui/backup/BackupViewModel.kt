package app.dinle.ui.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.dinle.backup.BackupError
import app.dinle.backup.BackupService
import app.dinle.backup.ExportResult
import app.dinle.backup.PrepareResult
import app.dinle.backup.RestoreResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The Backup page (spec §8.1). Export, read and restore run in [workScope] (the app scope), not viewModelScope: a
 * restore must never be cancelled halfway because the page or the Activity went away, and a staged preview must be
 * discarded even after this ViewModel is cleared.
 */
class BackupViewModel(private val service: BackupService, private val workScope: CoroutineScope) : ViewModel() {
    private val _state = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    @Volatile
    private var cleared = false

    fun setIncludeEpubs(include: Boolean) {
        _state.update { it.copy(includeEpubs = include) }
        if (include && _state.value.epubBytes == null) {
            viewModelScope.launch {
                // Only a hint beside the switch: if it cannot be had, the line is simply left out.
                val bytes = guarded({ null }) { service.estimateEpubBytes() }
                _state.update { it.copy(epubBytes = bytes) }
            }
        }
    }

    /**
     * [target] is the SAF document the user just created; [includeEpubs] is its format (the launcher that made it), not
     * the toggle, which a process killed while the picker was open would have reset.
     */
    fun export(target: Uri, includeEpubs: Boolean) {
        exportWith(includeEpubs) { include -> service.export(target, include) }
    }

    /** [export] without the Uri, which plain JVM tests cannot build. Null [includeEpubs] reads the toggle. */
    internal fun exportWith(includeEpubs: Boolean? = null, run: suspend (includeEpubs: Boolean) -> ExportResult) {
        val current = _state.value
        if (!current.canExport) return
        val include = includeEpubs ?: current.includeEpubs
        _state.update { it.copy(export = ExportPhase.Busy, includeEpubs = include) }
        workScope.launch {
            val result = guarded({ ExportResult.Failed(BackupError.EXPORT_FAILED) }) { run(include) }
            _state.update {
                it.copy(
                    export = when (result) {
                        is ExportResult.Done -> ExportPhase.Done(result.summary)
                        is ExportResult.Failed -> ExportPhase.Failed(result.error)
                    },
                )
            }
        }
    }

    /** Reads and validates [source]; nothing changes until [confirmRestore]. */
    fun prepareRestore(source: Uri) {
        prepareWith { service.prepareRestore(source) }
    }

    /** [prepareRestore] without the Uri, which plain JVM tests cannot build. */
    internal fun prepareWith(run: suspend () -> PrepareResult) {
        if (!_state.value.canPickRestore) return
        _state.update { it.copy(restore = RestorePhase.Reading) }
        workScope.launch {
            val result = guarded({ PrepareResult.Rejected(BackupError.RESTORE_FAILED) }) { run() }
            when (result) {
                is PrepareResult.Ready -> {
                    // Nobody is left to answer the preview: drop the staging rather than leak it.
                    if (cleared) {
                        discard(result.preview.token)
                    } else {
                        _state.update { it.copy(restore = RestorePhase.Preview(result.preview)) }
                    }
                }
                is PrepareResult.Rejected -> _state.update { it.copy(restore = RestorePhase.Failed(result.error)) }
            }
        }
    }

    fun setRestorePrefs(restore: Boolean) {
        _state.update { s ->
            val phase = s.restore
            if (phase is RestorePhase.Preview) s.copy(restore = phase.copy(restorePrefs = restore)) else s
        }
    }

    fun cancelPreview() {
        val phase = _state.value.restore as? RestorePhase.Preview ?: return
        _state.update { it.copy(restore = RestorePhase.Idle) }
        discard(phase.preview.token)
    }

    fun confirmRestore() {
        val phase = _state.value.restore as? RestorePhase.Preview ?: return
        val withPrefs = phase.restorePrefs && phase.preview.hasPreferences
        _state.update { it.copy(restore = RestorePhase.Restoring) }
        workScope.launch {
            val result = guarded({ RestoreResult.Failed(BackupError.RESTORE_FAILED) }) {
                service.applyRestore(phase.preview.token, withPrefs)
            }
            _state.update {
                it.copy(
                    restore = when (result) {
                        is RestoreResult.Done -> RestorePhase.Result(result.summary)
                        is RestoreResult.Failed -> RestorePhase.Failed(result.error)
                    },
                )
            }
        }
    }

    /** "Done" on the summary, or dismissing an error. */
    fun acknowledgeRestore() {
        _state.update {
            if (it.restore is RestorePhase.Result || it.restore is RestorePhase.Failed) it.copy(restore = RestorePhase.Idle) else it
        }
    }

    /**
     * The page is left (back): a waiting preview is dropped and finished outcomes are cleared, so the next visit starts
     * fresh. Work still running is kept and reports when it ends.
     */
    fun leave() {
        cancelPreview()
        _state.update { s ->
            s.copy(
                export = if (s.export == ExportPhase.Busy) s.export else ExportPhase.Idle,
                restore = if (s.restore is RestorePhase.Result || s.restore is RestorePhase.Failed) RestorePhase.Idle else s.restore,
            )
        }
    }

    override fun onCleared() {
        cleared = true
        (_state.value.restore as? RestorePhase.Preview)?.let { discard(it.preview.token) }
    }

    private fun discard(token: String) {
        workScope.launch { guarded({ }) { service.discard(token) } }
    }

    /** A thrown error becomes [fallback]; cancellation still propagates. */
    private suspend fun <T> guarded(fallback: () -> T, block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        fallback()
    }
}
