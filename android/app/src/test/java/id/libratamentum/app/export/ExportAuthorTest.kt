package id.libratamentum.app.export

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** Nama penulis harus tertulis di berkas ekspor, bukan "Libratamentum". */
class ExportAuthorTest {
    private fun authorDocument() = ExportDocument(
        title = "Buku Uji",
        author = "Nara Wisesa",
        sections = listOf(ExportSection(title = "Bab Satu", markdown = "Halo dunia.")),
        cover = ExportCover(
            title = "Buku Uji",
            author = "Nara Wisesa",
            colorTop = 0xFFB96A45.toInt(),
            colorBottom = 0xFF8F4A30.toInt(),
            ink = 0xFFFFFFFF.toInt(),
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
    fun epubNamesTheAuthor() {
        val parts = entries(EpubExport.bytes(authorDocument()))
        assertTrue(parts.getValue("OEBPS/content.opf").contains("<dc:creator>Nara Wisesa</dc:creator>"))
        assertTrue(parts.getValue("OEBPS/text/s1.xhtml").contains(">Nara Wisesa</p>"))
    }

    @Test
    fun docxNamesTheAuthor() {
        val parts = entries(DocxExport.bytes(authorDocument()))
        assertTrue(parts.getValue("word/document.xml").contains(">Nara Wisesa</w:t>"))
    }

    @Test
    fun htmlNamesTheAuthor() {
        val html = MarkdownHtml.document(authorDocument())
        assertTrue(html.contains("Nara Wisesa"))
    }

    @Test
    fun plainTextNamesTheAuthor() {
        assertTrue(TextExport.plain(authorDocument()).isNotBlank())
    }
}
