package app.dinle.core.epub

import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Builds EPUB zips from strings in a temp dir: no binary fixtures in the repo. */
object EpubFixtures {

    fun write(dir: File, name: String, entries: Map<String, String>): File {
        val file = File(dir, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            // OCF: "mimetype" first and STORED.
            val mimetype = "application/epub+zip".toByteArray()
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimetype.size.toLong()
                crc = CRC32().apply { update(mimetype) }.value
            })
            zip.write(mimetype)
            zip.closeEntry()
            for ((path, content) in entries) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return file
    }

    internal fun container(opfPath: String) = """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles><rootfile full-path="$opfPath" media-type="application/oebps-package+xml"/></rootfiles>
</container>"""

    internal fun xhtml(title: String, body: String) = """<?xml version="1.0" encoding="utf-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
<head><title/><meta charset="utf-8"/><link rel="stylesheet" href="s.css"/><style>p { margin: 0 }</style>
<!-- $title --></head>
<body>$body</body>
</html>"""

    /** EPUB2, NCX only. TR. Percent-encoded href, non-linear item, `<meta name="cover">`, chapter with no TOC entry. */
    fun epub2(dir: File): File = write(dir, "book2.epub", linkedMapOf(
        "META-INF/container.xml" to container("OEBPS/content.opf"),
        "OEBPS/content.opf" to """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" unique-identifier="uid" version="2.0">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf">
    <dc:title>İki Şehrin Hikâyesi</dc:title>
    <dc:creator opf:role="aut">Ayşe Yılmaz</dc:creator>
    <dc:language>tr-TR</dc:language>
    <meta name="cover" content="cover-img"/>
  </metadata>
  <manifest>
    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
    <item id="cover-img" href="Images/cover.jpg" media-type="image/jpeg"/>
    <item id="c1" href="Text/B%C3%B6l%C3%BCm%201.xhtml" media-type="application/xhtml+xml"/>
    <item id="notes" href="Text/notes.xhtml" media-type="application/xhtml+xml"/>
    <item id="c2" href="Text/c2.xhtml" media-type="application/xhtml+xml"/>
    <item id="c3" href="Text/c3.xhtml" media-type="application/xhtml+xml"/>
    <item id="c4" href="Text/c4.xhtml" media-type="application/xhtml+xml"/>
  </manifest>
  <spine toc="ncx">
    <itemref idref="c1"/>
    <itemref idref="notes" linear="no"/>
    <itemref idref="c2"/>
    <itemref idref="c3" linear="yes"/>
    <itemref idref="c4"/>
  </spine>
</package>""",
        "OEBPS/toc.ncx" to """<?xml version="1.0" encoding="UTF-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
  <navMap>
    <navPoint id="n1" playOrder="1"><navLabel><text>Birinci Bölüm</text></navLabel>
      <content src="Text/B%C3%B6l%C3%BCm%201.xhtml#start"/></navPoint>
    <navPoint id="n2" playOrder="2"><navLabel><text> İkinci  Bölüm </text></navLabel>
      <content src="Text/c2.xhtml"/>
      <navPoint id="n3" playOrder="3"><navLabel><text>Alt Başlık</text></navLabel>
        <content src="Text/c2.xhtml#alt"/></navPoint>
    </navPoint>
    <navPoint id="n4" playOrder="4"><navLabel><text>Notlar</text></navLabel><content src="Text/notes.xhtml"/></navPoint>
  </navMap>
</ncx>""",
        "OEBPS/Images/cover.jpg" to "not really a jpeg",
        "OEBPS/Text/Bölüm 1.xhtml" to xhtml("c1", """
<h1 id="start">Birinci&nbsp;Bölüm</h1>
<p>Dr. Ayşe geldi. Prof. Dr. Kaya ise gelmedi.<a epub:type="noteref" href="notes.xhtml#n1">1</a></p>
<p>1. Dünya Savaşı 1914'te başladı.<sup>2</sup> İstanbul'a gittik... Orada kaldık.</p>
<script>var x = "gizli metin";</script>
<p>Satır bir<br/>satır iki.</p>
<p><img src="../Images/cover.jpg" alt="kapak"/></p>
<p>   </p>
<blockquote><p>«Neden?» diye sordu.</p></blockquote>
<ul><li>Elma</li><li>Armut ve <em>kiraz</em> aldık.</li></ul>
<aside epub:type="footnote"><p>Dipnot metni.</p></aside>
<div>Doğrudan div metni burada duruyor.</div>
"""),
        "OEBPS/Text/notes.xhtml" to xhtml("notes", "<p id=\"n1\">Not bir.</p>"),
        "OEBPS/Text/c2.xhtml" to xhtml("c2", """
<section><h2>İkinci</h2><p>— Gel buraya! dedi annem. — Hayır, gelmem.</p><h3 id="alt">Alt</h3><p>Saat 10.30'da buluştuk.</p></section>
"""),
        "OEBPS/Text/c3.xhtml" to xhtml("c3", "<div><h2>Üçüncü <i>Kısım</i></h2><p>Kitap, defter vb. şeyler aldık. Sonra döndük.</p></div>"),
        "OEBPS/Text/c4.xhtml" to xhtml("c4", "<p>Başlıksız bir son bölüm, kısa ve öz.</p>"),
    ))

    /** EPUB3 with a nav document in a sub-folder (hrefs with ../), `cover-image`, a landmarks nav to ignore. EN. */
    fun epub3(dir: File): File = write(dir, "book3.epub", linkedMapOf(
        "META-INF/container.xml" to container("EPUB/package.opf"),
        "EPUB/package.opf" to """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="uid">urn:uuid:1</dc:identifier>
    <dc:title>A Tale of Two Tests</dc:title>
    <dc:creator>Jane Doe</dc:creator>
    <dc:language>en</dc:language>
  </metadata>
  <manifest>
    <item id="nav" href="nav/nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
    <item id="cover" href="images/cover.png" media-type="image/png" properties="cover-image"/>
    <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
    <item id="ch2" href="text/ch2.xhtml" media-type="application/xhtml+xml"/>
    <item id="app" href="text/appendix.xhtml" media-type="application/xhtml+xml"/>
  </manifest>
  <spine>
    <itemref idref="ch1"/>
    <itemref idref="app" linear="no"/>
    <itemref idref="ch2"/>
  </spine>
</package>""",
        "EPUB/nav/nav.xhtml" to xhtml("nav", """
<nav epub:type="landmarks"><ol><li><a href="../text/ch2.xhtml">Landmark Not A Title</a></li></ol></nav>
<nav epub:type="toc" id="toc"><h1>Contents</h1><ol>
  <li><a href="../text/ch1.xhtml#p1">Chapter One</a></li>
  <li><a href="../text/appendix.xhtml">Appendix</a></li>
  <li><a href="../text/ch2.xhtml">Chapter <span>Two</span></a></li>
</ol></nav>"""),
        "EPUB/images/cover.png" to "not really a png",
        "EPUB/text/ch1.xhtml" to xhtml("ch1", """
<h1>Chapter One</h1>
<p id="p1">Mr. Smith arrived at 5 p.m. on Friday. He left.</p>
<p>"Stop!" she cried. "Now."</p>
<p>${List(12) { "the quick brown fox jumps over the lazy dog" }.joinToString(", ")}.</p>
<p>Yes. He went to the shop for milk and bread, then came straight home again.</p>
"""),
        "EPUB/text/ch2.xhtml" to xhtml("ch2", "<p>J. R. R. Tolkien wrote it. It sold well.</p><pre>code   block\n  here</pre>"),
        "EPUB/text/appendix.xhtml" to xhtml("app", "<p>Appendix text.</p>"),
    ))
}
