package app.dinle.core.epub

import app.dinle.core.model.BookLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class XhtmlAnchorsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun anchors(body: String): AnchoredBlocks = XhtmlBlockExtractor.extractWithAnchors(EpubFixtures.xhtml("t", body))

    private fun AnchoredBlocks.textAt(id: String): String = blocks[anchors.getValue(id)].text

    @Test
    fun inlineAnchorMapsToItsParagraph() {
        val a = anchors("""<p>First.</p><p>Second <a id="mid"></a>half and <span id="sp">span</span> end.</p><p>Third.</p>""")
        assertEquals("Second half and span end.", a.textAt("mid"))
        assertEquals("Second half and span end.", a.textAt("sp"))
    }

    @Test
    fun containerIdMapsToItsFirstEmittedText() {
        val a = anchors("""<p>Before.</p><div id="sec"><div><p id="empty"> </p><h2>Heading</h2><p>Body.</p></div></div>""")
        assertEquals("Heading", a.textAt("sec"))
        assertEquals("Heading", a.textAt("empty")) // an empty block: the next block emitted after it
    }

    @Test
    fun containerWithDirectTextMapsToThatText() {
        val a = anchors("""<p>Before.</p><div id="d">Loose text<p>Para.</p></div>""")
        assertEquals("Loose text", a.textAt("d"))
    }

    @Test
    fun aNameAndEmptyAnchorParagraphs() {
        val a = anchors("""<p>Intro.</p><p><a name="n1"></a></p><h3>Target</h3><h3><a name="n2"/>Inside</h3>""")
        assertEquals("Target", a.textAt("n1"))
        assertEquals("Inside", a.textAt("n2"))
    }

    @Test
    fun blockElementIdDoesNotLandOnPrecedingLooseText() {
        val a = anchors("""<div>Loose before<h2 id="h">Heading</h2></div>""")
        assertEquals("Heading", a.textAt("h"))
    }

    @Test
    fun droppedSubtreesAreIgnored() {
        val a = anchors(
            """<p>Text<a epub:type="noteref" id="ref1" href="#fn1">1</a> more.</p>
<aside epub:type="footnote" id="fn1"><p id="fnp">Footnote body.</p></aside>
<nav id="navid"><p id="inav">Nav text</p></nav>
<script id="scr">var x;</script>
<p><img id="img" src="x.png"/>Caption.</p>
<sup id="sup">2</sup>
<p id="after">After.</p>""",
        )
        for (id in listOf("ref1", "fn1", "fnp", "navid", "inav", "scr", "img", "sup")) {
            assertFalse("$id should be ignored", id in a.anchors)
        }
        assertEquals("After.", a.textAt("after"))
        assertFalse(a.blocks.any { "Footnote" in it.text || "Nav text" in it.text })
    }

    @Test
    fun anchorWithNoBlockAfterItIsUnresolved() {
        val a = anchors("""<p>Only.</p><p id="tail"><a id="tail2"></a></p>""")
        assertFalse("tail" in a.anchors)
        assertFalse("tail2" in a.anchors)
    }

    @Test
    fun firstOccurrenceOfADuplicateIdWins() {
        val a = anchors("""<p id="dup">One.</p><p id="dup">Two.</p>""")
        assertEquals("One.", a.textAt("dup"))
    }

    @Test
    fun charOffsetsAreBlockStartsInTheAssembledText() {
        val a = anchors("""<h1 id="h">Title</h1><p>Para <b id="b">bold</b>.</p><p id="last">Last one.</p>""")
        val ct = BookIndexer.assemble(0, a.blocks, BookLanguage.EN)
        val offsets = a.charOffsets()
        assertEquals(mapOf("h" to 0, "b" to "Title\n".length, "last" to "Title\nPara bold.\n".length), offsets)
        for ((id, offset) in offsets) {
            assertEquals(ct.blocks[a.anchors.getValue(id)].start, offset)
        }
    }

    /** The anchor walk shares extract()'s walk: its blocks must be identical for every fixture chapter. */
    @Test
    fun extractAndAnchorWalkAgreeOnEveryFixtureDocument() {
        val files = listOf(
            EpubFixtures.epub2(tmp.root),
            EpubFixtures.epub3(tmp.root),
            TocFixtures.hamlet(tmp.root, TocFixtures.TocKind.NAV),
        )
        var docs = 0
        for (file in files) {
            for (xhtml in xhtmlEntries(file)) {
                val walked = XhtmlBlockExtractor.extractWithAnchors(xhtml)
                assertEquals(XhtmlBlockExtractor.extract(xhtml), walked.blocks)
                docs++
            }
        }
        assertTrue(docs >= 12)
        val samples = listOf(
            "<p>a<br/>b</p><blockquote><p>q</p></blockquote><ul><li>x <em>y</em></li></ul><pre>p  re</pre>",
            "<div>loose<section><h2>h</h2>tail<p>p</p></section>more</div>",
            "",
        )
        for (s in samples) assertEquals(XhtmlBlockExtractor.extract(s), XhtmlBlockExtractor.extractWithAnchors(s).blocks)
    }

    private fun xhtmlEntries(file: File): List<String> = ZipFile(file).use { zip ->
        zip.entries().asSequence().filter { it.name.endsWith(".xhtml") }
            .map { zip.getInputStream(it).use { s -> s.readBytes().toString(Charsets.UTF_8) } }.toList()
    }
}
