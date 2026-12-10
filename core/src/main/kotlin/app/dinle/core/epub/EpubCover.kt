package app.dinle.core.epub

/**
 * v1.4.0 polish: the picture a textless cover page shows. Pure; the reader decodes the bytes itself.
 *
 * Publishers draw the cover page with an `<img src>` or, very often (Project Gutenberg, Calibre), an SVG
 * `<image xlink:href>` (or plain `href` in SVG 2). The first one in document order is the cover; a `data:` URI or a
 * remote URL is not a zip entry and is skipped.
 */
object EpubCover {

    /** The zip entry of the first image in [xhtml], resolved against [chapterHref]; null when there is none. */
    fun pageImageHref(chapterHref: String, xhtml: String): String? {
        val doc = try {
            parseXml(xhtml)
        } catch (e: Exception) {
            return null
        }
        for (el in doc.getAllElements()) {
            val ref = when {
                el.isNamed("img") -> el.attr("src")
                el.isNamed("image") -> el.attr("xlink:href").ifBlank { el.attr("href") }
                else -> continue
            }.trim()
            if (ref.isEmpty() || ref.startsWith("data:", ignoreCase = true) || "://" in ref) continue
            return EpubArchive.resolve(chapterHref, ref).takeIf { it.isNotEmpty() }
        }
        return null
    }
}
