package app.dinle.playback

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Cover bytes for the media notification. SystemUI cannot open a `file://` URI into our private files dir
 * (EACCES), so the session carries the picture itself. It is downscaled and re-encoded so the metadata stays
 * small across binder. Blocking: call on Dispatchers.IO.
 */
object CoverArtwork {
    const val MAX_EDGE_PX: Int = 512
    private const val JPEG_QUALITY = 85

    fun load(path: String?): ByteArray? {
        val file = path?.let(::File)?.takeIf { it.isFile } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_EDGE_PX) }
        val decoded = BitmapFactory.decodeFile(file.path, options) ?: return null
        val scale = MAX_EDGE_PX.toFloat() / maxOf(decoded.width, decoded.height)
        val bitmap = if (scale < 1f) {
            decoded.scale((decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1))
        } else {
            decoded
        }
        return try {
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.toByteArray()
            }
        } finally {
            if (bitmap !== decoded) bitmap.recycle()
            decoded.recycle()
        }
    }

    /** The largest power of two that keeps the decoded image's long edge at or above [maxEdge]. */
    fun sampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var size = 1
        while (maxOf(width, height) / (size * 2) >= maxEdge) size *= 2
        return size
    }
}
