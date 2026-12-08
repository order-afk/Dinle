package app.dinle.core.epub

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/**
 * EPUB files are XML: the XML parser keeps `<title/>` self-closing (the HTML parser would swallow the body
 * into the title) and keeps prefixed names like `dc:title`. Elements are matched by local name, ignoring case,
 * because publishers vary the prefix (or omit it).
 */
internal fun parseXml(text: String): Document = Jsoup.parse(text, "", Parser.xmlParser())

internal val Element.localName: String get() = tagName().substringAfter(':')

internal fun Element.isNamed(name: String): Boolean = localName.equals(name, ignoreCase = true)

internal fun Element.descendantsNamed(name: String): List<Element> = getAllElements().filter { it.isNamed(name) }

internal fun Element.childNamed(name: String): Element? = children().firstOrNull { it.isNamed(name) }

internal fun Element.epubTypes(): Set<String> =
    attr("epub:type").split(' ').filter { it.isNotEmpty() }.toSet()
