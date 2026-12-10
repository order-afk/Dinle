package app.dinle.backup

import app.dinle.core.backup.ArchiveRejection
import app.dinle.core.backup.BackupRejection
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream

class BackupErrorsTest {

    @Test
    fun everyCodecRejectionMaps() {
        val expected = mapOf(
            BackupRejection.MALFORMED to BackupError.MALFORMED,
            BackupRejection.NOT_A_BACKUP to BackupError.NOT_A_BACKUP,
            BackupRejection.SCHEMA_TOO_NEW to BackupError.SCHEMA_TOO_NEW,
            BackupRejection.INTEGRITY_FAILED to BackupError.INTEGRITY_FAILED,
        )
        assertEquals(BackupRejection.entries.toSet(), expected.keys)
        expected.forEach { (reason, error) -> assertEquals(reason.name, error, BackupErrors.from(reason)) }
    }

    @Test
    fun everyArchiveRejectionMaps() {
        val expected = mapOf(
            ArchiveRejection.UNSAFE_ENTRY to BackupError.UNSAFE_ARCHIVE,
            ArchiveRejection.DUPLICATE_ENTRY to BackupError.UNSAFE_ARCHIVE,
            ArchiveRejection.TOO_LARGE to BackupError.TOO_LARGE,
            ArchiveRejection.TOO_MANY_ENTRIES to BackupError.TOO_LARGE,
            ArchiveRejection.HASH_MISMATCH to BackupError.EPUB_MISMATCH,
            ArchiveRejection.FONT_MISMATCH to BackupError.FONT_MISMATCH,
            ArchiveRejection.MANIFEST_MISSING to BackupError.NOT_A_BACKUP,
            ArchiveRejection.CORRUPT to BackupError.NOT_A_BACKUP,
        )
        assertEquals(ArchiveRejection.entries.toSet(), expected.keys)
        expected.forEach { (reason, error) -> assertEquals(reason.name, error, BackupErrors.from(reason)) }
    }

    @Test
    fun sniffsZipByHeader() {
        assertTrue(BackupSniff.isZip(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14)))
        assertFalse(BackupSniff.isZip("{\"format\"".toByteArray()))
        assertFalse(BackupSniff.isZip(byteArrayOf(0x50, 0x4B, 0x05, 0x06)))
        assertFalse(BackupSniff.isZip(byteArrayOf(0x50, 0x4B, 0x03)))
        assertFalse(BackupSniff.isZip(byteArrayOf(0x50, 0x4B, 0x03, 0x04), length = 3))
        assertFalse(BackupSniff.isZip(ByteArray(0)))
    }

    @Test
    fun peekDoesNotConsume() {
        val stream = BufferedInputStream(ByteArrayInputStream("PK\u0003\u0004rest".toByteArray()))
        assertArrayEquals(byteArrayOf(0x50, 0x4B, 0x03, 0x04), BackupIo.peek(stream, 4))
        assertEquals("PK\u0003\u0004rest", String(stream.readBytes()))
        val short = BufferedInputStream(ByteArrayInputStream(byteArrayOf(0x7B)))
        assertEquals(1, BackupIo.peek(short, 4).size)
    }

    @Test
    fun readTextCappedReadsUtf8AndRefusesOversize() {
        assertEquals("ığüşöç İ", BackupIo.readTextCapped(ByteArrayInputStream("ığüşöç İ".toByteArray()), maxBytes = 100))
        assertEquals("1234", BackupIo.readTextCapped(ByteArrayInputStream("1234".toByteArray()), maxBytes = 4))
        try {
            BackupIo.readTextCapped(ByteArrayInputStream("12345".toByteArray()), maxBytes = 4)
            throw AssertionError("expected ManifestTooLargeException")
        } catch (expected: ManifestTooLargeException) {
            // refused while reading
        }
    }

    @Test
    fun isoUtcIsSecondsInUtc() {
        assertEquals("2025-12-09T12:57:00Z", BackupIo.isoUtc(1_765_285_020_000))
        assertEquals("1970-01-01T00:00:00Z", BackupIo.isoUtc(999))
    }
}
