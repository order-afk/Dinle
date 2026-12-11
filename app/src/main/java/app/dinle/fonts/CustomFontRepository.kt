package app.dinle.fonts

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import app.dinle.data.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap

/**
 * v1.4 spec §4.2: imported fonts live in [fontsDir] as `<sha256>.<ext>`, listed by `index.json`. Every change runs on
 * [io] under one [Mutex], so an import, a delete and a restore never interleave their file and index writes.
 */
class CustomFontRepository(
    private val fontsDir: File,
    private val tempDir: File,
    private val settings: SettingsRepository,
    private val validator: CustomFontValidator,
    private val clock: () -> Long = System::currentTimeMillis,
    private val familyLoader: (File) -> FontFamily = { file -> FontFamily(Font(file)) },
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val index = CustomFontIndex(fontsDir)
    private val mutex = Mutex()
    private val loadLock = Any()

    @Volatile
    private var loaded = false
    private val state = MutableStateFlow<List<CustomFont>>(emptyList())
    private val families = ConcurrentHashMap<String, FontFamily>()

    /**
     * The imported fonts, oldest first. The index is read on first access: it is a few hundred bytes, and reading it
     * at once means a reader opened with a custom font never draws one frame in the fallback face.
     */
    val fonts: StateFlow<List<CustomFont>>
        get() {
            ensureLoaded()
            return state.asStateFlow()
        }

    /** Reads the index off the main thread ahead of the first [fonts] access. */
    suspend fun load() {
        withContext(io) { ensureLoaded() }
    }

    /** The current list, for backup export. */
    fun fontsSnapshot(): List<CustomFont> {
        ensureLoaded()
        return state.value
    }

    fun fileFor(font: CustomFont): File = File(fontsDir, font.fileName)

    /** The font's family, cached per file; null when the file is gone. Callers catch load failures (the resolver does). */
    fun loadFamily(font: CustomFont): FontFamily? {
        val file = fileFor(font)
        if (!file.isFile) return null
        return families.getOrPut(font.sha256) { familyLoader(file) }
    }

    /** SAF import: the provider's display name, then the bytes through [importStream]. */
    suspend fun import(uri: Uri, resolver: ContentResolver): FontImportResult = withContext(io) {
        val name = displayName(uri, resolver)
        importStream(open = { resolver.openInputStream(uri) ?: throw FileNotFoundException("no stream for $uri") }, displayName = name)
    }

    /** Validates the bytes [open] yields and stores them; [displayName] is the document name, extension included. */
    suspend fun importStream(open: () -> InputStream, displayName: String?): FontImportResult = withContext(io) {
        mutex.withLock {
            ensureLoaded()
            val validation = try {
                open().use { validator.validate(it, tempDir) }
            } catch (e: IOException) {
                Log.w(TAG, "font import could not read the document: ${e.message}")
                FontValidation.Invalid(FontRejection.UNREADABLE)
            } catch (e: SecurityException) {
                Log.w(TAG, "font import lost access to the document: ${e.message}")
                FontValidation.Invalid(FontRejection.UNREADABLE)
            }
            store(validation) { sha -> CustomFont.displayNameFrom(displayName, sha) to clock() }
        }
    }

    /**
     * Restore (v1.4 spec §7.2): runs the full validator (size, magic, load test) on a staged [source], which is copied
     * and left in place for its owner to release. Deduplicated by SHA-256 like an import.
     */
    suspend fun adoptVerified(source: File, displayName: String, addedAt: Long? = null): FontImportResult = withContext(io) {
        mutex.withLock {
            ensureLoaded()
            val validation = try {
                source.inputStream().use { validator.validate(it, tempDir) }
            } catch (e: IOException) {
                Log.w(TAG, "restored font unreadable: ${e.message}")
                FontValidation.Invalid(FontRejection.UNREADABLE)
            }
            store(validation) { sha -> CustomFont.cleanName(displayName, sha) to (addedAt ?: clock()) }
        }
    }

    /**
     * Removes the font's index row and file. If it is the reader's font, the setting goes back to Literata first, so
     * the reader never resolves an id whose file has just disappeared.
     */
    suspend fun delete(sha256: String) {
        withContext(io) {
            mutex.withLock {
                ensureLoaded()
                val id = "${CustomFont.CUSTOM_PREFIX}$sha256"
                settings.update { s -> if (s.fontId == id) s.copy(fontId = FontCatalog.DEFAULT_ID) else s }
                val current = state.value
                val gone = current.filter { it.sha256 == sha256 }
                if (gone.isNotEmpty()) {
                    val remaining = current - gone.toSet()
                    try {
                        index.write(remaining)
                    } catch (e: IOException) {
                        // Still delete the file: on the next load a row without its file is dropped anyway.
                        Log.w(TAG, "font index not rewritten on delete: ${e.message}")
                    }
                    state.value = remaining
                }
                families.remove(sha256)
                gone.forEach { fileFor(it).delete() }
                // A file without a row (an interrupted import) is removed too: the sha names it either way.
                listOf("ttf", "otf").forEach { File(fontsDir, "$sha256.$it").delete() }
            }
        }
    }

    /** Empties the import staging directory: an import killed mid-copy leaves a partial file there. */
    suspend fun cleanTemp() {
        withContext(io) {
            mutex.withLock { tempDir.listFiles().orEmpty().forEach { it.deleteRecursively() } }
        }
    }

    private fun store(validation: FontValidation, meta: (String) -> Pair<String, Long>): FontImportResult {
        val valid = when (validation) {
            is FontValidation.Invalid -> return FontImportResult.Rejected(validation.reason)
            is FontValidation.Valid -> validation
        }
        val current = state.value
        val existing = current.firstOrNull { it.sha256 == valid.sha256 }
        if (existing != null && fileFor(existing).isFile) {
            valid.tempFile.delete()
            return FontImportResult.AlreadyPresent(existing)
        }
        val (name, addedAt) = meta(valid.sha256)
        val font = CustomFont(valid.sha256, name, valid.ext, valid.byteSize, addedAt)
        val target = fileFor(font)
        return try {
            fontsDir.mkdirs()
            moveInto(valid.tempFile, target)
            val updated = (current.filterNot { it.sha256 == font.sha256 } + font).sortedBy { it.addedAt }
            index.write(updated)
            state.value = updated
            FontImportResult.Added(font)
        } catch (e: IOException) {
            Log.w(TAG, "could not store font: ${e.message}")
            valid.tempFile.delete()
            if (existing == null) target.delete()
            FontImportResult.Rejected(FontRejection.UNREADABLE)
        }
    }

    private fun moveInto(temp: File, target: File) {
        if (temp.renameTo(target)) return
        // cacheDir and filesDir can sit on different mounts, where rename fails.
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(loadLock) {
            if (loaded) return
            state.value = index.read()
            loaded = true
        }
    }

    private fun displayName(uri: Uri, resolver: ContentResolver): String? = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) {
        // A provider without the column still yields usable bytes; the name falls back.
        Log.w(TAG, "no display name for the font document: ${e.message}")
        null
    }

    private companion object {
        const val TAG = "CustomFontRepository"
    }
}
