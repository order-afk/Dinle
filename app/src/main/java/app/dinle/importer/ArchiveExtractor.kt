package app.dinle.importer

import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

class UnsupportedArchiveException(message: String) : IOException(message)

/**
 * Unpacks the two formats models ship in. The format is sniffed from the bytes, not the file name, because SAF
 * providers often hide or rename it. Entries are confined to [dest] (no "../" or absolute-path escapes), and
 * links are skipped, since a model needs neither.
 */
object ArchiveExtractor {
    fun extract(input: InputStream, dest: File) {
        val buffered = BufferedInputStream(input)
        buffered.mark(4)
        val magic = ByteArray(4)
        var n = 0 // InputStream.readNBytes is API 33; minSdk is 26.
        while (n < magic.size) {
            val read = buffered.read(magic, n, magic.size - n)
            if (read < 0) break
            n += read
        }
        buffered.reset()
        val archive: ArchiveInputStream<out ArchiveEntry> = when {
            n >= 3 && magic[0] == 'B'.code.toByte() && magic[1] == 'Z'.code.toByte() && magic[2] == 'h'.code.toByte() ->
                TarArchiveInputStream(BZip2CompressorInputStream(buffered))
            n == 4 && magic[0] == 'P'.code.toByte() && magic[1] == 'K'.code.toByte() && magic[2].toInt() == 3 && magic[3].toInt() == 4 ->
                ZipArchiveInputStream(buffered)
            else -> throw UnsupportedArchiveException("Not a .tar.bz2 or .zip archive.")
        }
        archive.use { unpack(it, dest) }
    }

    private fun unpack(archive: ArchiveInputStream<out ArchiveEntry>, dest: File) {
        val root = dest.canonicalFile
        while (true) {
            val entry = archive.nextEntry ?: break
            if (entry is TarArchiveEntry && (entry.isSymbolicLink || entry.isLink)) continue
            val target = File(root, entry.name).canonicalFile
            if (!target.path.startsWith(root.path + File.separator)) {
                throw IOException("Archive entry escapes the destination: ${entry.name}")
            }
            if (entry.isDirectory) {
                target.mkdirs()
            } else {
                target.parentFile?.mkdirs()
                target.outputStream().use { archive.copyTo(it) }
            }
        }
    }
}
