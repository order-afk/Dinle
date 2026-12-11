package app.dinle.core.epub

import app.dinle.core.model.Chapter
import org.junit.Assert.assertEquals
import org.junit.Test

class TocNavigationTest {
    private fun chapters(vararg counts: Int): List<Chapter> {
        var start = 0
        return counts.mapIndexed { i, c ->
            Chapter(index = i, href = "c$i.xhtml", title = "Ch $i", charCount = c, startCharInBook = start).also { start += c }
        }
    }

    private fun node(title: String, chapter: Int, offset: Int = 0, vararg children: TocNode): TocNode =
        TocNode(title, chapter, if (offset > 0) "f$offset" else null, offset, children.toList())

    /**
     *  [0] Title (1,0)
     *  [1] ACT I (2,0)
     *        [1,0] SCENE I (2,0)      ← same position as its parent: the deeper one is active
     *        [1,1] SCENE II (2,500)
     *        [1,2] SCENE III (2,900)
     *              [1,2,0] Part (2,950)
     *  [2] ACT II (3,40)
     */
    private val tree = listOf(
        node("Title", 1),
        node("ACT I", 2, 0,
            node("SCENE I", 2, 0),
            node("SCENE II", 2, 500),
            node("SCENE III", 2, 900, node("Part", 2, 950)),
        ),
        node("ACT II", 3, 40),
    )

    // --- contentsTree ------------------------------------------------------------------------------------------

    @Test
    fun contentsTreeReturnsTheTocWhenNotEmpty() {
        assertEquals(tree, TocNavigation.contentsTree(chapters(0, 10, 10, 10), tree))
    }

    @Test
    fun flatFallbackSkipsTextlessChapters() {
        val flat = TocNavigation.contentsTree(chapters(0, 10, 0, 7), emptyList())
        assertEquals(
            listOf(TocNode("Ch 1", 1, null, 0, emptyList()), TocNode("Ch 3", 3, null, 0, emptyList())),
            flat,
        )
    }

    @Test
    fun flatFallbackKeepsAllWhenEveryChapterIsTextless() {
        assertEquals(listOf(0, 1, 2), TocNavigation.contentsTree(chapters(0, 0, 0), emptyList()).map { it.chapterIndex })
    }

    @Test
    fun flatFallbackOfNoChaptersIsEmpty() {
        assertEquals(emptyList<TocNode>(), TocNavigation.contentsTree(emptyList(), emptyList()))
    }

    // --- activePath --------------------------------------------------------------------------------------------

    @Test
    fun activePathOnEmptyTreeIsEmpty() {
        assertEquals(emptyList<Int>(), TocNavigation.activePath(emptyList(), 3, 10))
    }

    @Test
    fun activePathBeforeTheFirstNodeIsTheFirstRoot() {
        assertEquals(listOf(0), TocNavigation.activePath(tree, 0, 0))
        assertEquals(listOf(0), TocNavigation.activePath(tree, 0, 999))
    }

    @Test
    fun activePathAtANode() {
        assertEquals(listOf(0), TocNavigation.activePath(tree, 1, 0))
        assertEquals(listOf(1, 0), TocNavigation.activePath(tree, 2, 0)) // deepest of equal positions
        assertEquals(listOf(1, 1), TocNavigation.activePath(tree, 2, 500))
        assertEquals(listOf(1, 2, 0), TocNavigation.activePath(tree, 2, 950))
        assertEquals(listOf(2), TocNavigation.activePath(tree, 3, 40))
    }

    @Test
    fun activePathBetweenNodes() {
        assertEquals(listOf(0), TocNavigation.activePath(tree, 1, 12_345))
        assertEquals(listOf(1, 1), TocNavigation.activePath(tree, 2, 899))
        assertEquals(listOf(1, 2), TocNavigation.activePath(tree, 2, 949))
        assertEquals(listOf(1, 2, 0), TocNavigation.activePath(tree, 3, 39)) // earlier in chapter 3 than ACT II
    }

    @Test
    fun activePathAfterTheLastNode() {
        assertEquals(listOf(2), TocNavigation.activePath(tree, 3, 100_000))
        assertEquals(listOf(2), TocNavigation.activePath(tree, 9, 0))
    }

    @Test
    fun activePathOnFlatFallback() {
        val flat = TocNavigation.contentsTree(chapters(0, 10, 10, 10), emptyList())
        assertEquals(listOf(0), TocNavigation.activePath(flat, 0, 0)) // the skipped cover: first root
        assertEquals(listOf(1), TocNavigation.activePath(flat, 2, 5))
        assertEquals(listOf(2), TocNavigation.activePath(flat, 3, 0))
    }

    // --- firstOpenPosition -------------------------------------------------------------------------------------

    @Test
    fun normalBookOpensAtTheStart() {
        val chapters = chapters(10, 20)
        assertEquals(0 to 0, TocNavigation.firstOpenPosition(chapters, listOf(node("Two", 1, 5))))
        assertEquals(0 to 0, TocNavigation.firstOpenPosition(chapters, TocNavigation.contentsTree(chapters, emptyList())))
    }

    @Test
    fun coverFirstWithTocOpensAtTheFirstNodeWithText() {
        val chapters = chapters(0, 0, 30, 40)
        val toc = listOf(
            node("Cover", 0),
            node("Images", 1, 0, node("Plate", 1, 0)),
            node("Part", 2, 0, node("Start", 2, 12)),
        )
        // The first node pointing at a chapter with text, in document order: "Part" (2, 0).
        assertEquals(2 to 0, TocNavigation.firstOpenPosition(chapters, toc))
        val deep = listOf(node("Cover", 0, 0, node("Begin", 3, 25)), node("Later", 2, 0))
        assertEquals(3 to 25, TocNavigation.firstOpenPosition(chapters, deep))
    }

    @Test
    fun coverFirstWithoutTocOpensAtTheFirstChapterWithText() {
        val chapters = chapters(0, 0, 30)
        assertEquals(2 to 0, TocNavigation.firstOpenPosition(chapters, TocNavigation.contentsTree(chapters, emptyList())))
        assertEquals(2 to 0, TocNavigation.firstOpenPosition(chapters, emptyList()))
        // A TOC that only points at textless chapters is no help either.
        assertEquals(2 to 0, TocNavigation.firstOpenPosition(chapters, listOf(node("Cover", 0), node("Plate", 1))))
    }

    @Test
    fun textlessOrEmptyBooksOpenAtZero() {
        assertEquals(0 to 0, TocNavigation.firstOpenPosition(chapters(0, 0), emptyList()))
        assertEquals(0 to 0, TocNavigation.firstOpenPosition(emptyList(), emptyList()))
    }
}
