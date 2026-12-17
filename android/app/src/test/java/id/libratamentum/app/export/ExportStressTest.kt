package id.libratamentum.app.export

import id.libratamentum.app.data.Chapter
import id.libratamentum.app.data.RichStyle
import id.libratamentum.app.data.StyleSpan
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Uji tekan ekspor untuk semua format yang bisa diuji di JVM: TXT, Markdown,
 * HTML, DOCX, EPUB, dan penentuan font (lima font bawaan + lima paket font lokal).
 *
 * Belum teruji di sini karena butuh Android framework (Canvas, PdfDocument,
 * Bitmap, StaticLayout): PdfExport.bytes, ImageExport.pages, sampul PDF/PNG/DOCX,
 * dan pengukuran glyph ExportFonts.missing.
 *
 * Setiap kegagalan menyebut angka baris naskah uji (mulai 1), jenis, dan format.
 */
class ExportStressTest {

    enum class Kind { HEADING, PARAGRAPH, BULLET, ORDERED, QUOTE, RULE }

    private data class Line(val kind: Kind, val text: String, val bold: String = "", val italic: String = "")

    /** Satu baris model untuk MD, teks polos, HTML, dan isi paragraf DOCX. */
    private data class Model(val md: List<String>, val plain: List<String>, val html: List<String>, val docxText: List<String>)

    private fun buildLines(): List<Line> {
        val out = mutableListOf(Line(Kind.HEADING, "Bab Uji"))
        for (i in 1..52) {
            when (i % 6) {
                0 -> out += Line(Kind.HEADING, "Judul bagian $i")
                1 -> out += Line(Kind.PARAGRAPH, "Ini paragraf ke-$i dengan kata yang panjang untuk menguji pembungkusan baris di semua format ekspor Libratamentum.", bold = "ke-$i", italic = "panjang")
                2 -> out += Line(Kind.BULLET, "Butir $i yang memuat *miring* dan **tebal**.")
                3 -> out += Line(Kind.ORDERED, "Langkah $i", bold = "Langkah")
                4 -> out += Line(Kind.RULE, "")
                5 -> out += Line(Kind.QUOTE, "Kutipan ke-$i yang harus tetap tampak sebagai kutipan.")
            }
        }
        var n = 0
        val filled = mutableListOf<Line>()
        for (line in out) {
            n++
            filled += line
            if (line.kind == Kind.HEADING) {
                filled += Line(Kind.PARAGRAPH, "Paragraf sesudah judul ke-$n dengan kalimat yang cukup panjang.", bold = "ke-$n", italic = "panjang")
            } else if (line.kind == Kind.BULLET) {
                filled += Line(Kind.BULLET, "Butir pelengkap $n")
            } else if (line.kind == Kind.QUOTE) {
                filled += Line(Kind.QUOTE, "Kutipan pelengkap $n")
            } else if (line.kind == Kind.RULE) {
                filled += Line(Kind.PARAGRAPH, "Paragraf sesudah garis $n")
            }
        }
        return filled
    }

    private fun modelOf(lines: List<Line>): Model {
        val md = mutableListOf<String>()
        val plain = mutableListOf<String>()
        val html = mutableListOf<String>()
        val docxText = mutableListOf<String>()
        var open: String? = null
        fun closeList() {
            if (open != null) { html += "</$open>"; open = null }
        }
        for (line in lines) {
            val b = line.bold
            val i = line.italic
            when (line.kind) {
                Kind.HEADING -> {
                    closeList()
                    md += "## ${line.text}"
                    plain += line.text
                    html += "<h2>${line.text}</h2>"
                    docxText += line.text
                }
                Kind.PARAGRAPH -> {
                    closeList()
                    md += mark(line.text, b, i)
                    docxText += line.text
                    plain += line.text
                    val marked = mark(line.text, b, i)
                    val plainHtml = marked.replace("**$b**", "<strong>$b</strong>").replace("*$i*", "<em>$i</em>")
                    html += "<p>$plainHtml</p>"
                }
                Kind.BULLET -> {
                    if (open != "ul") { closeList(); html += "<ul>"; open = "ul" }
                    md += "- ${line.text}"
                    docxText += "• ${line.text.replace("**", "").replace("*", "")}"
                    plain += "• ${line.text.replace("**", "").replace("*", "")}"
                    html += "<li>" + line.text.replace("**tebal**", "<strong>tebal</strong>").replace("*miring*", "<em>miring</em>") + "</li>"
                }
                Kind.ORDERED -> {
                    if (open != "ol") { closeList(); html += "<ol>"; open = "ol" }
                    md += "1. " + (if (b.isEmpty()) line.text else line.text.replace(b, "**$b**"))
                    docxText += "1. ${line.text}"
                    plain += "1. ${line.text}"
                    html += "<li>" + (if (b.isEmpty()) line.text else line.text.replace(b, "<strong>$b</strong>")) + "</li>"
                }
                Kind.QUOTE -> {
                    closeList()
                    md += "> ${line.text}"
                    docxText += line.text
                    plain += line.text
                    html += "<blockquote><p>${line.text}</p></blockquote>"
                }
                Kind.RULE -> {
                    closeList()
                    md += "---"
                    docxText += ""
                    plain += "———"
                    html += "<hr />"
                }
            }
        }
        closeList()
        return Model(md, plain, html, docxText)
    }

    /** Ganti kata [b] (tebal) dan [i] (miring) di [text] menjadi penanda Markdown. */
    private fun mark(text: String, b: String, i: String): String {
        var out = text
        if (i.isNotEmpty()) out = out.replace(i, "*$i*")
        if (b.isNotEmpty()) out = out.replace(b, "**$b**")
        return out
    }

    private fun spansOf(lines: List<Line>): List<StyleSpan> {
        val spans = mutableListOf<StyleSpan>()
        var start = 0
        for (line in lines) {
            val end = start + line.text.length
            when (line.kind) {
                Kind.HEADING -> spans += StyleSpan(start, end, RichStyle.HEADING)
                Kind.BULLET -> spans += StyleSpan(start, end, RichStyle.BULLET)
                Kind.QUOTE -> spans += StyleSpan(start, end, RichStyle.QUOTE)
                else -> Unit
            }
            // "ke-1" contains "ke-1"? italic "panjang" and bold "ke-N" are separate words here.
            if (line.bold.isNotEmpty()) {
                val at = line.text.indexOf(line.bold)
                if (at >= 0) spans += StyleSpan(start + at, start + at + line.bold.length, RichStyle.BOLD)
            }
            if (line.italic.isNotEmpty()) {
                val at = line.text.indexOf(line.italic)
                if (at >= 0) spans += StyleSpan(start + at, start + at + line.italic.length, RichStyle.ITALIC)
            }
            start = end + 1
        }
        return spans
    }

    private val lines = buildLines()
    private val model = modelOf(lines)
    private val plainText = lines.joinToString("\n") { it.text }
    private val markdown = model.md.joinToString("\n")

    private fun section() = ExportSection("Bab Satu", markdown)
    private fun document() = ExportDocument(
        title = "Buku Uji",
        author = "Nara Wisesa",
        sections = listOf(section()),
    )

    private fun entries(bytes: ByteArray): Map<String, ByteArray> {
        val out = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                out[entry.name] = zip.readBytes()
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return out
    }

    private fun text(parts: Map<String, ByteArray>, name: String) =
        String(parts.getValue(name), Charsets.UTF_8).replace("\r\n", "\n")

    private fun unescapeXml(value: String) = value
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")

    private fun assertOrder(format: String, expected: List<String>, actual: List<String>) {
        val firstDiff = expected.indices.firstOrNull { expected[it] != actual.getOrNull(it) }
            ?: if (expected.size == actual.size) null else expected.size
        if (firstDiff != null) {
            val got = actual.getOrNull(firstDiff)
            val hint = got?.let { nearest(expected[firstDiff], actual) }
            throw AssertionError(
                "$format: baris ${firstDiff + 1} dari ${expected.size} tidak cocok. " +
                    "Harapan: \"${expected[firstDiff].take(70)}\". Terjadi: \"${got?.take(70) ?: "<tidak ada>"}\". " +
                    "Jumlah baris: harapan ${expected.size}, terjadi ${actual.size}." + (hint?.let { " Baris yang sama ada di indeks ${it + 1}: \"${actual[it].take(70)}\"." } ?: ""),
            )
        }
        assertTrue("$format: baris yang sama muncul di indeks yang salah", firstDiff == null && expected.size == actual.size)
    }

    private fun nearest(needle: String, actual: List<String>): Int? {
        val key = needle.take(30)
        return actual.indexOfFirst { it.startsWith(key) }.takeIf { it >= 0 }
    }

    // --- TXT --------------------------------------------------------------------

    @Test
    fun `TXT - semua baris dan gaya tetap, urutan sama`() {
        val out = TextExport.plain(document())
        val outLines = out.lines()
        assertEquals("TXT: baris 1 harus judul buku", "Buku Uji", outLines.getOrNull(0))
        assertEquals("TXT: baris 3 harus judul bab", "Bab Satu", outLines.getOrNull(2))
        // Teks polos memisahkan tiap blok dengan baris kosong.
        val blocks = out.substringAfter("Bab Satu\n\n").trimEnd().split("\n\n")
        assertOrder("TXT", model.plain, blocks)
        for ((index, line) in lines.withIndex()) {
            if (line.bold.isEmpty()) continue
            val any = outLines.any { it.contains("${line.bold} ") || it.endsWith(line.bold) || it.contains("${line.bold}.") }
            assertTrue("TXT: kata tebal \"${line.bold}\" dari naskah baris ${index + 1} hilang", any)
        }
        assertFalse("TXT: penanda ** tersisa", out.contains("**"))
    }

    // --- Markdown -----------------------------------------------------------------

    @Test
    fun `Markdown - semua baris dengan penanda gaya, urutan sama`() {
        val out = TextExport.markdown(document())
        val outLines = out.lines()
        assertEquals("MD: baris 1 harus \"# Buku Uji\"", "# Buku Uji", outLines.getOrNull(0))
        assertEquals("MD: baris 3 harus \"## Bab Satu\"", "## Bab Satu", outLines.getOrNull(2))
        val blocks = out.substringAfter("## Bab Satu\n\n").trimEnd().split("\n")
        assertOrder("MD", model.md, blocks)
        assertTrue("MD: paragraf tebal/hmiring hilang", blocks.any { it.startsWith("Ini paragraf **ke-1**") && it.contains("*panjang*") })
    }

    // --- HTML ---------------------------------------------------------------------

    @Test
    fun `HTML - semua blok dengan tag gaya, urutan sama`() {
        val html = MarkdownHtml.document(document())
        val body = html.substringAfter("<body>\n").substringBefore("</body>")
        val lines = body.lines().filter { it.isNotEmpty() }
        assertEquals("HTML: baris 1 harus judul buku", "<h1>Buku Uji</h1>", lines.getOrNull(0))
        assertEquals("HTML: baris 2 harus penulis", "<p><em>Nara Wisesa</em></p>", lines.getOrNull(1))
        val actual = lines.drop(3).filterNot { it == "<section class=\"chapter\">" || it == "</section>" }
        assertEquals("HTML: baris 3 harus judul bab", "<h2>Bab Satu</h2>", actual.getOrNull(0))
        assertOrder("HTML", model.html, actual.drop(1))
        assertTrue("HTML: tebal <strong>tebal</strong> hilang", body.contains("<strong>tebal</strong>"))
        assertTrue("HTML: miring <em>miring</em> hilang", body.contains("<em>miring</em>"))
        assertTrue("HTML: <strong>Langkah</strong> hilang", body.contains("<li><strong>Langkah</strong> "))
        assertTrue("HTML: penulis dalam byline EPUB/HTML", body.contains("Nara Wisesa"))
    }

    // --- DOCX ---------------------------------------------------------------------

    private fun docxParagraphs(xml: String): List<Pair<String, String>> =
        Regex("<w:p>(.*?)</w:p>").findAll(xml).map { match ->
            val inner = match.groupValues[1]
            val style = Regex("<w:pStyle w:val=\"([^\"]+)\"/>").find(inner)?.groupValues?.get(1)
            val text = Regex("<w:t[^>]*>(.*?)</w:t>").findAll(inner).joinToString("") { it.groupValues[1] }
            (style ?: "") to unescapeXml(text)
        }.toList()

    @Test
    fun `DOCX - semua paragraf dengan gaya dan huruf, urutan sama`() {
        val parts = entries(DocxExport.bytes(document()))
        val xml = text(parts, "word/document.xml")
        val paragraphs = docxParagraphs(xml)
        assertEquals("DOCX: paragraf 1 bukan judul buku: ${paragraphs.getOrNull(0)}", "Title" to "Buku Uji", paragraphs.getOrNull(0))
        assertEquals("DOCX: paragraf 2 bukan penulis: ${paragraphs.getOrNull(1)}", "Byline" to "Nara Wisesa", paragraphs.getOrNull(1))
        assertEquals("DOCX: paragraf 3 bukan judul bab: ${paragraphs.getOrNull(2)}", "Heading1" to "Bab Satu", paragraphs.getOrNull(2))
        val expectedStyles = lines.map { line ->
            when (line.kind) {
                Kind.HEADING -> "Heading2"
                Kind.PARAGRAPH -> "Body"
                Kind.BULLET, Kind.ORDERED -> "List"
                Kind.QUOTE -> "Quote"
                Kind.RULE -> ""
            }
        }
        val body = paragraphs.drop(3)
        assertEquals("DOCX: jumlah paragraf isi ${body.size} != jumlah baris naskah ${lines.size}", lines.size, body.size)
        for (index in lines.indices) {
            val line = lines[index]
            val (style, content) = body[index]
            assertEquals("DOCX baris ${index + 1} (${line.kind} \"${line.text.take(30)}\"): gaya paragraf salah", expectedStyles[index], style)
            assertEquals("DOCX baris ${index + 1} (${line.kind}): isi paragraf berbeda", model.docxText[index], content)
        }
        assertTrue("DOCX: tidak ada run tebal <w:b/> sama sekali", xml.contains("<w:b/>"))
        assertTrue("DOCX: tebal \"ke-1\" tanpa <w:b/>", Regex("<w:rPr>.*?</w:rPr><w:t[^>]*>ke-1</w:t>").findAll(xml).any { it.value.contains("<w:b/>") })
        assertTrue("DOCX: miring \"panjang\" tanpa <w:i/>", Regex("<w:rPr>.*?</w:rPr><w:t[^>]*>panjang</w:t>").findAll(xml).any { it.value.contains("<w:i/>") })
        assertTrue("DOCX: butir tebal tanpa <w:b/>", Regex("<w:rPr>.*?</w:rPr><w:t[^>]*>tebal</w:t>").findAll(xml).any { it.value.contains("<w:b/>") })
        assertTrue("DOCX: butir miring tanpa <w:i/>", Regex("<w:rPr>.*?</w:rPr><w:t[^>]*>miring</w:t>").findAll(xml).any { it.value.contains("<w:i/>") })
    }

    // --- EPUB ---------------------------------------------------------------------

    @Test
    fun `EPUB - semua elemen XHTML dengan gaya, urutan sama`() {
        val parts = entries(EpubExport.bytes(document()))
        val xhtml = text(parts, "OEBPS/text/s1.xhtml")
        val bodyLines = xhtml.substringAfter("<section epub:type=\"chapter\">\n").substringBefore("</section>").lines().filter { it.isNotEmpty() }
        assertEquals("EPUB: baris 1 bukan judul bab", "<h1>Bab Satu</h1>", bodyLines.getOrNull(0))
        assertEquals("EPUB: baris 2 bukan penulis", "<p class=\"byline\">Nara Wisesa</p>", bodyLines.getOrNull(1))
        assertOrder("EPUB", model.html, bodyLines.drop(2))
        assertTrue("EPUB: tebal <strong>tebal</strong> hilang", xhtml.contains("<strong>tebal</strong>"))
        assertTrue("EPUB: miring <em>miring</em> hilang", xhtml.contains("<em>miring</em>"))
        assertTrue("EPUB: <li><strong>Langkah</strong> hilang", xhtml.contains("<li><strong>Langkah</strong> "))
        // Tiap bab satu berkas dan ada di spine.
        val opf = text(parts, "OEBPS/content.opf")
        assertTrue("EPUB: ch1 tidak di manifest", opf.contains("id=\"ch1\""))
        assertTrue("EPUB: itemref ch1 tidak di spine", opf.contains("<itemref idref=\"ch1\"/>"))
        assertTrue("EPUB: mimetype harus entri pertama tersimpan", parts.keys.first() == "mimetype" || ByteArrayInputStream(EpubExport.bytes(document())).let { input ->
            val zip = ZipInputStream(input)
            val first = zip.nextEntry.name
            first == "mimetype"
        })
    }

    // --- naskah dari editor menyambung ke ekspor -----------------------------------

    @Test
    fun `naskah dari editor menjadi markdown yang sama untuk semua format teks`() {
        val spans = spansOf(lines)
        val md = richToMarkdown(plainText, spans)
        val mdLines = md.split('\n')
        assertEquals("Jumlah baris Markdown (${mdLines.size}) != baris naskah (${lines.size})", lines.size, mdLines.size)
        for (index in lines.indices) {
            val want = lines[index].text.replace("**", "").replace("*", "")
            val got = mdLines.getOrNull(index) ?: continue
            val bare = got.removePrefix("## ").removePrefix("- ").removePrefix("> ").replace("**", "").replace("*", "")
            assertEquals(
                "Baris naskah ${index + 1} (${lines[index].kind}): Markdown dari editor salah. " +
                    "Harapan tanpa penanda: \"$want\". Terjadi: \"$got\".",
                want, bare,
            )
        }
        val chapter = Chapter(
            id = "c1", bookId = "b1", title = "Bab Satu", body = plainText, spans = spans,
            createdAt = 0, updatedAt = 0,
        )
        val exported = BookExport.chapter(chapter)
        assertEquals("Bab tidak memakai markdown", true, exported.sections.single().markdownEnabled)
        assertEquals("Markdown bab", md, exported.sections.single().markdown)
        val text = MarkdownHtml.plainText("satu **dua** *tiga*")
        assertEquals("Plain text menghapus penanda", "satu dua tiga", text)
    }

    // --- font bawaan dan paket font ------------------------------------------------

    @Test
    fun `lima font bawaan punya berkas regular bold miring dan nama keluarga cocok`() {
        assertEquals("Jumlah font bawaan", 5, ExportFonts.bundled.size)
        val assets = File("src/main/assets")
        for (font in ExportFonts.bundled) {
            for (style in listOf("regular", "bold", "italic")) {
                val file = File(assets, "${font.assetBase}-$style.ttf")
                assertTrue("font ${font.label}: berkas ${file.path} tidak ada", file.isFile)
                assertEquals("font ${font.label} ($style): nama keluarga di berkas salah", font.label, ExportFonts.familyName(file.readBytes()))
            }
        }
    }

    @Test
    fun `paket font lokal cocok dengan hash katalog dan semua huruf punya berkas dan pratinjau`() {
        val packs = FontPacks.parseIndex(File("../fontpacks/packs/packs.json").readText())
        assertEquals("Jumlah paket lokal", 5, packs.size)
        assertEquals(listOf("klasik", "puisi", "catatan", "nonfiksi", "judul"), packs.map { it.key })
        val json = Json { ignoreUnknownKeys = true }
        for (pack in packs) {
            val archive = File("../fontpacks/packs/${pack.key}.libratamentumfont")
            assertTrue("paket ${pack.label} (${pack.key}): berkas ${archive.path} tidak ada", archive.isFile)
            val bytes = archive.readBytes()
            assertEquals("paket ${pack.label}: ukuran di katalog salah", pack.bytes, bytes.size.toLong())
            assertTrue("paket ${pack.label}: SHA-256 tidak cocok dengan katalog", FontPacks.sha256Matches(bytes, pack.sha256))
            val manifest = FontPacks.manifest(bytes) ?: error("paket ${pack.label}: pack.json tidak ada")
            val decoded = json.decodeFromString<FontPackManifest>(String(manifest, Charsets.UTF_8))
            assertEquals("paket ${pack.label}: daftar huruf di pack.json beda dengan katalog", pack.fonts, decoded.fonts.map { it.label })
            val files = FontPacks.entries(bytes)
            for (entry in decoded.fonts) {
                val regular = files.entries.firstOrNull { it.key.startsWith("fonts/${entry.key}-") }
                assertTrue("paket ${pack.label}: huruf ${entry.label} (${entry.key}) tidak punya fonts/${entry.key}-*.ttf", regular != null)
                val family = ExportFonts.familyName(regular!!.value)
                assertTrue("paket ${pack.label}: huruf ${entry.label} di ${regular.key} tanpa nama keluarga", !family.isNullOrBlank())
            }
            val preview = File("src/main/assets/fontpacks/${pack.key}-preview.ttf")
            assertTrue("paket ${pack.label}: pratinjau ${preview.path} tidak ada", preview.isFile)
        }
    }

    @Test
    fun `karakter umum aman di semua format teks`() {
        val tricky = ExportSection(
            "Bab Khusus",
            "Tanda < & \" > dan **tebal** serta *miring*.\n\n- butir <script>alert(1)</script>\n\n# & bukan penanda\n\n\"kutip\" 100%",
        )
        val doc = ExportDocument("Judul <x> & \"y\"", "Penulis & <z>", listOf(tricky))
        val html = MarkdownHtml.document(doc)
        assertFalse("HTML: <script> tidak di-escape", html.contains("<script>"))
        assertTrue("HTML: judul harus di-escape", html.contains("<title>Judul &lt;x&gt; &amp; &quot;y&quot;</title>"))
        assertTrue("HTML: teks bertanda teks", html.contains("<strong>tebal</strong>"))
        val parts = entries(DocxExport.bytes(doc))
        val xml = text(parts, "word/document.xml")
        assertFalse("DOCX: tanda & mentah di XML", Regex("&(?!(lt|gt|amp|quot|apos);)").containsMatchIn(xml))
        assertTrue("DOCX: teks <script> ada sebagai teks", xml.contains("&lt;script&gt;"))
        val epub = text(entries(EpubExport.bytes(doc)), "OEBPS/text/s1.xhtml")
        assertFalse("EPUB: <script> mentah", epub.contains("<script>"))
        val md = TextExport.markdown(doc)
        assertTrue("MD: teks <script> tetap", md.contains("<script>alert(1)</script>"))
        val txt = TextExport.plain(doc)
        assertTrue("TXT: teks <script> tetap", txt.contains("<script>alert(1)</script>"))
    }
}
