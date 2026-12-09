package app.dinle.core.backup

import java.io.InputStream
import java.security.MessageDigest

/** Lowercase SHA-256 hex. The one hashing helper the backup code shares (contentHash, payloadSha256, dedup keys). */
object Sha256 {
    private const val BUFFER_BYTES: Int = 64 * 1024
    private val HEX: CharArray = "0123456789abcdef".toCharArray()

    fun hex(bytes: ByteArray): String = toHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun hex(text: String): String = hex(text.toByteArray(Charsets.UTF_8))

    /** Streams [input] through a 64 KB buffer; does not close it. */
    fun hex(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(BUFFER_BYTES)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            digest.update(buf, 0, n)
        }
        return toHex(digest.digest())
    }

    fun toHex(digest: ByteArray): String {
        val out = CharArray(digest.size * 2)
        digest.forEachIndexed { i, b ->
            val v = b.toInt() and 0xff
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0f]
        }
        return String(out)
    }
}
