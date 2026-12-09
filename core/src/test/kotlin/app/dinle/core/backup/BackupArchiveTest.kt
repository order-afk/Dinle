package app.dinle.core.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class BackupArchiveTest {

    @get:Rule
    val tmp: TemporaryFolder = TemporaryFolder()

    private val manifest: String = """{"format":"app.dinle.backup","title":"Çalıkuşu"}"""

    private fun epubFile(name: String, bytes: ByteArray): Pair<String, File> {
        val f = tmp.newFile(name)
        f.writeBytes(bytes)
        return Sha256.hex(bytes) to f
    }

    /** Builds a zip by hand, entry by entry, so tests can produce archives the writer never would. */
    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((name, bytes) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private fun expectRejection(reason: ArchiveRejection, bytes: ByteArray, limits: ArchiveLimits = ArchiveLimits()): File {
        val staging = File(tmp.root, "staging")
        try {
            BackupArchiveReader.read(ByteArrayInputStream(bytes), staging, limits)
            fail("expected $reason")
        } catch (e: BackupArchiveException) {
            assertEquals(e.message, reason, e.reason)
        }
        return staging
    }

    @Test
    fun writeReadRoundTrip() {
        val a = epubFile("a.epub", ByteArray(100_000) { (it % 251).toByte() })
        val b = epubFile("b.epub", "second book".toByteArray())
        val zipFile = tmp.newFile("backup.dinle.zip")
        val progress = ArrayList<Long>()
        zipFile.outputStream().use { BackupArchiveWriter.write(it, manifest, listOf(a, b)) { n -> progress += n } }
        assertEquals(100_000L + 11, progress.last())

        ZipFile(zipFile).use { z ->
            val entries = z.entries().toList()
            assertEquals(listOf("manifest.json", "books/${a.first}.epub", "books/${b.first}.epub"), entries.map { it.name })
            assertEquals(ZipEntry.DEFLATED, entries[0].method)
            assertEquals(ZipEntry.STORED, entries[1].method)
            assertEquals(ZipEntry.STORED, entries[2].method)
        }

        val staging = File(tmp.root, "staging")
        val staged = zipFile.inputStream().use { BackupArchiveReader.read(it, staging) }
        assertEquals(manifest, staged.manifestJson)
        assertEquals(setOf(a.first, b.first), staged.epubs.keys)
        assertArrayEquals(a.second.readBytes(), staged.epubs.getValue(a.first).readBytes())
        assertEquals(staging.canonicalFile, staged.epubs.getValue(b.first).parentFile.canonicalFile)
    }

    @Test
    fun writerDoesNotCloseUnderlyingStream() {
        var closed = false
        val out = object : ByteArrayOutputStream() {
            override fun close() {
                closed = true
            }
        }
        BackupArchiveWriter.write(out, manifest, emptyList())
        assertFalse(closed)
        assertEquals(manifest, BackupArchiveReader.read(ByteArrayInputStream(out.toByteArray()), File(tmp.root, "s")).manifestJson)
    }

    @Test
    fun classifyIsStrict() {
        val hash = Sha256.hex("x")
        assertEquals(ArchiveEntry.Manifest, BackupArchiveRules.classify("manifest.json"))
        assertEquals(ArchiveEntry.Epub(hash), BackupArchiveRules.classify("books/$hash.epub"))
        listOf(
            "../evil.epub", "/abs", "/manifest.json", "books/../x", "books\\$hash.epub", "books/${hash.uppercase()}.epub",
            "books/", "other/$hash.epub", "books/$hash.epub/", "books/evil.epub", "./manifest.json", "manifest.json/",
        ).forEach { assertNull(it, BackupArchiveRules.classify(it)) }
    }

    @Test
    fun zipSlipIsRejectedAndNothingWrittenOutside() {
        val staging = expectRejection(
            ArchiveRejection.UNSAFE_ENTRY,
            zipOf("manifest.json" to manifest.toByteArray(), "../evil.epub" to "pwned".toByteArray()),
        )
        assertFalse(File(staging.parentFile, "evil.epub").exists())
        assertFalse(File(tmp.root.parentFile, "evil.epub").exists())
        assertTrue(staging.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun nonHashEpubNameIsUnsafe() {
        expectRejection(ArchiveRejection.UNSAFE_ENTRY, zipOf("manifest.json" to manifest.toByteArray(), "books/evil.epub" to ByteArray(1)))
    }

    @Test
    fun manifestNotFirstIsMissing() {
        val bytes = "book".toByteArray()
        expectRejection(
            ArchiveRejection.MANIFEST_MISSING,
            zipOf("books/${Sha256.hex(bytes)}.epub" to bytes, "manifest.json" to manifest.toByteArray()),
        )
    }

    @Test
    fun emptyZipIsManifestMissing() {
        expectRejection(ArchiveRejection.MANIFEST_MISSING, zipOf())
    }

    @Test
    fun manifestOverLimitIsTooLarge() {
        expectRejection(
            ArchiveRejection.TOO_LARGE,
            zipOf("manifest.json" to ByteArray(2_000) { 'x'.code.toByte() }),
            ArchiveLimits(maxManifestBytes = 1_000),
        )
    }

    @Test
    fun epubOverLimitIsTooLargeAndPartialFileRemoved() {
        val bytes = ByteArray(5_000) { 0 }
        val staging = expectRejection(
            ArchiveRejection.TOO_LARGE,
            zipOf("manifest.json" to manifest.toByteArray(), "books/${Sha256.hex(bytes)}.epub" to bytes),
            ArchiveLimits(maxEpubBytes = 4_096),
        )
        assertTrue(staging.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun tooManyEntries() {
        val entries = (0 until 4).map { i -> "x$i".toByteArray().let { "books/${Sha256.hex(it)}.epub" to it } }
        expectRejection(
            ArchiveRejection.TOO_MANY_ENTRIES,
            zipOf("manifest.json" to manifest.toByteArray(), *entries.toTypedArray()),
            ArchiveLimits(maxEntries = 3),
        )
    }

    @Test
    fun hashMismatch() {
        val staging = expectRejection(
            ArchiveRejection.HASH_MISMATCH,
            zipOf("manifest.json" to manifest.toByteArray(), "books/${Sha256.hex("other")}.epub" to "content".toByteArray()),
        )
        assertTrue(staging.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun duplicateEntry() {
        // ZipOutputStream refuses duplicate names, so concatenate two archives' local entries by hand: the reader
        // streams local headers and sees the second copy.
        val bytes = "book".toByteArray()
        val name = "books/${Sha256.hex(bytes)}.epub"
        val first = zipOf("manifest.json" to manifest.toByteArray(), name to bytes)
        val second = zipOf(name to bytes)
        val firstLocals = first.copyOf(centralDirOffset(first))
        expectRejection(ArchiveRejection.DUPLICATE_ENTRY, firstLocals + second)
    }

    @Test
    fun garbageIsManifestMissing() {
        // Bytes without a local-header signature read as an empty entry list, not as an exception.
        expectRejection(ArchiveRejection.MANIFEST_MISSING, "definitely not a zip file".toByteArray())
    }

    @Test
    fun truncatedZipIsCorrupt() {
        val full = zipOf("manifest.json" to ByteArray(50_000).also { java.util.Random(1).nextBytes(it) })
        expectRejection(ArchiveRejection.CORRUPT, full.copyOf(full.size / 3))
    }

    /** Offset of the first central-directory header ("PK\u0001\u0002"). */
    private fun centralDirOffset(zip: ByteArray): Int {
        for (i in 0 until zip.size - 3) {
            if (zip[i] == 0x50.toByte() && zip[i + 1] == 0x4b.toByte() && zip[i + 2] == 0x01.toByte() && zip[i + 3] == 0x02.toByte()) return i
        }
        error("no central directory")
    }
}
