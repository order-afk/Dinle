package app.dinle.core.epub

import java.io.File

/** In-memory EPUBs for the §14.1 contents tree: built from strings, like [EpubFixtures]. */
object TocFixtures {
    /**
     * One spine document. [href] is written into the OPF as is (it may be percent-encoded); [entry] is its decoded
     * path relative to the OPF folder, i.e. the zip entry name.
     */
    data class Doc(val id: String, val href: String, val body: String, val linear: Boolean = true, val entry: String = href)

    enum class TocKind { NAV, NCX, NONE }

    /**
     * An EPUB with its OPF at `OEBPS/content.opf`. [nav] / [ncx] are whole files placed at [navHref] / [ncxHref]
     * (relative to OEBPS); null leaves that TOC out. [navInManifestOnly] lists the nav item without writing it.
     */
    fun book(
        dir: File,
        name: String,
        docs: List<Doc>,
        navHref: String = "nav.xhtml",
        nav: String? = null,
        ncxHref: String = "toc.ncx",
        ncx: String? = null,
        navInManifestOnly: Boolean = false,
    ): File {
        val manifest = buildString {
            if (nav != null || navInManifestOnly) {
                append("""<item id="nav" href="$navHref" media-type="application/xhtml+xml" properties="nav"/>""")
            }
            if (ncx != null) append("""<item id="ncx" href="$ncxHref" media-type="application/x-dtbncx+xml"/>""")
            for (d in docs) append("""<item id="${d.id}" href="${d.href}" media-type="application/xhtml+xml"/>""")
        }
        val spine = docs.joinToString("") {
            """<itemref idref="${it.id}"${if (it.linear) "" else " linear=\"no\""}/>"""
        }
        val entries = linkedMapOf(
            "META-INF/container.xml" to EpubFixtures.container("OEBPS/content.opf"),
            "OEBPS/content.opf" to """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="uid">urn:uuid:toc</dc:identifier><dc:title>$name</dc:title><dc:language>en</dc:language>
  </metadata>
  <manifest>$manifest</manifest>
  <spine${if (ncx != null) " toc=\"ncx\"" else ""}>$spine</spine>
</package>""",
        )
        if (nav != null) entries["OEBPS/${EpubArchive.resolve("x", navHref)}"] = nav
        if (ncx != null) entries["OEBPS/${EpubArchive.resolve("x", ncxHref)}"] = ncx
        for (d in docs) entries["OEBPS/${d.entry}"] = EpubFixtures.xhtml(d.id, d.body)
        return EpubFixtures.write(dir, "$name.epub", entries)
    }

    /** A nav document whose `<nav epub:type="toc">` holds [ol] (the outer `<ol>…</ol>`), behind a landmarks nav. */
    fun navDoc(ol: String): String = EpubFixtures.xhtml(
        "nav",
        """<nav epub:type="landmarks"><ol><li><a href="Text/act2.xhtml">Landmark</a></li></ol></nav>
<nav epub:type="toc" id="toc"><h1>Contents</h1>$ol</nav>""",
    )

    /** An NCX whose `<navMap>` holds [navPoints]. */
    fun ncxDoc(navPoints: String): String = """<?xml version="1.0" encoding="UTF-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
  <head/><docTitle><text>Book</text></docTitle>
  <navMap>$navPoints</navMap>
</ncx>"""

    /** `<navPoint>` with a label and a src, nesting [children]. */
    fun navPoint(label: String, src: String, children: String = ""): String =
        """<navPoint id="np${label.hashCode().toUInt()}"><navLabel><text>$label</text></navLabel><content src="$src"/>$children</navPoint>"""

    // --- Hamlet, Project Gutenberg style -------------------------------------------------------------------

    val hamletDocs: List<Doc> = listOf(
        Doc("cover", "Text/cover.xhtml", """<div class="cover"><img src="../Images/cover.jpg" alt="Cover"/></div>"""),
        Doc("title", "Text/title.xhtml", """
<h1>THE TRAGEDY OF HAMLET, PRINCE OF DENMARK</h1>
<h2>by William Shakespeare</h2>
<h3 id="persons">Dramatis Personæ</h3>
<p>HAMLET, Prince of Denmark.</p>
<p>CLAUDIUS, King of Denmark, Hamlet’s uncle.</p>
"""),
        Doc("act1", "Text/act1.xhtml", """
<div class="chapter"><h2><a id="act1"></a>ACT I</h2></div>
<h3 id="scene1">SCENE I. Elsinore. A platform before the Castle.</h3>
<p class="stage">Enter Francisco and Barnardo, two sentinels.</p>
<p>BARNARDO. Who’s there?</p>
<p>FRANCISCO. Nay, answer me. Stand and unfold yourself.</p>
<h3 id="scene2">SCENE II. Elsinore. A room of state in the Castle.</h3>
<p>KING. Though yet of Hamlet our dear brother’s death the memory be green.</p>
<div id="scene3"><h3>SCENE III. A room in Polonius’s house.</h3><p>Enter Laertes and Ophelia.</p></div>
<p><a id="scene4"></a></p>
<h3>SCENE IV. The platform.</h3>
<p>HAMLET. The air bites shrewdly; it is very cold.</p>
<h3><a name="scene5"></a>SCENE V. A more remote part of the Castle.</h3>
<p>HAMLET. Whither wilt thou lead me? Speak, I’ll go no further.</p>
"""),
        Doc("act2", "Text/act2.xhtml", """
<h2 id="act2">ACT II</h2>
<h3 id="scene1">SCENE I. A room in Polonius’s house.</h3>
<p>POLONIUS. Give him this money and these notes, Reynaldo.</p>
<h3 id="scene2">SCENE II. A room in the Castle.</h3>
<p>KING. Welcome, dear Rosencrantz and Guildenstern.</p>
"""),
    )

    private val romans = listOf("I", "II", "III", "IV", "V")

    val hamletNav: String = navDoc("""<ol>
  <li><a href="Text/title.xhtml">THE TRAGEDY OF HAMLET, PRINCE OF DENMARK</a></li>
  <li><a href="Text/title.xhtml#persons">Dramatis Personæ</a></li>
  <li><a href="Text/act1.xhtml">ACT I</a><ol>
${(1..5).joinToString("\n") { """    <li><a href="Text/act1.xhtml#scene$it">SCENE ${romans[it - 1]}</a></li>""" }}
  </ol></li>
  <li><a href="Text/act2.xhtml#act2">ACT II</a><ol>
    <li><a href="Text/act2.xhtml#scene1">SCENE I</a></li>
    <li><a href="Text/act2.xhtml#scene2">SCENE II</a></li>
  </ol></li>
</ol>""")

    val hamletNcx: String = ncxDoc(
        navPoint("THE TRAGEDY OF HAMLET, PRINCE OF DENMARK", "Text/title.xhtml") +
            navPoint("Dramatis Personæ", "Text/title.xhtml#persons") +
            navPoint("ACT I", "Text/act1.xhtml", (1..5).joinToString("") { navPoint("SCENE ${romans[it - 1]}", "Text/act1.xhtml#scene$it") }) +
            navPoint(
                "ACT II", "Text/act2.xhtml#act2",
                navPoint("SCENE I", "Text/act2.xhtml#scene1") + navPoint("SCENE II", "Text/act2.xhtml#scene2"),
            ),
    )

    fun hamlet(dir: File, kind: TocKind): File = book(
        dir, "hamlet-${kind.name.lowercase()}", hamletDocs,
        nav = hamletNav.takeIf { kind == TocKind.NAV },
        ncx = hamletNcx.takeIf { kind == TocKind.NCX },
    )
}
