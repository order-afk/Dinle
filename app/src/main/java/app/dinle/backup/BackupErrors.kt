package app.dinle.backup

import app.dinle.core.backup.ArchiveRejection
import app.dinle.core.backup.BackupRejection

/** :core's rejection reasons → the screen's [BackupError]s (one string each). */
object BackupErrors {

    fun from(reason: BackupRejection): BackupError = when (reason) {
        BackupRejection.MALFORMED -> BackupError.MALFORMED
        BackupRejection.NOT_A_BACKUP -> BackupError.NOT_A_BACKUP
        BackupRejection.SCHEMA_TOO_NEW -> BackupError.SCHEMA_TOO_NEW
        BackupRejection.INTEGRITY_FAILED -> BackupError.INTEGRITY_FAILED
    }

    fun from(reason: ArchiveRejection): BackupError = when (reason) {
        ArchiveRejection.UNSAFE_ENTRY, ArchiveRejection.DUPLICATE_ENTRY -> BackupError.UNSAFE_ARCHIVE
        ArchiveRejection.TOO_LARGE, ArchiveRejection.TOO_MANY_ENTRIES -> BackupError.TOO_LARGE
        ArchiveRejection.HASH_MISMATCH -> BackupError.EPUB_MISMATCH
        ArchiveRejection.FONT_MISMATCH -> BackupError.FONT_MISMATCH
        // A zip without a usable manifest is not one of our backups.
        ArchiveRejection.MANIFEST_MISSING, ArchiveRejection.CORRUPT -> BackupError.NOT_A_BACKUP
    }
}

/** Format detection by header bytes, not by name or MIME type: SAF pickers often report neither reliably. */
object BackupSniff {
    const val HEADER_BYTES: Int = 4

    /** "PK\u0003\u0004", a zip local file header. */
    private val ZIP_MAGIC: ByteArray = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    /** [length] is how many bytes of [header] were actually read. */
    fun isZip(header: ByteArray, length: Int = header.size): Boolean =
        length >= HEADER_BYTES && (0 until HEADER_BYTES).all { header[it] == ZIP_MAGIC[it] }
}
