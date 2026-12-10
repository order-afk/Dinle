package app.dinle.fonts

import java.io.InputStream

/** Test data: bytes that pass the size and magic checks (the load test is a fake probe in these tests). */
object FontBytes {
    val TRUETYPE_MAGIC: ByteArray = byteArrayOf(0x00, 0x01, 0x00, 0x00)

    fun ttf(seed: Int = 0, size: Int = 64): ByteArray = withMagic(TRUETYPE_MAGIC, seed, size)

    fun otf(seed: Int = 0, size: Int = 64): ByteArray = withMagic("OTTO".toByteArray(Charsets.US_ASCII), seed, size)

    fun withMagic(magic: ByteArray, seed: Int, size: Int): ByteArray =
        ByteArray(size) { i -> if (i < magic.size) magic[i] else ((i * 31 + seed) and 0xff).toByte() }

    /** [size] bytes starting with [magic], produced on the fly so a 15 MB case allocates nothing large. */
    class Generated(private val magic: ByteArray, private val size: Long) : InputStream() {
        var produced: Long = 0L
            private set

        override fun read(): Int {
            if (produced >= size) return -1
            val b = if (produced < magic.size) magic[produced.toInt()].toInt() and 0xff else (produced and 0x7f).toInt()
            produced++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (produced >= size) return -1
            val n = minOf(len.toLong(), size - produced).toInt()
            for (i in 0 until n) b[off + i] = read().toByte()
            return n
        }
    }
}
