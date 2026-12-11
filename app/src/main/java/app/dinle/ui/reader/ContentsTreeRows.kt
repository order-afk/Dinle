package app.dinle.ui.reader

import app.dinle.core.epub.TocNavigation
import app.dinle.core.epub.TocNode
import app.dinle.core.model.Chapter

/**
 * Pure model of the §14.1 Chapters tab: which tree rows are visible for a set of expanded nodes. A node is named by
 * its index path from a root ("0/2/1"): stable for a given tree, a plain string (so the expansion set survives
 * process death in a `Bundle`), and the same shape as [TocNavigation.activePath].
 */
internal fun tocKey(path: List<Int>): String = path.joinToString("/")

/** One visible row of the contents tree, in document order. [depth] is 0 for a root. */
internal data class TreeRow(
    val key: String,
    val node: TocNode,
    val depth: Int,
    val hasChildren: Boolean,
    val isExpanded: Boolean,
)

/** The rows shown for [expanded]: every root, and the children of an expanded node whose ancestors are all expanded. */
internal fun visibleRows(tree: List<TocNode>, expanded: Set<String>): List<TreeRow> {
    val out = ArrayList<TreeRow>()
    fun visit(nodes: List<TocNode>, prefix: List<Int>, depth: Int) {
        nodes.forEachIndexed { i, node ->
            val path = prefix + i
            val key = tocKey(path)
            val hasChildren = node.children.isNotEmpty()
            val isExpanded = hasChildren && key in expanded
            out += TreeRow(key, node, depth, hasChildren, isExpanded)
            if (isExpanded) visit(node.children, path, depth + 1)
        }
    }
    visit(tree, emptyList(), 0)
    return out
}

/**
 * What is open when the sheet opens: every ancestor of the node at [activePath], so the active row is visible. The
 * active node itself stays closed: the reading place is before its first child, or that child would be active.
 */
internal fun initialExpanded(activePath: List<Int>): Set<String> =
    (1 until activePath.size).mapTo(LinkedHashSet()) { tocKey(activePath.subList(0, it)) }

/**
 * The visible row that stands for [path]: the node itself, else its deepest visible ancestor (a branch the reader
 * collapsed), else -1 for an empty path.
 */
internal fun rowIndexFor(rows: List<TreeRow>, path: List<Int>): Int {
    for (len in path.size downTo 1) {
        val key = tocKey(path.subList(0, len))
        val i = rows.indexOfFirst { it.key == key }
        if (i >= 0) return i
    }
    return -1
}

/**
 * True when [contents] is (or will be, while it loads) the flat spine fallback, whose rows keep v1.3's chapter
 * numbers. A real TOC's rows show the title only: a number there would be a spine index, not the book's own.
 */
internal fun isNumberedTree(contents: List<TocNode>?, chapters: List<Chapter>): Boolean =
    contents == null || contents == TocNavigation.contentsTree(chapters, emptyList())

/** The row's own title, or null when blank: the sheet then shows "Chapter n" with `chapterIndex + 1`. */
internal fun rowTitleOrNull(node: TocNode): String? = node.title.takeIf { it.isNotBlank() }

/** Indent levels drawn; deeper rows stay at this level so a 360 dp sheet keeps room for the title. */
internal const val MAX_INDENT_LEVELS: Int = 4

/**
 * §14.1: a row's start padding, 16 dp plus 16 dp per level. Capped at [MAX_INDENT_LEVELS], so a depth-8 entry does
 * not eat 144 dp of a phone-width sheet; its place in the tree still shows through the expanded branch above it.
 */
internal fun rowIndentDp(depth: Int): Int = 16 + 16 * depth.coerceIn(0, MAX_INDENT_LEVELS)
