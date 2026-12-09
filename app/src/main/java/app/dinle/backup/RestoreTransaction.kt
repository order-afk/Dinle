package app.dinle.backup

import androidx.room.withTransaction
import app.dinle.core.backup.BackupData
import app.dinle.core.backup.BackupMerge
import app.dinle.core.backup.MergePlan
import app.dinle.data.db.DinleDatabase

/** The merge's outcome: what was planned and what was written. */
data class MergeOutcome(val plan: MergePlan, val counts: AppliedCounts)

/**
 * Spec §6: snapshot, plan and apply in ONE Room transaction, so nothing can change between reading this phone's rows
 * and writing the merge, and any exception rolls every table back. [writer] is swappable for the rollback test.
 */
class RestoreTransaction(
    private val database: DinleDatabase,
    private val writer: (DinleDatabase) -> RestoreWriter = { RoomRestoreWriter(it.backupDao()) },
) {
    suspend fun merge(incoming: BackupData): MergeOutcome = database.withTransaction {
        val local = BackupSnapshot.toLocalSnapshot(database.backupDao().readRows())
        val plan = BackupMerge.plan(local, incoming)
        MergeOutcome(plan, PlanApplier.apply(plan, writer(database)))
    }
}
