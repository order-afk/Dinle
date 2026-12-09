package app.dinle.core.backup

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/*
 * The `.dinle.zip` container (spec §7): manifest.json first, then books/<contentHash>.epub. The reader treats the file
 * as hostile: a strict name whitelist (zip-slip), caps on bytes actually decompressed (zip bombs: entry.size is the
 * attacker's claim), and a streamed SHA-256 check of every EPUB against its name.
 */

object BackupArchiveRules {
    const val MAX_MANIFEST_BYTES: Long = 50L * 1024 * 1024
    const val MAX_EPUB_BYTES: Long = 200L * 1024 * 1024
    const val MAX_ENTRIES: Int = 2_000

    private val EPUB_NAME: Regex = Regex("^books/([0-9a-f]{64})\\.epub$")

    fun epubEntryName(contentHash: String): String = "books/$contentHash.epub"

    /** Null: the name is not allowed. Exact matches only, so "..", absolute paths and backslashes never pass. */
    fun classify(name: String): ArchiveEntry? {
        if (name == BackupFormat.MANIFEST_ENTRY) return ArchiveEntry.Manifest
        val m = EPUB_NAME.matchEntire(name) ?: return null
        return ArchiveEntry.Epub(m.groupValues[1])
    }
}

sealed interface ArchiveEntry {
    data object Manifest : ArchiveEntry
    data class Epub(val contentHash: String) : ArchiveEntry
}

enum class ArchiveRejection { UNSAFE_ENTRY, TOO_LARGE, TOO_MANY_ENTRIES, MANIFEST_MISSING, DUPLICATE_ENTRY, HASH_MISMATCH, CORRUPT }

class BackupArchiveException(val reason: ArchiveRejection, message: String) : Exception(message)

/** contentHash → staged file inside the staging dir. */
data class StagedArchive(val manifestJson: String, val epubs: Map<String, File>)

/** The reader's caps; tests shrink them so they need no 200 MB fixtures. */
internal data class ArchiveLimits(
    val maxManifestBytes: Long = BackupArchiveRules.MAX_MANIFEST_BYTES,
    val maxEpubBytes: Long = BackupArchiveRules.MAX_EPUB_BYTES,
    val maxEntries: Int = BackupArchiveRules.MAX_ENTRIES,
)

private const val BUFFER_BYTES: Int = 64 * 1024

object BackupArchiveWriter {

    /**
     * Writes manifest.json first (DEFLATED), then each EPUB STORED as books/<hash>.epub: EPUBs are already zips, so
     * deflating them again costs time and saves nothing. STORED needs CRC32 and size up front, hence a first pass over
     * each file. Finishes the zip but does not close [out]. [onBytes] reports cumulative EPUB bytes written.
     */
    fun write(
        out: OutputStream,
        manifestJson: String,
        epubs: List<Pair<String, File>>,
        onBytes: (Long) -> Unit = {},
    ) {
        epubs.forEach { (hash, _) -> require(BackupFormat.CONTENT_HASH.matches(hash)) { "bad content hash: $hash" } }
        val zip = ZipOutputStream(out)
        zip.setMethod(ZipOutputStream.DEFLATED)
        zip.putNextEntry(ZipEntry(BackupFormat.MANIFEST_ENTRY))
        zip.write(manifestJson.toByteArray(Charsets.UTF_8))
        zip.closeEntry()

        var written = 0L
        val buf = ByteArray(BUFFER_BYTES)
        for ((hash, file) in epubs) {
            val crc = CRC32()
            var size = 0L
            FileInputStream(file).use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    crc.update(buf, 0, n)
                    size += n
                }
            }
            val entry = ZipEntry(BackupArchiveRules.epubEntryName(hash)).apply {
                method = ZipEntry.STORED
                this.size = size
                compressedSize = size
                this.crc = crc.value
            }
            zip.putNextEntry(entry)
            FileInputStream(file).use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    zip.write(buf, 0, n)
                    written += n
                    onBytes(written)
                }
            }
            zip.closeEntry()
        }
        zip.finish()
        out.flush()
    }
}

object BackupArchiveReader {

    /**
     * Streams [input]; the first entry must be manifest.json; each EPUB goes to stagingDir/<hash>.epub, hashed while
     * streaming and verified. Throws [BackupArchiveException]. Never writes outside [stagingDir]. Does not close
     * [input]. The caller deletes [stagingDir] on failure.
     *
     * Input that is not a zip at all (no local file header) reads as zero entries, so it is reported as
     * MANIFEST_MISSING; a zip that breaks mid-stream is CORRUPT.
     */
    fun read(input: InputStream, stagingDir: File): StagedArchive = read(input, stagingDir, ArchiveLimits())

    internal fun read(input: InputStream, stagingDir: File, limits: ArchiveLimits): StagedArchive {
        try {
            return readEntries(ZipInputStream(input), stagingDir, limits)
        } catch (e: ZipException) {
            throw BackupArchiveException(ArchiveRejection.CORRUPT, "corrupt zip: ${e.message}")
        } catch (e: EOFException) {
            // ZipInputStream reports a truncated entry as EOFException ("Unexpected end of ZLIB input stream").
            throw BackupArchiveException(ArchiveRejection.CORRUPT, "truncated zip: ${e.message}")
        }
    }

    private fun readEntries(zip: ZipInputStream, stagingDir: File, limits: ArchiveLimits): StagedArchive {
        stagingDir.mkdirs()
        val stagingRoot = stagingDir.canonicalFile
        val seen = HashSet<String>()
        var manifest: String? = null
        val epubs = LinkedHashMap<String, File>()
        var count = 0
        while (true) {
            val entry = zip.nextEntry ?: break
            count++
            if (count > limits.maxEntries) {
                throw BackupArchiveException(ArchiveRejection.TOO_MANY_ENTRIES, "more than ${limits.maxEntries} entries")
            }
            val name = entry.name
            val kind = BackupArchiveRules.classify(name)
                ?: throw BackupArchiveException(ArchiveRejection.UNSAFE_ENTRY, "entry not allowed: $name")
            if (!seen.add(name)) throw BackupArchiveException(ArchiveRejection.DUPLICATE_ENTRY, "duplicate entry: $name")
            when (kind) {
                ArchiveEntry.Manifest -> {
                    if (count != 1) throw BackupArchiveException(ArchiveRejection.MANIFEST_MISSING, "manifest.json is not the first entry")
                    manifest = readManifest(zip, limits.maxManifestBytes)
                }
                is ArchiveEntry.Epub -> {
                    if (manifest == null) throw BackupArchiveException(ArchiveRejection.MANIFEST_MISSING, "manifest.json is not the first entry")
                    epubs[kind.contentHash] = stageEpub(zip, stagingRoot, kind.contentHash, limits.maxEpubBytes)
                }
            }
        }
        return StagedArchive(
            manifestJson = manifest ?: throw BackupArchiveException(ArchiveRejection.MANIFEST_MISSING, "no manifest.json"),
            epubs = epubs,
        )
    }

    private fun readManifest(zip: ZipInputStream, maxBytes: Long): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(BUFFER_BYTES)
        var total = 0L
        while (true) {
            val n = zip.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw BackupArchiveException(ArchiveRejection.TOO_LARGE, "manifest.json over $maxBytes bytes")
            out.write(buf, 0, n)
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun stageEpub(zip: ZipInputStream, stagingRoot: File, hash: String, maxBytes: Long): File {
        val target = File(stagingRoot, "$hash.epub")
        // classify() already pins the name to 64 hex chars; this re-check keeps the guarantee local to the write.
        check(target.canonicalFile.parentFile == stagingRoot) { "staging path escaped: $target" }
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER_BYTES)
        var total = 0L
        var ok = false
        try {
            FileOutputStream(target).use { out ->
                while (true) {
                    val n = zip.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) throw BackupArchiveException(ArchiveRejection.TOO_LARGE, "books/$hash.epub over $maxBytes bytes")
                    digest.update(buf, 0, n)
                    out.write(buf, 0, n)
                }
            }
            val actual = Sha256.toHex(digest.digest())
            if (actual != hash) throw BackupArchiveException(ArchiveRejection.HASH_MISMATCH, "books/$hash.epub hashes to $actual")
            ok = true
            return target
        } finally {
            if (!ok) target.delete()
        }
    }
}
