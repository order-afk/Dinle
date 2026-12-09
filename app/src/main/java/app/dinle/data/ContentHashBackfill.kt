package app.dinle.data

import android.util.Log
import app.dinle.core.backup.BackupFormat
import app.dinle.core.backup.Sha256
import app.dinle.core.model.BookId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * v1.3 spec §3.2: books imported before v1.3 have no contentHash. This hashes their EPUB copies (streamed, 64 KB
 * buffer) so a backup can name them. Runs at app start and at the start of every export; the mutex makes a second
 * caller wait for the first, which then finds nothing left to do.
 */
class ContentHashBackfill(private val books: BookRepository) {
    private val mutex = Mutex()

    /** Returns how many books got a hash. A missing or unreadable file is skipped (logged), never thrown. */
    suspend fun run(): Int = mutex.withLock {
        withContext(Dispatchers.IO) {
            var hashed = 0
            for (row in books.booksNeedingHash()) {
                val hash = hashOf(row.id, row.filePath) ?: continue
                // BookId is the hash's first 16 chars (PLAN §2.2); a mismatch means the copy changed on disk.
                if (BackupFormat.bookIdFor(hash) != row.id) Log.w(TAG, "hash of ${row.id} does not start with its id")
                books.setContentHash(BookId(row.id), hash)
                hashed++
            }
            hashed
        }
    }

    private fun hashOf(id: String, path: String): String? {
        val file = path.takeIf { it.isNotEmpty() }?.let(::File)
        if (file == null || !file.isFile) {
            Log.w(TAG, "no EPUB for $id; not hashed")
            return null
        }
        return try {
            file.inputStream().use(Sha256::hex)
        } catch (e: IOException) {
            Log.w(TAG, "cannot read EPUB for $id; not hashed", e)
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "cannot read EPUB for $id; not hashed", e)
            null
        }
    }

    private companion object {
        const val TAG = "ContentHashBackfill"
    }
}
