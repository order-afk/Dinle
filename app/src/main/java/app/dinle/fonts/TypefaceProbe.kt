package app.dinle.fonts

import android.graphics.Typeface
import java.io.File

/**
 * v1.4 spec §4.2 step 3: the platform must really load the file. `createFromFile` can throw, and on newer releases it
 * returns `Typeface.DEFAULT` instead of failing; either way the file is not usable as the reader's font.
 */
object TypefaceProbe {
    fun canLoad(file: File): Boolean = try {
        val typeface: Typeface? = Typeface.createFromFile(file)
        typeface != null && typeface != Typeface.DEFAULT
    } catch (_: Exception) {
        false
    }
}
