package app.dinle.fonts

import android.util.Log
import app.dinle.core.backup.BackupJson
import app.dinle.core.backup.JsonArray
import app.dinle.core.backup.JsonNumber
import app.dinle.core.backup.JsonObject
import app.dinle.core.backup.JsonString
import app.dinle.core.backup.JsonValue
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * v1.4 spec §4.2: `fontsDir/index.json`, written canonically by `BackupJson`:
 * `{"fonts":[{"addedAt":…,"byteSize":…,"displayName":"…","ext":"ttf","sha256":"…"}],"version":1}`.
 * Not thread-safe on its own: [CustomFontRepository] serializes every call.
 */
class CustomFontIndex(private val fontsDir: File) {
    val file: File get() = File(fontsDir, FILE_NAME)
    private val tempFile: File get() = File(fontsDir, "$FILE_NAME.tmp")

    /**
     * The listed fonts whose file is present. An unreadable or corrupt index reads as empty (the next write replaces
     * it) and a malformed row is skipped: the reader must never fail to open because of this file.
     */
    fun read(): List<CustomFont> {
        val f = file
        if (!f.isFile) return emptyList()
        val rows = try {
            decode(BackupJson.parse(f.readText(Charsets.UTF_8)))
        } catch (e: Exception) {
            Log.w(TAG, "font index unreadable, treated as empty: ${e.message}")
            return emptyList()
        }
        return rows.filter { File(fontsDir, it.fileName).isFile }.distinctBy { it.sha256 }.sortedBy { it.addedAt }
    }

    /** Atomic: the whole index goes to `index.json.tmp`, which then replaces `index.json`. */
    fun write(fonts: List<CustomFont>) {
        fontsDir.mkdirs()
        val tmp = tempFile
        tmp.writeText(BackupJson.write(encode(fonts)), Charsets.UTF_8)
        val target = file
        if (!tmp.renameTo(target)) {
            // renameTo does not replace an existing file on every filesystem.
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (e: Exception) {
                tmp.delete()
                throw IOException("could not replace ${target.name}", e)
            }
        }
    }

    private fun encode(fonts: List<CustomFont>): JsonValue = JsonObject(
        mapOf(
            "fonts" to JsonArray(
                fonts.map { f ->
                    JsonObject(
                        mapOf(
                            "addedAt" to BackupJson.number(f.addedAt),
                            "byteSize" to BackupJson.number(f.byteSize),
                            "displayName" to JsonString(f.displayName),
                            "ext" to JsonString(f.ext),
                            "sha256" to JsonString(f.sha256),
                        ),
                    )
                },
            ),
            "version" to BackupJson.number(VERSION),
        ),
    )

    private fun decode(root: JsonValue): List<CustomFont> {
        val fonts = ((root as? JsonObject)?.fields?.get("fonts") as? JsonArray)?.items ?: return emptyList()
        return fonts.mapNotNull { row -> runCatching { decodeRow(row) }.getOrNull() }
    }

    private fun decodeRow(row: JsonValue): CustomFont? {
        val fields = (row as? JsonObject)?.fields ?: return null
        val sha = (fields["sha256"] as? JsonString)?.value?.takeIf { SHA256.matches(it) } ?: return null
        val ext = (fields["ext"] as? JsonString)?.value?.takeIf { it in EXTENSIONS } ?: return null
        val size = (fields["byteSize"] as? JsonNumber)?.toLong()?.takeIf { it >= 0 } ?: return null
        val addedAt = (fields["addedAt"] as? JsonNumber)?.toLong() ?: 0L
        val name = CustomFont.cleanName((fields["displayName"] as? JsonString)?.value, sha)
        return CustomFont(sha, name, ext, size, addedAt)
    }

    companion object {
        const val FILE_NAME: String = "index.json"
        const val VERSION: Int = 1
        private const val TAG = "CustomFontIndex"
        private val SHA256 = Regex("[0-9a-f]{64}")
        private val EXTENSIONS = setOf("ttf", "otf")
    }
}
