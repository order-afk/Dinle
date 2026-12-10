package app.dinle.core.epub

import app.dinle.core.model.Chapter

/**
 * Pure helpers over a contents tree (§14.1). Positions are `(chapterIndex, charOffset)`, ordered first by
 * chapter, then by offset: the tree is a read-only map over them and never changes one.
 */
object TocNavigation {
    /**
     * [toc] when it is not empty. Otherwise the flat spine fallback: one childless node per chapter, titled
     * [Chapter.title], at offset 0. The fallback skips textless chapters (`charCount == 0`: a cover, an
     * image-only page) unless every chapter is textless, in which case it keeps them all.
     */
    fun contentsTree(chapters: List<Chapter>, toc: List<TocNode>): List<TocNode> {
        if (toc.isNotEmpty()) return toc
        val withText = chapters.filter { it.charCount > 0 }
        return (withText.ifEmpty { chapters }).map { TocNode(it.title, it.index, null, 0, emptyList()) }
    }

    /**
     * The child indices from a root down to the node that holds the reading position: the node with the greatest
     * `(chapterIndex, charOffset)` at or before it, and of equal positions the deepest (last in document order).
     * Before the first node it is the first root, `[0]`; on an empty tree it is empty.
     */
    fun activePath(tree: List<TocNode>, chapterIndex: Int, charOffset: Int): List<Int> {
        if (tree.isEmpty()) return emptyList()
        var best: List<Int>? = null
        var bestNode: TocNode? = null
        fun visit(nodes: List<TocNode>, prefix: List<Int>) {
            nodes.forEachIndexed { i, node ->
                val path = prefix + i
                if (compare(node, chapterIndex, charOffset) <= 0) {
                    val current = bestNode
                    // `>=`: a later node at the same position is deeper (a child) or later in the TOC, so it wins.
                    if (current == null || compare(node, current.chapterIndex, current.charOffset) >= 0) {
                        best = path
                        bestNode = node
                    }
                }
                visit(node.children, path)
            }
        }
        visit(tree, emptyList())
        return best ?: listOf(0)
    }

    /**
     * Where an unread book opens, as `(chapterIndex, charOffset)`. If chapter 0 is textless (a cover), it is the
     * first node of [tree] (document order) that points at a chapter with text; without one, the first chapter
     * with text at offset 0; with no text anywhere, `(0, 0)`. Otherwise `(0, 0)`. Used only when the book has no
     * saved position.
     */
    fun firstOpenPosition(chapters: List<Chapter>, tree: List<TocNode>): Pair<Int, Int> {
        val first = chapters.firstOrNull() ?: return 0 to 0
        if (first.charCount > 0) return 0 to 0
        val hasText = chapters.filter { it.charCount > 0 }.map { it.index }.toSet()
        firstNode(tree) { it.chapterIndex in hasText }?.let { return it.chapterIndex to it.charOffset }
        return chapters.firstOrNull { it.charCount > 0 }?.let { it.index to 0 } ?: (0 to 0)
    }

    private fun firstNode(nodes: List<TocNode>, predicate: (TocNode) -> Boolean): TocNode? {
        for (node in nodes) {
            if (predicate(node)) return node
            firstNode(node.children, predicate)?.let { return it }
        }
        return null
    }

    private fun compare(node: TocNode, chapterIndex: Int, charOffset: Int): Int =
        if (node.chapterIndex != chapterIndex) node.chapterIndex.compareTo(chapterIndex)
        else node.charOffset.compareTo(charOffset)
}
