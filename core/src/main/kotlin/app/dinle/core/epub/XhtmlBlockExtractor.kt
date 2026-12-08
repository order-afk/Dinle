package app.dinle.core.epub

import app.dinle.core.model.BlockKind
import app.dinle.core.text.TextCleaner
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

/** One cleaned, non-empty block of display text. */
data class RawBlock(val kind: BlockKind, val text: String)

/** XHTML → display blocks (§3.2). Only text survives: no CSS, images or tables layout (Phase 2 non-goals). */
object XhtmlBlockExtractor {
    private val blockKinds: Map<String, BlockKind> = mapOf(
        "h1" to BlockKind.HEADING, "h2" to BlockKind.HEADING, "h3" to BlockKind.HEADING,
        "h4" to BlockKind.HEADING, "h5" to BlockKind.HEADING, "h6" to BlockKind.HEADING,
        "p" to BlockKind.PARAGRAPH, "blockquote" to BlockKind.QUOTE, "li" to BlockKind.LIST_ITEM,
        "dt" to BlockKind.LIST_ITEM, "dd" to BlockKind.LIST_ITEM, "pre" to BlockKind.PREFORMATTED,
    )

    private val inline: Set<String> = setOf(
        "a", "abbr", "b", "bdi", "bdo", "big", "cite", "code", "del", "dfn", "em", "font", "i", "ins", "kbd",
        "label", "mark", "q", "rb", "rp", "rt", "ruby", "s", "samp", "small", "span", "strike", "strong", "sub",
        "sup", "time", "tt", "u", "var", "wbr", "br",
    )

    private val dropped: Set<String> = setOf(
        "script", "style", "nav", "head", "title", "img", "image", "svg", "video", "audio", "object", "iframe",
        "noscript", "math", "canvas", "embed", "picture", "source", "map",
    )

    private val footnoteTypes = setOf("footnote", "endnote", "rearnote")
    private val noteMarker = Regex("[\\d*\\s]+")

    fun extract(xhtml: String): List<RawBlock> {
        val doc = parseXml(xhtml)
        val body = doc.descendantsNamed("body").firstOrNull() ?: doc
        val out = mutableListOf<RawBlock>()
        walk(body, BlockKind.PARAGRAPH, out)
        return out
    }

    /** Text sitting directly in a container becomes its own block; nested block elements recurse. */
    private fun walk(container: Element, kind: BlockKind, out: MutableList<RawBlock>) {
        val buffer = StringBuilder()
        fun flush() {
            val text = TextCleaner.clean(buffer.toString())
            if (text.isNotEmpty()) out += RawBlock(kind, text)
            buffer.setLength(0)
        }
        for (node in container.childNodes()) {
            when (node) {
                is TextNode -> buffer.append(node.wholeText)
                is Element -> when {
                    isSkipped(node) -> Unit
                    isInline(node) -> appendInline(node, buffer)
                    else -> {
                        flush()
                        walk(node, childKind(node.name(), kind), out)
                    }
                }
            }
        }
        flush()
    }

    private fun appendInline(el: Element, buffer: StringBuilder) {
        if (el.name() == "br") {
            buffer.append(' ')
            return
        }
        for (node in el.childNodes()) {
            when (node) {
                is TextNode -> buffer.append(node.wholeText)
                is Element -> if (!isSkipped(node)) appendInline(node, buffer)
            }
        }
    }

    /** A <p> inside <blockquote>/<li> keeps the outer kind; containers (div, section, ul…) inherit. */
    private fun childKind(name: String, parent: BlockKind): BlockKind {
        val own = blockKinds[name] ?: return parent
        return if (own == BlockKind.PARAGRAPH && (parent == BlockKind.QUOTE || parent == BlockKind.LIST_ITEM)) parent else own
    }

    private fun isInline(el: Element): Boolean =
        el.name() in inline && el.getAllElements().drop(1).all { it.name() in inline || it.name() in dropped }

    private fun isSkipped(el: Element): Boolean {
        val name = el.name()
        return name in dropped ||
            (name == "aside" && el.epubTypes().any { it in footnoteTypes }) ||
            (name == "a" && "noteref" in el.epubTypes()) ||
            (name == "sup" && el.text().matches(noteMarker))
    }

    private fun Element.name(): String = localName.lowercase()
}
