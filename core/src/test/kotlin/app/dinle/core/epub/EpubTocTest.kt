package app.dinle.core.epub

import app.dinle.core.epub.TocFixtures.Doc
import app.dinle.core.epub.TocFixtures.TocKind
import app.dinle.core.model.BlockKind
import app.dinle.core.model.BookLanguage
import app.dinle.core.model.Chapter
import app.dinle.core.model.ChapterText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EpubTocTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun chapters(file: File): List<Chapter> = BookIndexer.index(file).chapters

    private fun text(file: File, chapter: Chapter): ChapterText = BookIndexer.chapterText(file, chapter, BookLanguage.EN)

    /** Title, chapterIndex, fragment and children only: compact shape for assertions. */
    private fun shape(nodes: List<TocNode>): List<Any> = nodes.map { n ->
        if (n.children.isEmpty()) "${n.title}@${n.chapterIndex}#${n.fragmentId}"
        else listOf("${n.title}@${n.chapterIndex}#${n.fragmentId}", shape(n.children))
    }

    private fun flatten(nodes: List<TocNode>): List<TocNode> = nodes.flatMap { listOf(it) + flatten(it.children) }

    private fun depth(nodes: List<TocNode>): Int = if (nodes.isEmpty()) 0 else 1 + nodes.maxOf { depth(it.children) }

    private val romans = listOf("I", "II", "III", "IV", "V")

    // --- Hamlet -----------------------------------------------------------------------------------------------

    @Test
    fun hamletNavTreeShapeAndOffsets() {
        val file = TocFixtures.hamlet(tmp.root, TocKind.NAV)
        val chapters = chapters(file)
        assertEquals(
            listOf("OEBPS/Text/cover.xhtml", "OEBPS/Text/title.xhtml", "OEBPS/Text/act1.xhtml", "OEBPS/Text/act2.xhtml"),
            chapters.map { it.href },
        )
        assertEquals(0, chapters[0].charCount)

        val tree = BookIndexer.toc(file, chapters)
        assertEquals(
            listOf(
                "THE TRAGEDY OF HAMLET, PRINCE OF DENMARK@1#null",
                "Dramatis Personæ@1#persons",
                listOf("ACT I@2#null", (1..5).map { "SCENE ${romans[it - 1]}@2#scene$it" }),
                listOf("ACT II@3#act2", listOf("SCENE I@3#scene1", "SCENE II@3#scene2")),
            ),
            shape(tree),
        )

        val title = text(file, chapters[1])
        assertTrue(title.text.substring(tree[1].charOffset).startsWith("Dramatis Personæ"))

        val act1 = text(file, chapters[2])
        assertEquals(0, tree[2].charOffset)
        assertTrue(act1.text.startsWith("ACT I"))
        tree[2].children.forEachIndexed { i, scene ->
            val offset = scene.charOffset
            assertTrue("scene ${i + 1} offset > 0", offset > 0)
            assertTrue(act1.text.substring(offset).startsWith("SCENE ${romans[i]}."))
            val block = act1.blocks.single { it.start == offset }
            assertEquals(BlockKind.HEADING, block.kind)
        }
        // Strictly increasing: each scene lands on its own heading.
        assertEquals(tree[2].children.map { it.charOffset }.sorted().distinct(), tree[2].children.map { it.charOffset })

        val act2 = text(file, chapters[3])
        assertEquals(0, tree[3].charOffset)
        tree[3].children.forEachIndexed { i, scene ->
            assertTrue(act2.text.substring(scene.charOffset).startsWith("SCENE ${romans[i]}."))
            assertEquals(BlockKind.HEADING, act2.blocks.single { it.start == scene.charOffset }.kind)
        }
    }

    @Test
    fun hamletNcxTwinGivesTheSameTree() {
        val nav = TocFixtures.hamlet(tmp.root, TocKind.NAV).let { BookIndexer.toc(it, chapters(it)) }
        val ncx = TocFixtures.hamlet(tmp.root, TocKind.NCX).let { BookIndexer.toc(it, chapters(it)) }
        assertTrue(nav.isNotEmpty())
        assertEquals(nav, ncx)
    }

    @Test
    fun hamletWithoutTocFallsBackToFlatListWithoutTheCover() {
        val file = TocFixtures.hamlet(tmp.root, TocKind.NONE)
        val chapters = chapters(file)
        val toc = BookIndexer.toc(file, chapters)
        assertEquals(emptyList<TocNode>(), toc)
        val tree = TocNavigation.contentsTree(chapters, toc)
        assertEquals(listOf(1, 2, 3), tree.map { it.chapterIndex })
        assertEquals(chapters.drop(1).map { it.title }, tree.map { it.title })
        assertTrue(tree.all { it.charOffset == 0 && it.children.isEmpty() && it.fragmentId == null })
        assertEquals(1 to 0, TocNavigation.firstOpenPosition(chapters, tree))
    }

    @Test
    fun hamletFirstOpenAndActivePathOverTheRealTree() {
        val file = TocFixtures.hamlet(tmp.root, TocKind.NAV)
        val chapters = chapters(file)
        val tree = TocNavigation.contentsTree(chapters, BookIndexer.toc(file, chapters))
        assertEquals(1 to 0, TocNavigation.firstOpenPosition(chapters, tree))
        val scene3 = tree[2].children[2]
        assertEquals(listOf(2, 2), TocNavigation.activePath(tree, 2, scene3.charOffset))
        assertEquals(listOf(2, 2), TocNavigation.activePath(tree, 2, scene3.charOffset + 5))
        assertEquals(listOf(2), TocNavigation.activePath(tree, 2, 0))
        assertEquals(listOf(0), TocNavigation.activePath(tree, 0, 0))
        assertEquals(listOf(3, 1), TocNavigation.activePath(tree, 3, 100_000))
    }

    // --- NCX only, paths, encodings ----------------------------------------------------------------------------

    @Test
    fun ncxOnlyBook() {
        val file = EpubFixtures.epub2(tmp.root)
        val chapters = chapters(file)
        val tree = BookIndexer.toc(file, chapters)
        // notes.xhtml is non-linear: its entry gets no node.
        assertEquals(
            listOf("Birinci Bölüm@0#start", listOf("İkinci Bölüm@1#null", listOf("Alt Başlık@1#alt"))),
            shape(tree),
        )
        assertEquals(0, tree[0].charOffset)
        val c2 = text(file, chapters[1])
        assertTrue(c2.text.substring(tree[1].children[0].charOffset).startsWith("Alt"))
    }

    @Test
    fun relativeAndPercentEncodedPaths() {
        val docs = listOf(
            Doc("a1", "Text/Act%20One.xhtml", """<h1>Act One</h1><p>Intro.</p><h2 id="scène-1">Scène one</h2><p>Body.</p>
<h2 id="a+b">Plus scene</h2><p>More.</p>""", entry = "Text/Act One.xhtml"),
            Doc("a2", "Text/B%C3%B6l%C3%BCm.xhtml", """<p>Önce.</p><h2 id="end">End</h2>""", entry = "Text/Bölüm.xhtml"),
        )
        val nav = TocFixtures.navDoc("""<ol>
  <li><a href="../text/act%20one.xhtml">Act One</a><ol>
    <li><a href="../Text/Act%20One.xhtml#sc%C3%A8ne-1">Scène 1</a></li>
    <li><a href="./../Text/Act%20One.xhtml#a+b">Plus</a></li>
  </ol></li>
  <li><a href="../Text/B%C3%B6l%C3%BCm.xhtml?v=1#end">  Bölüm&#160;sonu </a></li>
</ol>""")
        val file = TocFixtures.book(tmp.root, "encoded", docs, navHref = "Nav/nav.xhtml", nav = nav)
        val chapters = chapters(file)
        val tree = BookIndexer.toc(file, chapters)
        assertEquals(
            listOf(listOf("Act One@0#null", listOf("Scène 1@0#scène-1", "Plus@0#a+b")), "Bölüm sonu@1#end"),
            shape(tree),
        )
        val a1 = text(file, chapters[0])
        assertTrue(a1.text.substring(tree[0].children[0].charOffset).startsWith("Scène one"))
        assertTrue(a1.text.substring(tree[0].children[1].charOffset).startsWith("Plus scene"))
        assertTrue(text(file, chapters[1]).text.substring(tree[1].charOffset).startsWith("End"))
    }

    @Test
    fun sameDocumentFragmentPointsIntoTheNavFileWhenItIsInTheSpine() {
        val docs = listOf(Doc("c1", "c1.xhtml", "<p>One.</p>"))
        val nav = TocFixtures.navDoc("""<ol><li><a href="c1.xhtml">One</a></li><li><a href="#toc">Contents</a></li></ol>""")
        val file = TocFixtures.book(tmp.root, "selfref", docs, nav = nav)
        // The nav is not in the spine, so "#toc" maps to nothing and is dropped.
        assertEquals(listOf("One@0#null"), shape(BookIndexer.toc(file, chapters(file))))
    }

    // --- Dropped entries lift their children ------------------------------------------------------------------

    @Test
    fun deadHrefsEmptyLabelsAndSpanHeadingsLiftTheirChildren() {
        val docs = listOf(
            Doc("c1", "c1.xhtml", """<h1>One</h1><p id="x">Para.</p>"""),
            Doc("c2", "c2.xhtml", """<h1>Two</h1><p id="y">Para two.</p>"""),
            Doc("app", "app.xhtml", """<p>Appendix.</p>""", linear = false),
        )
        val nav = TocFixtures.navDoc("""<ol>
  <li><a href="missing.xhtml">Gone</a><ol><li><a href="c1.xhtml#x">Lifted from dead</a></li></ol></li>
  <li><span>Part One</span><ol>
    <li><a href="c1.xhtml">One</a><ol>
      <li><a href="c2.xhtml">   </a><ol><li><a href="c2.xhtml#y">Lifted from empty</a></li></ol></li>
    </ol></li>
  </ol></li>
  <li><a href="app.xhtml">Appendix</a><ol><li><a href="c2.xhtml">Two</a></li></ol></li>
  <li><a>No href</a><ol><li><a href="c2.xhtml#nope">Unknown fragment</a></li></ol></li>
  <li><a href="">Empty href</a></li>
</ol>""")
        val file = TocFixtures.book(tmp.root, "dead", docs, nav = nav)
        val chapters = chapters(file)
        val tree = BookIndexer.toc(file, chapters)
        assertEquals(
            listOf(
                "Lifted from dead@0#x",
                listOf("One@0#null", listOf("Lifted from empty@1#y")),
                "Two@1#null",
                "Unknown fragment@1#nope",
            ),
            shape(tree),
        )
        val c1 = text(file, chapters[0])
        assertTrue(c1.text.substring(tree[0].charOffset).startsWith("Para."))
        assertEquals(0, tree[3].charOffset) // fragment not found → 0
    }

    @Test
    fun depthIsCappedAtEightWithDeeperEntriesFlattenedUnderTheDepthEightNode() {
        val body = (1..12).joinToString("") { """<h2 id="d$it">Level $it</h2><p>Text $it.</p>""" }
        val docs = listOf(Doc("c1", "c1.xhtml", body))
        fun li(level: Int): String {
            val nested = if (level < 12) "<ol>${li(level + 1)}</ol>" else ""
            val entry = """<li><a href="c1.xhtml#d$level">L$level</a>$nested</li>"""
            // An un-linked wrapper around level 3 is dropped, so it must not count towards the depth.
            return if (level == 3) "<li><span>wrap</span><ol>$entry</ol></li>" else entry
        }
        val nav = TocFixtures.navDoc("<ol>${li(1)}</ol>")
        val file = TocFixtures.book(tmp.root, "deep", docs, nav = nav)
        val tree = BookIndexer.toc(file, chapters(file))
        assertEquals(EpubToc.MAX_DEPTH + 1, depth(tree))
        var node = tree.single()
        for (level in 1 until EpubToc.MAX_DEPTH) {
            assertEquals("L$level", node.title)
            node = node.children.single()
        }
        assertEquals("L8", node.title)
        assertEquals(listOf("L9", "L10", "L11", "L12"), node.children.map { it.title })
        assertTrue(node.children.all { it.children.isEmpty() })
        val text = text(file, chapters(file)[0]).text
        for (n in flatten(tree)) assertTrue(text.substring(n.charOffset).startsWith("Level ${n.title.drop(1)}"))
    }

    @Test
    fun runawayNestingDoesNotThrow() {
        val docs = listOf(Doc("c1", "c1.xhtml", "<p>One.</p>"))
        val depth = 3000
        val ol = buildString {
            repeat(depth) { append("""<ol><li><a href="c1.xhtml">E$it</a>""") }
            repeat(depth) { append("</li></ol>") }
        }
        val file = TocFixtures.book(tmp.root, "runaway", docs, nav = TocFixtures.navDoc(ol))
        val tree = BookIndexer.toc(file, chapters(file))
        assertEquals(EpubToc.MAX_DEPTH + 1, depth(tree))
        // jsoup itself stops nesting at its parser depth limit, so not every entry survives parsing.
        assertTrue(flatten(tree).size in 200..depth)
    }

    // --- Malformed, missing, none ------------------------------------------------------------------------------

    private val plainDocs = listOf(
        Doc("cover", "cover.xhtml", """<img src="cover.jpg" alt="Cover"/>"""),
        Doc("c1", "c1.xhtml", "<h1>One</h1><p>First.</p>"),
        Doc("c2", "c2.xhtml", "<h1>Two</h1><p>Second.</p>"),
    )

    private fun assertFlatFallback(file: File) {
        val chapters = chapters(file)
        val toc = BookIndexer.toc(file, chapters)
        assertEquals(emptyList<TocNode>(), toc)
        assertEquals(listOf(1, 2), TocNavigation.contentsTree(chapters, toc).map { it.chapterIndex })
    }

    @Test
    fun garbageNavGivesEmptyList() {
        assertFlatFallback(TocFixtures.book(tmp.root, "garbage", plainDocs, nav = "<<<this is >not xml at all &&&"))
    }

    @Test
    fun navMissingFromTheZipGivesEmptyList() {
        assertFlatFallback(TocFixtures.book(tmp.root, "navmissing", plainDocs, navInManifestOnly = true))
    }

    @Test
    fun noTocGivesEmptyList() {
        assertFlatFallback(TocFixtures.book(tmp.root, "notoc", plainDocs))
    }

    @Test
    fun navWithoutATocNavAndAnNcxWithoutNavMapGiveEmptyList() {
        val nav = EpubFixtures.xhtml("nav", """<nav epub:type="landmarks"><ol><li><a href="c1.xhtml">L</a></li></ol></nav>""")
        val ncx = """<?xml version="1.0"?><ncx><docTitle><text>x</text></docTitle></ncx>"""
        assertFlatFallback(TocFixtures.book(tmp.root, "nottoc", plainDocs, nav = nav, ncx = ncx))
    }

    @Test
    fun brokenOrUnreadableFilesNeverThrow() {
        assertEquals(emptyList<TocNode>(), BookIndexer.toc(File(tmp.root, "missing.epub"), emptyList()))
        val notZip = File(tmp.root, "not-a-zip.epub").apply { writeText("plain text") }
        assertEquals(emptyList<TocNode>(), BookIndexer.toc(notZip, emptyList()))
        val noContainer = EpubFixtures.write(tmp.root, "nocontainer.epub", mapOf("OEBPS/x.xhtml" to "<p>x</p>"))
        assertEquals(emptyList<TocNode>(), BookIndexer.toc(noContainer, emptyList()))
    }

    @Test
    fun unclosedTagsAreRecoveredWithoutThrowing() {
        val nav = EpubFixtures.xhtml("nav", """<nav epub:type="toc"><ol><li><a href="c1.xhtml">One<li><a href="c2.xhtml#zz">Two</ol>""")
        val file = TocFixtures.book(tmp.root, "unclosed", plainDocs, nav = nav)
        val tree = BookIndexer.toc(file, chapters(file))
        // Whatever jsoup recovers, every node maps onto a real chapter, and nothing throws.
        assertTrue(flatten(tree).all { it.chapterIndex in 1..2 && it.title.isNotEmpty() && it.charOffset == 0 })
        assertTrue(flatten(tree).any { it.title.startsWith("One") })
    }

    @Test
    fun navWithNoMappedEntryFallsBackToNcx() {
        val nav = TocFixtures.navDoc("""<ol><li><a href="gone.xhtml">Gone</a></li></ol>""")
        val ncx = TocFixtures.ncxDoc(TocFixtures.navPoint("Second", "c2.xhtml"))
        val file = TocFixtures.book(tmp.root, "navdead-ncx", plainDocs, nav = nav, ncx = ncx)
        assertEquals(listOf("Second@2#null"), shape(BookIndexer.toc(file, chapters(file))))
    }

    @Test
    fun navWinsOverNcx() {
        val nav = TocFixtures.navDoc("""<ol><li><a href="c1.xhtml">From nav</a></li></ol>""")
        val ncx = TocFixtures.ncxDoc(TocFixtures.navPoint("From ncx", "c2.xhtml"))
        val file = TocFixtures.book(tmp.root, "both", plainDocs, nav = nav, ncx = ncx)
        assertEquals(listOf("From nav@1#null"), shape(BookIndexer.toc(file, chapters(file))))
    }

    @Test
    fun allTextlessBookKeepsEveryChapterInTheFallback() {
        val docs = listOf(
            Doc("i1", "i1.xhtml", """<img src="a.jpg" alt="A"/>"""),
            Doc("i2", "i2.xhtml", """<div><svg><text>vector</text></svg></div>"""),
        )
        val file = TocFixtures.book(tmp.root, "textless", docs)
        val chapters = chapters(file)
        assertTrue(chapters.all { it.charCount == 0 })
        val tree = TocNavigation.contentsTree(chapters, BookIndexer.toc(file, chapters))
        assertEquals(listOf(0, 1), tree.map { it.chapterIndex })
        assertEquals(0 to 0, TocNavigation.firstOpenPosition(chapters, tree))
    }

    @Test
    fun onlyChaptersTargetedWithAFragmentAreRead() {
        assertEquals(
            mapOf(2 to setOf("a", "b"), 4 to setOf("c")),
            EpubToc.fragmentTargets(
                listOf(
                    TocNode("x", 1, null, 0, listOf(TocNode("y", 2, "a", 0, emptyList()))),
                    TocNode("z", 2, "b", 0, listOf(TocNode("w", 4, "c", 0, emptyList()))),
                    TocNode("v", 3, null, 0, emptyList()),
                ),
            ),
        )
    }

    @Test
    fun fragmentlessNodeKeepsFragmentNull() {
        val file = TocFixtures.hamlet(tmp.root, TocKind.NAV)
        assertNull(BookIndexer.toc(file, chapters(file))[2].fragmentId)
    }
}
