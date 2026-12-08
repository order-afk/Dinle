package app.dinle.core.epub

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.util.zip.ZipFile

/** Read-only view of an EPUB zip. All paths are zip entry paths ("OEBPS/Text/ch 1.xhtml"), already decoded. */
class EpubArchive(file: File) : Closeable {
    private val zip: ZipFile = ZipFile(file, Charsets.UTF_8)

    fun readBytes(path: String): ByteArray? {
        // Some tools write entry names whose case differs from the manifest href.
        val entry = zip.getEntry(path)
            ?: zip.entries().asSequence().firstOrNull { it.name.equals(path, ignoreCase = true) }
            ?: return null
        return zip.getInputStream(entry).use { it.readBytes() }
    }

    /** UTF-8 (the EPUB default), BOM stripped so the XML prolog is the first thing the parser sees. */
    fun readText(path: String): String? = readBytes(path)?.toString(Charsets.UTF_8)?.removePrefix("﻿")

    override fun close() = zip.close()

    companion object {
        /**
         * Resolves [href] (as written in [baseEntry], e.g. the OPF or nav doc) to a zip entry path:
         * relative to the base's directory, fragment/query dropped, percent-decoded as UTF-8, ./.. collapsed.
         */
        fun resolve(baseEntry: String, href: String): String {
            val raw = percentDecode(href.substringBefore('#').substringBefore('?'))
            val joined = if (raw.startsWith("/")) raw.drop(1) else {
                val dir = baseEntry.substringBeforeLast('/', "")
                if (dir.isEmpty()) raw else "$dir/$raw"
            }
            val parts = ArrayDeque<String>()
            for (part in joined.split('/')) {
                when (part) {
                    "", "." -> Unit
                    ".." -> parts.removeLastOrNull()
                    else -> parts.addLast(part)
                }
            }
            return parts.joinToString("/")
        }

        /** Not URLDecoder: in a path '+' is a literal plus, not a space. */
        private fun percentDecode(s: String): String {
            if ('%' !in s) return s
            val out = ByteArrayOutputStream(s.length)
            var i = 0
            while (i < s.length) {
                val c = s[i]
                val hex = if (c == '%' && i + 2 < s.length) s.substring(i + 1, i + 3).toIntOrNull(16) else null
                if (hex != null) {
                    out.write(hex)
                    i += 3
                } else {
                    out.write(c.toString().toByteArray(Charsets.UTF_8))
                    i++
                }
            }
            return out.toString(Charsets.UTF_8)
        }
    }
}
