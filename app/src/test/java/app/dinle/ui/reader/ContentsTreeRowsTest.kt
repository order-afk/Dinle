package app.dinle.ui.reader

import app.dinle.core.epub.TocNavigation
import app.dinle.core.epub.TocNode
import app.dinle.core.model.Chapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentsTreeRowsTest {
    private fun node(title: String, chapter: Int, offset: Int = 0, children: List<TocNode> = emptyList()): TocNode =
        TocNode(title, chapter, if (offset == 0) null else "s$offset", offset, children)

    /** Hamlet-like: cover at spine 0 (not in the TOC), ACT I in spine 1 with five scenes, ACT II in spine 2 with two. */
    private val hamlet: List<TocNode> = listOf(
        node("Dramatis Personae", 1),
        node(
            "ACT I", 1, 100,
            listOf(
                node("SCENE I", 1, 120),
                node("SCENE II", 1, 900),
                node("SCENE III", 1, 2100),
                node("SCENE IV", 1, 3000),
                node("SCENE V", 1, 3800),
            ),
        ),
        node("ACT II", 2, 0, listOf(node("SCENE I", 2, 40), node("SCENE II", 2, 1500))),
    )

    private val chapters: List<Chapter> = listOf(
        Chapter(0, "cover.xhtml", "Cover", 0, 0),
        Chapter(1, "act1.xhtml", "Act I", 5000, 0),
        Chapter(2, "act2.xhtml", "Act II", 4000, 5000),
    )

    private fun titles(rows: List<TreeRow>): List<String> = rows.map { "${it.depth}:${it.node.title}" }

    @Test
    fun collapsedTreeShowsOnlyRoots() {
        val rows = visibleRows(hamlet, emptySet())
        assertEquals(listOf("0:Dramatis Personae", "0:ACT I", "0:ACT II"), titles(rows))
        assertEquals(listOf("0", "1", "2"), rows.map { it.key })
        assertEquals(listOf(false, true, true), rows.map { it.hasChildren })
        assertTrue(rows.none { it.isExpanded })
    }

    @Test
    fun expandingActIShowsItsFiveScenesInDocumentOrder() {
        val rows = visibleRows(hamlet, setOf("1"))
        assertEquals(
            listOf(
                "0:Dramatis Personae", "0:ACT I",
                "1:SCENE I", "1:SCENE II", "1:SCENE III", "1:SCENE IV", "1:SCENE V",
                "0:ACT II",
            ),
            titles(rows),
        )
        assertEquals(listOf("1/0", "1/1", "1/2", "1/3", "1/4"), rows.subList(2, 7).map { it.key })
        assertTrue(rows[1].isExpanded)
        assertFalse(rows[7].isExpanded)
    }

    @Test
    fun expandingBothActsShowsEveryNode() {
        val rows = visibleRows(hamlet, setOf("1", "2"))
        assertEquals(10, rows.size)
        assertEquals(listOf("1:SCENE I", "1:SCENE II"), titles(rows.takeLast(2)))
        assertEquals(listOf("2/0", "2/1"), rows.takeLast(2).map { it.key })
    }

    @Test
    fun collapsingAParentHidesAllDescendantsEvenIfTheyStayExpanded() {
        val deep = listOf(
            node("Part", 0, 0, listOf(node("Act", 0, 10, listOf(node("Scene", 0, 20, listOf(node("Line", 0, 30))))))),
            node("Epilogue", 1),
        )
        val open = visibleRows(deep, setOf("0", "0/0", "0/0/0"))
        assertEquals(listOf("0:Part", "1:Act", "2:Scene", "3:Line", "0:Epilogue"), titles(open))
        // The descendants' keys stay in the set; collapsing the root alone hides the whole branch.
        val closed = visibleRows(deep, setOf("0/0", "0/0/0"))
        assertEquals(listOf("0:Part", "0:Epilogue"), titles(closed))
        // A collapsed middle level hides everything under it.
        assertEquals(listOf("0:Part", "1:Act", "0:Epilogue"), titles(visibleRows(deep, setOf("0", "0/0/0"))))
    }

    @Test
    fun aLeafKeyInTheSetIsNotExpanded() {
        val rows = visibleRows(hamlet, setOf("0", "1/2"))
        assertEquals(3, rows.size)
        assertFalse(rows[0].isExpanded)
    }

    @Test
    fun initialExpandedOpensEveryAncestorOfANestedActivePath() {
        // Reading in ACT I, SCENE III.
        val path = TocNavigation.activePath(hamlet, 1, 2500)
        assertEquals(listOf(1, 2), path)
        val expanded = initialExpanded(path)
        assertEquals(setOf("1"), expanded)
        val rows = visibleRows(hamlet, expanded)
        assertEquals(4, rowIndexFor(rows, path))
        assertEquals("SCENE III", rows[4].node.title)

        val deeper = initialExpanded(listOf(0, 3, 1, 2))
        assertEquals(setOf("0", "0/3", "0/3/1"), deeper)
    }

    @Test
    fun initialExpandedLeavesTheActiveNodeAndRootsClosed() {
        // At ACT II's own start (before its first scene) only the root is active: nothing opens.
        val path = TocNavigation.activePath(hamlet, 2, 0)
        assertEquals(listOf(2), path)
        assertTrue(initialExpanded(path).isEmpty())
        assertTrue(initialExpanded(emptyList()).isEmpty())
    }

    @Test
    fun rowIndexFallsBackToTheDeepestVisibleAncestor() {
        val rows = visibleRows(hamlet, emptySet())
        assertEquals(1, rowIndexFor(rows, listOf(1, 3)))
        assertEquals(-1, rowIndexFor(rows, emptyList()))
    }

    @Test
    fun keysAreStableIndexPaths() {
        assertEquals("0/2/1", tocKey(listOf(0, 2, 1)))
        assertEquals("", tocKey(emptyList()))
        // Same tree data, same keys: a rebuilt (equal) tree keeps the reader's expansion.
        val rebuilt = hamlet.map { it.copy(children = it.children.map { c -> c.copy() }) }
        assertEquals(visibleRows(hamlet, setOf("1", "2")), visibleRows(rebuilt, setOf("1", "2")))
        // "1/1" and "11" never collide.
        val wide = (0..11).map { node("N$it", 0, it * 10, listOf(node("C$it", 0, it * 10 + 5))) }
        val keys = visibleRows(wide, (0..11).map { "$it" }.toSet()).map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertTrue("1/0" in keys && "10" in keys && "10/0" in keys)
    }

    @Test
    fun numberedOnlyForTheFlatFallback() {
        assertTrue(isNumberedTree(null, chapters))
        val fallback = TocNavigation.contentsTree(chapters, emptyList())
        // A separately built but equal fallback (what the VM publishes) is still numbered.
        assertTrue(isNumberedTree(fallback.map { it.copy() }, chapters))
        assertFalse(isNumberedTree(hamlet, chapters))
        // A flat real TOC with its own titles is not the fallback.
        assertFalse(isNumberedTree(listOf(node("Prologue", 1), node("The Play", 2)), chapters))
    }

    @Test
    fun fallbackSkipsTheTextlessCover() {
        val rows = visibleRows(TocNavigation.contentsTree(chapters, emptyList()), emptySet())
        assertEquals(listOf(1, 2), rows.map { it.node.chapterIndex })
        assertTrue(rows.none { it.hasChildren })
    }

    @Test
    fun blankTitleFallsBackToTheChapterNumber() {
        assertNull(rowTitleOrNull(node("", 3)))
        assertNull(rowTitleOrNull(node("   ", 3)))
        assertEquals("SCENE I", rowTitleOrNull(node("SCENE I", 1)))
    }

    @Test
    fun indentGrowsPerLevelAndStopsAtTheCap() {
        assertEquals(16, rowIndentDp(0))
        assertEquals(32, rowIndentDp(1))
        assertEquals(16 + 16 * MAX_INDENT_LEVELS, rowIndentDp(MAX_INDENT_LEVELS))
        assertEquals(rowIndentDp(MAX_INDENT_LEVELS), rowIndentDp(8))
        assertEquals(16, rowIndentDp(-1))
    }
}
