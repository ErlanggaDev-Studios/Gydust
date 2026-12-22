package id.libratamentum.app.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

class ExportFormatsTest {
    private val document = ExportDocument(
        title = "Buku Uji",
        sections = listOf(
            ExportSection(
                title = "Bab Satu",
                markdown = "# Judul\n\nHalo **dunia** dan *malam*.\n\n- satu\n- dua\n\n> kutipan",
            ),
        ),
    )

    private fun entries(bytes: ByteArray): Map<String, String> {
        val out = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                out[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return out
    }

    @Test
    fun readsFamilyNameFromFontFile() {
        val literata = File("src/main/assets/fonts/literata-regular.ttf").readBytes()
        assertEquals("Literata", ExportFonts.familyName(literata))
        val garamond = File("src/main/assets/fonts/garamond-italic.ttf").readBytes()
        assertEquals("EB Garamond", ExportFonts.familyName(garamond))
    }

    @Test
    fun markdownParserBuildsBlocks() {
        val blocks = MarkdownHtml.blocks("## Dua\n\n- butir\n\n1. satu\n\n> kutip\n\n---")
        assertEquals(5, blocks.size)
        assertTrue(blocks[0] is MdBlock.Heading)
        assertTrue(blocks[1] is MdBlock.Bullet)
        assertTrue(blocks[2] is MdBlock.Bullet)
        assertEquals(1, (blocks[2] as MdBlock.Bullet).number)
        assertTrue(blocks[3] is MdBlock.Quote)
        assertEquals(MdBlock.Rule, blocks[4])
    }

    @Test
    fun inlineHtmlEscapesAndMarks() {
        val html = MarkdownHtml.inlineHtml("a < b **tebal** *miring* `kode`")
        assertTrue(html.contains("&lt;"))
        assertTrue(html.contains("<strong>tebal</strong>"))
        assertTrue(html.contains("<em>miring</em>"))
        assertTrue(html.contains("<code>kode</code>"))
    }

    @Test
    fun plainTextDropsMarkers() {
        val plain = TextExport.plain(document)
        assertTrue(plain.contains("Halo dunia dan malam."))
        assertFalse(plain.contains("**"))
        assertTrue(plain.contains("• satu"))
    }

    @Test
    fun docxKeepsLiteralMarkersWhenMarkdownOff() {
        val section = ExportSection("Bab", "Halo **bukan tebal** dan *bukan miring*", markdownEnabled = false)
        val bytes = DocxExport.bytes(ExportDocument("Uji", sections = listOf(section)))
        val xml = entries(bytes)["word/document.xml"].orEmpty()
        assertTrue(xml.contains("**bukan tebal**"))
        assertTrue(xml.contains("*bukan miring*"))
    }

    @Test
    fun docxHasRequiredParts() {
        val parts = entries(DocxExport.bytes(document))
        assertTrue(parts.containsKey("[Content_Types].xml"))
        assertTrue(parts.containsKey("_rels/.rels"))
        assertTrue(parts.containsKey("word/document.xml"))
        assertTrue(parts.containsKey("word/styles.xml"))
        val body = parts["word/document.xml"].orEmpty()
        assertTrue(body.contains("<w:pStyle w:val=\"Heading1\"/>"))
        assertTrue(body.contains("<w:b/>"))
        assertTrue(body.contains("Halo "))
    }

    @Test
    fun epubStartsWithStoredMimetype() {
        val bytes = EpubExport.bytes(document)
        val first = ByteArrayInputStream(bytes).let { input ->
            val zip = ZipInputStream(input)
            val entry = zip.nextEntry
            entry.name to zip.readBytes().toString(Charsets.UTF_8)
        }
        assertEquals("mimetype", first.first)
        assertEquals("application/epub+zip", first.second)
        val parts = entries(bytes)
        assertTrue(parts.containsKey("META-INF/container.xml"))
        assertTrue(parts.containsKey("OEBPS/content.opf"))
        assertTrue(parts.containsKey("OEBPS/nav.xhtml"))
        assertTrue(parts.containsKey("OEBPS/text/s1.xhtml"))
    }

    @Test
    fun markdownOffKeepsMarkersLiteral() {
        val section = ExportSection("Bab", "Halo **bukan tebal** dan *bukan miring*", markdownEnabled = false)
        val html = MarkdownHtml.bodyHtml(MarkdownHtml.blocks(section))
        assertTrue(html.contains("**bukan tebal**"))
        assertFalse(html.contains("<strong>"))
        assertFalse(html.contains("<em>"))
        assertTrue(TextExport.plainSection(section).contains("**bukan tebal**"))
    }

    @Test
    fun emptyEpubStillHasSpineItem() {
        val parts = entries(EpubExport.bytes(ExportDocument("Kosong", sections = emptyList())))
        val opf = parts["OEBPS/content.opf"].orEmpty()
        val nav = parts["OEBPS/nav.xhtml"].orEmpty()
        assertTrue(opf.contains("<itemref idref=\"ch1\"/>"))
        assertTrue(nav.contains("<li>"))
    }

    @Test
    fun epubEmbedsFontWhenChosen() {
        val font = ByteArray(2048) { 1 }
        val parts = entries(EpubExport.bytes(document, font))
        assertTrue(parts.containsKey("OEBPS/fonts/libratamentum.ttf"))
        assertTrue(parts["OEBPS/content.opf"].orEmpty().contains("fonts/libratamentum.ttf"))
        val css = parts["OEBPS/style.css"].orEmpty()
        assertTrue(css.contains("@font-face"))
        assertTrue(css.contains("LibratamentumFont"))
    }

    @Test
    fun epubWithoutFontKeepsDefaultStack() {
        val parts = entries(EpubExport.bytes(document))
        assertFalse(parts.containsKey("OEBPS/fonts/libratamentum.ttf"))
        assertFalse(parts["OEBPS/style.css"].orEmpty().contains("@font-face"))
    }

    @Test
    fun epubEmbeddedFontDisablesSyntheticBold() {
        val font = ByteArray(2048) { 1 }
        val css = entries(EpubExport.bytes(document, font))["OEBPS/style.css"].orEmpty()
        assertTrue(css.contains("@font-face{font-family:'LibratamentumFont';src:url('fonts/libratamentum.ttf');font-weight:400;font-style:normal;}"))
        assertTrue(
            css.contains(
                "body{font-family:'LibratamentumFont',Georgia,serif;font-weight:400;font-synthesis:none;-webkit-font-synthesis:none;",
            ),
        )
        assertTrue(
            css.contains(
                "h1,h2,h3,h4,strong,b{font-weight:400;font-synthesis:none;-webkit-font-synthesis:none;}",
            ),
        )
    }

    @Test
    fun epubWithoutFontKeepsDefaultBoldWeights() {
        val css = entries(EpubExport.bytes(document))["OEBPS/style.css"].orEmpty()
        assertFalse(css.contains("@font-face"))
        assertFalse(css.contains("font-synthesis"))
        assertFalse(css.contains("font-weight:400"))
        assertTrue(css.contains("body{font-family:Georgia,\"Times New Roman\",serif;line-height:1.7;"))
    }

    @Test
    fun epubManifestMatchesSections() {
        val two = document.copy(
            sections = document.sections + ExportSection("Bab Dua", "Isi kedua."),
        )
        val opf = entries(EpubExport.bytes(two))["OEBPS/content.opf"].orEmpty()
        assertTrue(opf.contains("id=\"ch1\""))
        assertTrue(opf.contains("id=\"ch2\""))
        assertTrue(opf.contains("<itemref idref=\"ch2\"/>"))
    }
}
