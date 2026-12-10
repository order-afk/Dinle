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

    // ---- v1.4 custom fonts (spec §7.2) ----

    private fun fontFile(name: String, bytes: ByteArray, ext: String = "ttf"): ArchiveFontFile {
        val f = tmp.newFile(name)
        f.writeBytes(bytes)
        return ArchiveFontFile(Sha256.hex(bytes), ext, f)
    }

    private val ttfBytes: ByteArray = byteArrayOf(0, 1, 0, 0) + ByteArray(30_000) { (it * 7 % 253).toByte() }
    private val otfBytes: ByteArray = "OTTO".toByteArray() + ByteArray(500) { it.toByte() }

    @Test
    fun fontsAreStoredWithSizeAndCrcAndRoundTrip() {
        val book = epubFile("a.epub", "book".toByteArray())
        val ttf = fontFile("a.ttf", ttfBytes)
        val otf = fontFile("b.otf", otfBytes, ext = "otf")
        val zipFile = tmp.newFile("fonts.dinle.zip")
        val progress = ArrayList<Long>()
        zipFile.outputStream().use { BackupArchiveWriter.write(it, manifest, listOf(book), listOf(ttf, otf)) { n -> progress += n } }
        assertEquals(4L + ttfBytes.size + otfBytes.size, progress.last())

        ZipFile(zipFile).use { z ->
            val entries = z.entries().toList()
            assertEquals(
                listOf("manifest.json", "books/${book.first}.epub", "fonts/${ttf.sha256}.ttf", "fonts/${otf.sha256}.otf"),
                entries.map { it.name },
            )
            for ((entry, bytes) in listOf(entries[2] to ttfBytes, entries[3] to otfBytes)) {
                assertEquals(ZipEntry.STORED, entry.method)
                assertEquals(bytes.size.toLong(), entry.size)
                assertEquals(bytes.size.toLong(), entry.compressedSize)
                assertEquals(java.util.zip.CRC32().apply { update(bytes) }.value, entry.crc)
                assertArrayEquals(bytes, z.getInputStream(entry).readBytes())
            }
        }

        val staging = File(tmp.root, "staging")
        val staged = zipFile.inputStream().use { BackupArchiveReader.read(it, staging) }
        assertEquals(setOf(book.first), staged.epubs.keys)
        assertEquals(setOf(ttf.sha256, otf.sha256), staged.fonts.keys)
        val stagedTtf = staged.fonts.getValue(ttf.sha256)
        assertEquals(File(staging, "fonts").canonicalFile, stagedTtf.parentFile.canonicalFile)
        assertEquals("${ttf.sha256}.ttf", stagedTtf.name)
        assertEquals("${otf.sha256}.otf", staged.fonts.getValue(otf.sha256).name)
        assertArrayEquals(ttfBytes, stagedTtf.readBytes())
    }

    @Test
    fun aV13ArchiveHasNoFonts() {
        val out = ByteArrayOutputStream()
        BackupArchiveWriter.write(out, manifest, emptyList())
        val staging = File(tmp.root, "s")
        assertEquals(emptyMap<String, File>(), BackupArchiveReader.read(ByteArrayInputStream(out.toByteArray()), staging).fonts)
        assertFalse(File(staging, "fonts").exists())
    }

    @Test
    fun writerLeavesOutASecondCopyOfTheSameFont() {
        val ttf = fontFile("a.ttf", ttfBytes)
        val out = ByteArrayOutputStream()
        BackupArchiveWriter.write(out, manifest, emptyList(), listOf(ttf, ttf.copy(ext = "otf")))
        val staged = BackupArchiveReader.read(ByteArrayInputStream(out.toByteArray()), File(tmp.root, "s"))
        assertEquals(setOf(ttf.sha256), staged.fonts.keys)
    }

    @Test
    fun writerRefusesABadFontNameOrExtension() {
        val ttf = fontFile("a.ttf", ttfBytes)
        listOf(ttf.copy(sha256 = "nothex"), ttf.copy(ext = "woff"), ttf.copy(ext = "TTF")).forEach { bad ->
            try {
                BackupArchiveWriter.write(ByteArrayOutputStream(), manifest, emptyList(), listOf(bad))
                fail("expected a refusal for $bad")
            } catch (expected: IllegalArgumentException) {
                // refused before anything is written
            }
        }
    }

    @Test
    fun fontNamesAreClassifiedStrictly() {
        val sha = Sha256.hex("font")
        assertEquals(ArchiveEntry.Font(sha, "ttf"), BackupArchiveRules.classify("fonts/$sha.ttf"))
        assertEquals(ArchiveEntry.Font(sha, "otf"), BackupArchiveRules.classify("fonts/$sha.otf"))
        assertEquals("fonts/$sha.otf", BackupArchiveRules.fontEntryName(sha, "otf"))
        listOf(
            "fonts/../x", "fonts/../$sha.ttf", "fonts/a/b.ttf", "fonts/$sha/$sha.ttf", "fonts/${sha.uppercase()}.ttf",
            "fonts/$sha.TTF", "fonts/$sha.woff", "fonts/$sha.woff2", "fonts/$sha.ttc", "fonts/", "fonts/x.ttf",
            "fonts\\$sha.ttf", "/fonts/$sha.ttf", "./fonts/$sha.ttf", "fonts/$sha.ttf/", "Fonts/$sha.ttf", "font/$sha.ttf",
            "fonts/$sha", "books/$sha.ttf", "fonts/$sha.epub",
        ).forEach { assertNull(it, BackupArchiveRules.classify(it)) }
    }

    @Test
    fun unsafeFontEntriesAreRejectedAndNothingIsWrittenOutside() {
        val sha = Sha256.hex(ttfBytes)
        listOf("fonts/../x", "fonts/a/b.ttf", "fonts/${sha.uppercase()}.ttf", "fonts/$sha.woff").forEach { name ->
            val staging = expectRejection(ArchiveRejection.UNSAFE_ENTRY, zipOf("manifest.json" to manifest.toByteArray(), name to ttfBytes))
            assertFalse(name, File(staging.parentFile, "x").exists())
            assertTrue(name, staging.walkTopDown().none { it.isFile })
        }
    }

    @Test
    fun fontOverTheCapIsTooLargeAndThePartialFileIsRemoved() {
        val staging = expectRejection(
            ArchiveRejection.TOO_LARGE,
            zipOf("manifest.json" to manifest.toByteArray(), "fonts/${Sha256.hex(ttfBytes)}.ttf" to ttfBytes),
            ArchiveLimits(maxFontBytes = 4_096),
        )
        assertTrue(staging.walkTopDown().none { it.isFile })
    }

    @Test
    fun fontCapDefaultsToFifteenMegabytes() {
        assertEquals(BackupFormat.FONT_MAX_BYTES, ArchiveLimits().maxFontBytes)
        assertEquals(15L * 1024 * 1024, ArchiveLimits().maxFontBytes)
    }

    @Test
    fun fontHashMismatchIsAFontMismatch() {
        val staging = expectRejection(
            ArchiveRejection.FONT_MISMATCH,
            zipOf("manifest.json" to manifest.toByteArray(), "fonts/${Sha256.hex("other")}.ttf" to ttfBytes),
        )
        assertTrue(staging.walkTopDown().none { it.isFile })
    }

    @Test
    fun duplicateFontEntriesAreRejected() {
        val name = "fonts/${Sha256.hex(ttfBytes)}.ttf"
        val first = zipOf("manifest.json" to manifest.toByteArray(), name to ttfBytes)
        expectRejection(ArchiveRejection.DUPLICATE_ENTRY, first.copyOf(centralDirOffset(first)) + zipOf(name to ttfBytes))
        // The same bytes under the other extension are the same font twice.
        val sha = Sha256.hex(ttfBytes)
        expectRejection(
            ArchiveRejection.DUPLICATE_ENTRY,
            zipOf("manifest.json" to manifest.toByteArray(), "fonts/$sha.ttf" to ttfBytes, "fonts/$sha.otf" to ttfBytes),
        )
    }

    @Test
    fun fontBeforeTheManifestIsManifestMissing() {
        expectRejection(
            ArchiveRejection.MANIFEST_MISSING,
            zipOf("fonts/${Sha256.hex(ttfBytes)}.ttf" to ttfBytes, "manifest.json" to manifest.toByteArray()),
        )
    }

    @Test
    fun fontsCountTowardTheEntryLimit() {
        val book = "book".toByteArray()
        val fonts = (0 until 2).map { i -> (ttfBytes + byteArrayOf(i.toByte())).let { "fonts/${Sha256.hex(it)}.ttf" to it } }
        val bytes = zipOf("manifest.json" to manifest.toByteArray(), "books/${Sha256.hex(book)}.epub" to book, *fonts.toTypedArray())
        expectRejection(ArchiveRejection.TOO_MANY_ENTRIES, bytes, ArchiveLimits(maxEntries = 3))
        assertEquals(2, BackupArchiveReader.read(ByteArrayInputStream(bytes), File(tmp.root, "ok"), ArchiveLimits(maxEntries = 4)).fonts.size)
    }

    /** Offset of the first central-directory header ("PK\u0001\u0002"). */
    private fun centralDirOffset(zip: ByteArray): Int {
        for (i in 0 until zip.size - 3) {
            if (zip[i] == 0x50.toByte() && zip[i + 1] == 0x4b.toByte() && zip[i + 2] == 0x01.toByte() && zip[i + 3] == 0x02.toByte()) return i
        }
        error("no central directory")
    }
}
