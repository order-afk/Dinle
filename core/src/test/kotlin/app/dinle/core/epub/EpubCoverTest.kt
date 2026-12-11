package app.dinle.core.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** v1.4.0 polish: the image a textless cover page shows. */
class EpubCoverTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test fun imgSrcResolvesAgainstTheChapter() {
        val xhtml = EpubFixtures.xhtml("cover", """<div class="cover"><img src="../Images/cover.jpg" alt="Cover"/></div>""")
        assertEquals("OEBPS/Images/cover.jpg", EpubCover.pageImageHref("OEBPS/Text/cover.xhtml", xhtml))
    }

    @Test fun svgImageWithXlinkHref() {
        // Project Gutenberg / Calibre style.
        val xhtml = EpubFixtures.xhtml(
            "cover",
            """<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 600 900">
<image width="600" height="900" xlink:href="images/cover%20art.jpg"/></svg>""",
        )
        assertEquals("EPUB/images/cover art.jpg", EpubCover.pageImageHref("EPUB/cover.xhtml", xhtml))
    }

    @Test fun svg2PlainHref() {
        val xhtml = EpubFixtures.xhtml("cover", """<svg xmlns="http://www.w3.org/2000/svg"><image href="c.png"/></svg>""")
        assertEquals("c.png", EpubCover.pageImageHref("cover.xhtml", xhtml))
    }

    @Test fun firstUsableImageWinsAndInlineOrRemoteOnesAreSkipped() {
        val xhtml = EpubFixtures.xhtml(
            "cover",
            """<img src="data:image/png;base64,AAAA"/><img src="https://example.org/c.jpg"/><img src=""/>
<img src="../img/front.png"/><img src="../img/back.png"/>""",
        )
        assertEquals("OEBPS/img/front.png", EpubCover.pageImageHref("OEBPS/Text/c.xhtml", xhtml))
    }

    @Test fun noImageOrBrokenXmlGivesNull() {
        assertNull(EpubCover.pageImageHref("c.xhtml", EpubFixtures.xhtml("c", "<p></p>")))
        assertNull(EpubCover.pageImageHref("c.xhtml", "<<<not xml"))
    }

    private fun coverBook(name: String, coverBody: String, images: Map<String, String>, declaredCover: String?): File {
        val declared = declaredCover?.let {
            """<item id="cov" href="$it" media-type="image/jpeg" properties="cover-image"/>"""
        }.orEmpty()
        return EpubFixtures.write(
            tmp.root, "$name.epub",
            linkedMapOf(
                "META-INF/container.xml" to EpubFixtures.container("OEBPS/content.opf"),
                "OEBPS/content.opf" to """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="uid">x</dc:identifier><dc:title>$name</dc:title></metadata>
  <manifest>
    <item id="c" href="Text/cover.xhtml" media-type="application/xhtml+xml"/>
    <item id="t" href="Text/one.xhtml" media-type="application/xhtml+xml"/>$declared
  </manifest>
  <spine><itemref idref="c"/><itemref idref="t"/></spine>
</package>""",
                "OEBPS/Text/cover.xhtml" to EpubFixtures.xhtml("cover", coverBody),
                "OEBPS/Text/one.xhtml" to EpubFixtures.xhtml("one", "<h1>One</h1><p>Call me Ishmael.</p>"),
            ) + images.mapKeys { "OEBPS/${it.key}" },
        )
    }

    @Test fun candidatesPutThePageOwnImageFirstThenTheDeclaredCover() {
        val file = coverBook(
            "both", """<img src="../Images/page.jpg"/>""",
            mapOf("Images/page.jpg" to "jpeg", "Images/declared.jpg" to "jpeg"), declaredCover = "Images/declared.jpg",
        )
        val chapters = BookIndexer.index(file).chapters
        assertEquals(0, chapters[0].charCount)
        assertEquals(listOf("OEBPS/Images/page.jpg", "OEBPS/Images/declared.jpg"), BookIndexer.coverImageCandidates(file, chapters[0]))
    }

    @Test fun candidatesSkipMissingEntriesAndDuplicates() {
        val missing = coverBook("missing", """<img src="../Images/gone.jpg"/>""", mapOf("Images/c.jpg" to "jpeg"), "Images/c.jpg")
        assertEquals(listOf("OEBPS/Images/c.jpg"), BookIndexer.coverImageCandidates(missing, BookIndexer.index(missing).chapters[0]))
        val same = coverBook("same", """<img src="../Images/c.jpg"/>""", mapOf("Images/c.jpg" to "jpeg"), "Images/c.jpg")
        assertEquals(listOf("OEBPS/Images/c.jpg"), BookIndexer.coverImageCandidates(same, BookIndexer.index(same).chapters[0]))
    }

    @Test fun aBlankPageWithNoImageAnywhereHasNoCandidates() {
        val blank = coverBook("blank", "<p> </p>", emptyMap(), declaredCover = null)
        val chapters = BookIndexer.index(blank).chapters
        assertEquals(0, chapters[0].charCount)
        assertTrue(BookIndexer.coverImageCandidates(blank, chapters[0]).isEmpty())
    }

    @Test fun anUnreadableFileHasNoCandidates() {
        val junk = File(tmp.root, "junk.epub").apply { writeText("not a zip") }
        val chapter = app.dinle.core.model.Chapter(0, "OEBPS/Text/cover.xhtml", "Cover", 0, 0)
        assertTrue(BookIndexer.coverImageCandidates(junk, chapter).isEmpty())
    }
}
