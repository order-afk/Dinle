package app.dinle.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Audit regression (spec §7): a process killed while a restore preview waited left its staged EPUBs (up to gigabytes)
 * in cacheDir/restore_staging until the next restore. The app now removes every staging dir no live preview owns at
 * start; a live one (a preview that is still waiting) is kept.
 */
class StagingCleanupTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun staged(root: File, name: String): File =
        File(root, name).apply { mkdirs(); File(this, "a".repeat(64) + ".epub").writeBytes(ByteArray(1024)) }

    @Test
    fun `staging no live preview owns is removed, a live one is kept`() {
        val root = tmp.newFolder("restore_staging")
        staged(root, "dead-1")
        staged(root, "dead-2")
        val live = staged(root, "live")
        BackupIo.removeStagingExcept(root, setOf("live"))
        assertEquals(listOf("live"), root.list()!!.toList())
        assertTrue(File(live, "a".repeat(64) + ".epub").isFile)
    }

    @Test
    fun `at app start nothing is live, so everything goes`() {
        val root = tmp.newFolder("restore_staging")
        staged(root, "dead")
        File(root, "stray.tmp").writeText("x")
        BackupIo.removeStagingExcept(root, emptySet())
        assertEquals(emptyList<String>(), root.list()!!.toList())
    }

    @Test
    fun `a missing staging root is fine`() {
        BackupIo.removeStagingExcept(File(tmp.root, "never-made"), emptySet())
    }
}
