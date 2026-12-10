package app.dinle.fonts

import app.dinle.core.backup.Sha256
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/** The outcome of [CustomFontValidator.validate]. */
sealed interface FontValidation {
    /** [tempFile] holds the accepted bytes; the caller moves it into place or deletes it. */
    data class Valid(val tempFile: File, val sha256: String, val ext: String, val byteSize: Long) : FontValidation

    /** Nothing is left on disk. */
    data class Invalid(val reason: FontRejection) : FontValidation
}

/**
 * v1.4 spec §4.2, in order: (1) size, counted while copying (a provider's declared size is never trusted), (2) magic
 * bytes, (3) a real load through [probe] (`Typeface.createFromFile` in the app). Pure JVM: tests inject the probe.
 */
class CustomFontValidator(private val probe: (File) -> Boolean) {

    /** Copies [input] (not closed here) into a new file under [tempDir] and checks it. Every rejection deletes the copy. */
    fun validate(input: InputStream, tempDir: File): FontValidation {
        tempDir.mkdirs()
        val temp = File.createTempFile("font-", ".part", tempDir)
        val result = try {
            copyAndCheck(input, temp)
        } catch (_: IOException) {
            // A provider that fails mid-read leaves bytes we cannot vouch for.
            FontValidation.Invalid(FontRejection.UNREADABLE)
        } catch (e: RuntimeException) {
            temp.delete()
            throw e
        }
        if (result is FontValidation.Invalid) temp.delete()
        return result
    }

    private fun copyAndCheck(input: InputStream, temp: File): FontValidation {
        val digest = MessageDigest.getInstance("SHA-256")
        val header = ByteArray(MAGIC_LENGTH)
        var count = 0L
        temp.outputStream().use { out ->
            val buf = ByteArray(BUFFER_BYTES)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (count < MAGIC_LENGTH) {
                    val take = minOf(n.toLong(), MAGIC_LENGTH - count).toInt()
                    System.arraycopy(buf, 0, header, count.toInt(), take)
                }
                count += n
                // Stop at once: a huge stream must not fill the cache before it is refused.
                if (count > MAX_BYTES) return FontValidation.Invalid(FontRejection.TOO_LARGE)
                out.write(buf, 0, n)
                digest.update(buf, 0, n)
            }
        }
        if (count <= MIN_BYTES_EXCLUSIVE) return FontValidation.Invalid(FontRejection.NOT_A_FONT)
        val ext = extensionFor(header) ?: return FontValidation.Invalid(FontRejection.NOT_A_FONT)
        val loads = try {
            probe(temp)
        } catch (_: Throwable) {
            false
        }
        if (!loads) return FontValidation.Invalid(FontRejection.UNREADABLE)
        return FontValidation.Valid(temp, Sha256.toHex(digest.digest()), ext, count)
    }

    companion object {
        const val MAX_BYTES: Long = 15L * 1024 * 1024

        /** Smaller than an sfnt header plus one table record: cannot be a font. */
        const val MIN_BYTES_EXCLUSIVE: Long = 12L

        private const val MAGIC_LENGTH = 4
        private const val BUFFER_BYTES = 64 * 1024

        private val TRUETYPE = byteArrayOf(0x00, 0x01, 0x00, 0x00)
        private val OPENTYPE_CFF = "OTTO".toByteArray(Charsets.US_ASCII)
        private val APPLE_TRUETYPE = "true".toByteArray(Charsets.US_ASCII)

        /** `ttf`/`otf` from the sfnt version tag; `ttcf` collections and anything else are not accepted. */
        fun extensionFor(header: ByteArray): String? = when {
            header.contentEquals(TRUETYPE) || header.contentEquals(APPLE_TRUETYPE) -> "ttf"
            header.contentEquals(OPENTYPE_CFF) -> "otf"
            else -> null
        }
    }
}
