package app.dinle.fonts

import app.dinle.core.backup.Sha256
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/** v1.4 spec §4.2: size, then magic, then the load test; nothing is left behind on a rejection. */
class CustomFontValidatorTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val tempDir: File get() = File(tmp.root, "font_import")
    private var probed: File? = null
    private val accepting = CustomFontValidator { file -> probed = file; true }

    private fun validate(bytes: ByteArray, validator: CustomFontValidator = accepting): FontValidation =
        validator.validate(ByteArrayInputStream(bytes), tempDir)

    private fun assertRejected(reason: FontRejection, result: FontValidation) {
        assertEquals(FontValidation.Invalid(reason), result)
        assertTrue("temp files left: ${tempDir.list()?.toList()}", tempDir.list().orEmpty().isEmpty())
    }

    @Test
    fun trueTypeMagicIsTtf() {
        val bytes = FontBytes.ttf()
        val result = validate(bytes) as FontValidation.Valid
        assertEquals("ttf", result.ext)
        assertEquals(bytes.size.toLong(), result.byteSize)
        assertEquals(Sha256.hex(bytes), result.sha256)
        assertTrue(result.tempFile.readBytes().contentEquals(bytes))
        assertEquals(result.tempFile, probed) // the load test sees the copy, not the provider's stream
        assertEquals(tempDir, result.tempFile.parentFile)
    }

    @Test
    fun cffMagicIsOtf() {
        assertEquals("otf", (validate(FontBytes.otf()) as FontValidation.Valid).ext)
    }

    @Test
    fun appleTrueMagicIsTtf() {
        val bytes = FontBytes.withMagic("true".toByteArray(Charsets.US_ASCII), 3, 40)
        assertEquals("ttf", (validate(bytes) as FontValidation.Valid).ext)
    }

    @Test
    fun collectionsAreRefused() {
        assertRejected(FontRejection.NOT_A_FONT, validate(FontBytes.withMagic("ttcf".toByteArray(Charsets.US_ASCII), 0, 64)))
    }

    @Test
    fun randomBytesAreNotAFont() {
        assertRejected(FontRejection.NOT_A_FONT, validate(ByteArray(200) { (it * 7 + 1).toByte() }))
        assertRejected(FontRejection.NOT_A_FONT, validate("PK\u0003\u0004 an epub, not a font".toByteArray()))
    }

    @Test
    fun emptyAndTwelveBytesAreTooSmall() {
        assertRejected(FontRejection.NOT_A_FONT, validate(ByteArray(0)))
        assertRejected(FontRejection.NOT_A_FONT, validate(FontBytes.ttf(size = 12)))
        assertEquals("ttf", (validate(FontBytes.ttf(size = 13)) as FontValidation.Valid).ext)
    }

    @Test
    fun exactlyFifteenMegabytesIsAccepted() {
        val max = 15L * 1024 * 1024
        val result = accepting.validate(FontBytes.Generated(FontBytes.TRUETYPE_MAGIC, max), tempDir) as FontValidation.Valid
        assertEquals(max, result.byteSize)
        assertEquals(max, result.tempFile.length())
    }

    @Test
    fun oneByteOverIsTooLargeAndStopsReading() {
        val max = 15L * 1024 * 1024
        val stream = FontBytes.Generated(FontBytes.TRUETYPE_MAGIC, max + 1 + 10L * 1024 * 1024)
        assertRejected(FontRejection.TOO_LARGE, accepting.validate(stream, tempDir))
        // Refused as soon as the count passed the limit: the remaining 10 MB were never read.
        assertTrue(stream.produced < max + 128 * 1024)
    }

    @Test
    fun probeFailureIsUnreadable() {
        assertRejected(FontRejection.UNREADABLE, validate(FontBytes.ttf(), CustomFontValidator { false }))
    }

    @Test
    fun probeThrowingIsUnreadable() {
        assertRejected(FontRejection.UNREADABLE, validate(FontBytes.ttf(), CustomFontValidator { throw RuntimeException("native crash") }))
    }

    @Test
    fun aStreamFailingMidReadIsUnreadable() {
        val failing = object : InputStream() {
            var n = 0
            override fun read(): Int = if (n++ < 100) 0 else throw IOException("provider went away")
        }
        assertRejected(FontRejection.UNREADABLE, accepting.validate(failing, tempDir))
    }

    @Test
    fun magicSplitAcrossReadsIsStillRecognised() {
        val bytes = FontBytes.otf(size = 40)
        val oneByteAtATime = object : InputStream() {
            var i = 0
            override fun read(): Int = if (i < bytes.size) bytes[i++].toInt() and 0xff else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val c = read()
                if (c < 0) return -1
                b[off] = c.toByte()
                return 1
            }
        }
        assertEquals("otf", (accepting.validate(oneByteAtATime, tempDir) as FontValidation.Valid).ext)
    }
}
