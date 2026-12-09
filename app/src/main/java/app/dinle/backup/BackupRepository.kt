package app.dinle.backup

import android.net.Uri

/** Placeholder so Wave 2's screen compiles against [BackupService]; Subagent D replaces this file entirely. */
class BackupRepository : BackupService {
    override suspend fun estimateEpubBytes(): Long = TODO("Wave 2 D")
    override suspend fun export(target: Uri, includeEpubs: Boolean): ExportResult = TODO("Wave 2 D")
    override suspend fun prepareRestore(source: Uri): PrepareResult = TODO("Wave 2 D")
    override suspend fun applyRestore(token: String, restorePreferences: Boolean): RestoreResult = TODO("Wave 2 D")
    override suspend fun discard(token: String): Unit = TODO("Wave 2 D")
}
