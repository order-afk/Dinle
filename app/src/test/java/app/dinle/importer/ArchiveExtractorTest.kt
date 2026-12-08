package app.dinle.importer

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

class ArchiveExtractorTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun tarBz2(vararg entries: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        TarArchiveOutputStream(BZip2CompressorOutputStream(bytes)).use { tar ->
            for ((name, content) in entries) {
                val data = content.toByteArray()
                tar.putArchiveEntry(TarArchiveEntry(name).apply { size = data.size.toLong() })
                tar.write(data)
                tar.closeArchiveEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipArchiveOutputStream(bytes).use { zip ->
            for ((name, content) in entries) {
                zip.putArchiveEntry(ZipArchiveEntry(name))
                zip.write(content.toByteArray())
                zip.closeArchiveEntry()
            }
        }
        return bytes.toByteArray()
    }

    @Test fun extractsTarBz2() {
        val dest = tmp.newFolder("out")
        ArchiveExtractor.extract(ByteArrayInputStream(tarBz2("m/tokens.txt" to "a b", "m/espeak-ng-data/tr_dict" to "x")), dest)
        assertEquals("a b", File(dest, "m/tokens.txt").readText())
        assertEquals("x", File(dest, "m/espeak-ng-data/tr_dict").readText())
    }

    @Test fun extractsZip() {
        val dest = tmp.newFolder("out")
        ArchiveExtractor.extract(ByteArrayInputStream(zip("voice.bin" to "v")), dest)
        assertEquals("v", File(dest, "voice.bin").readText())
    }

    @Test(expected = IOException::class) fun rejectsPathTraversal() {
        val dest = tmp.newFolder("out")
        try {
            ArchiveExtractor.extract(ByteArrayInputStream(zip("../evil.txt" to "x")), dest)
        } finally {
            assertFalse(File(tmp.root, "evil.txt").exists())
        }
    }

    @Test(expected = UnsupportedArchiveException::class) fun rejectsUnknownFormat() {
        ArchiveExtractor.extract(ByteArrayInputStream("%PDF-1.7".toByteArray()), tmp.newFolder("out"))
    }
}
