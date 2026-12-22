package id.libratamentum.app.import

import id.libratamentum.app.data.RichStyle
import id.libratamentum.app.data.StyleSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ImportBinaryTest {
    private fun xml(body: String) = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>$body"

    private fun zip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { stream ->
            for ((name, data) in entries) {
                stream.putNextEntry(ZipEntry(name))
                stream.write(data)
                stream.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun styleAt(body: String, spans: List<StyleSpan>, style: RichStyle, word: String): Boolean {
        val start = body.indexOf(word)
        if (start < 0) return false
        return spans.any { it.style == style && it.start <= start && it.end >= start + word.length }
    }

    private fun buildDocx(withThumbnail: Boolean = false, withBody: Boolean = true): ByteArray {
        val styles = xml(
            """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
                """<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/></w:style>""" +
                """<w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/></w:style>""" +
                """</w:styles>""",
        )
        val core = xml(
            """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
                """<dc:title>Buku Dokumen</dc:title><dc:creator>Penulis Word</dc:creator></cp:coreProperties>""",
        )
        val document = xml(
            """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""" +
                """<w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Bab Satu</w:t></w:r></w:p>""" +
                """<w:p><w:r><w:t>Halo </w:t></w:r><w:r><w:rPr><w:b/></w:rPr><w:t>tebal</w:t></w:r>""" +
                """<w:r><w:t> dan </w:t></w:r><w:r><w:rPr><w:i/></w:rPr><w:t>miring</w:t></w:r><w:r><w:t>.</w:t></w:r></w:p>""" +
                """<w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr><w:r><w:t>Butir satu</w:t></w:r></w:p>""" +
                """<w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Bab Dua</w:t></w:r></w:p>""" +
                """<w:p><w:pPr><w:pStyle w:val="Heading2"/></w:pPr><w:r><w:t>Subjudul</w:t></w:r></w:p>""" +
                """<w:p><w:r><w:t>Isi bab dua.</w:t></w:r></w:p></w:body></w:document>""",
        )
        val entries = mutableListOf(
            "[Content_Types].xml" to xml("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"/>""").toByteArray(),
            "word/styles.xml" to styles.toByteArray(),
            "docProps/core.xml" to core.toByteArray(),
        )
        if (withBody) entries += "word/document.xml" to document.toByteArray()
        if (withThumbnail) entries += "docProps/thumbnail.jpeg" to byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
        return zip(entries)
    }

    private fun buildEpub(drm: Boolean = false, singleSpine: Boolean = false): ByteArray {
        val container = xml(
            """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">""" +
                """<rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
        )
        val chapters = if (singleSpine) {
            listOf(
                xml(
                    """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Tunggal</title></head><body>""" +
                        """<h1>Bab A</h1><p>Satu <strong>dua</strong>.</p><h1>Bab B</h1><p>Tiga.</p></body></html>""",
                ).toByteArray(),
            )
        } else {
            listOf(
                xml(
                    """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Satu</title></head><body>""" +
                        """<h1>Bab Satu</h1><p>Halo <em>dunia</em>.</p><ul><li>Butir</li></ul></body></html>""",
                ).toByteArray(),
                xml(
                    """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Dua</title></head><body>""" +
                        """<h1>Bab Dua</h1><p>Isi kedua.</p></body></html>""",
                ).toByteArray(),
            )
        }
        val manifest = chapters.indices.joinToString("") {
            """<item id="ch${it + 1}" href="text/s${it + 1}.xhtml" media-type="application/xhtml+xml"/>"""
        }
        val spine = chapters.indices.joinToString("") { """<itemref idref="ch${it + 1}"/>""" }
        val opf = xml(
            """<package xmlns="http://www.idpf.org/2007/opf" version="3.0">""" +
                """<metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Buku EPUB</dc:title><dc:creator>Penulis EPUB</dc:creator></metadata>""" +
                """<manifest>$manifest<item id="cover-img" href="images/cover.jpg" media-type="image/jpeg" properties="cover-image"/></manifest>""" +
                """<spine>$spine</spine></package>""",
        )
        val entries = mutableListOf(
            "mimetype" to "application/epub+zip".toByteArray(),
            "META-INF/container.xml" to container.toByteArray(),
            "OEBPS/content.opf" to opf.toByteArray(),
            "OEBPS/images/cover.jpg" to byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()),
        )
        chapters.forEachIndexed { index, data -> entries += "OEBPS/text/s${index + 1}.xhtml" to data }
        if (drm) {
            entries += "META-INF/encryption.xml" to xml(
                """<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container" xmlns:enc="http://www.w3.org/2001/04/xmlenc#">""" +
                    """<enc:EncryptedData><enc:CipherData><enc:CipherReference URI="OEBPS/text/s1.xhtml"/></enc:CipherData></enc:EncryptedData></encryption>""",
            ).toByteArray()
        }
        return zip(entries)
    }

    @Test
    fun `docx terbaca dengan bab heading butir gaya dan sampul`() {
        val draft = readImport("abaikan.docx", buildDocx(withThumbnail = true))
        assertEquals("docx", draft.format)
        assertEquals("Buku Dokumen", draft.title)
        assertEquals("Penulis Word", draft.author)
        assertEquals(listOf("Bab Satu", "Bab Dua"), draft.chapters.map { it.title })
        val first = draft.chapters[0]
        assertTrue(first.body.contains("Halo tebal dan miring."))
        assertTrue(styleAt(first.body, first.spans, RichStyle.BOLD, "tebal"))
        assertTrue(styleAt(first.body, first.spans, RichStyle.ITALIC, "miring"))
        assertTrue(styleAt(first.body, first.spans, RichStyle.BULLET, "Butir satu"))
        val second = draft.chapters[1]
        assertTrue(styleAt(second.body, second.spans, RichStyle.HEADING, "Subjudul"))
        assertTrue(second.body.contains("Isi bab dua."))
        assertTrue(draft.coverImage != null && draft.coverImage!!.size == 4)
        assertEquals(draft.coverSource!!.toList(), draft.coverImage!!.toList())
    }

    @Test
    fun `docx rusak atau tanpa isi ditolak`() {
        var failed = 0
        for (bytes in listOf(buildDocx(withBody = false), "bukan zip".toByteArray())) {
            try {
                readImport("rusak.docx", bytes)
            } catch (error: ImportException) {
                failed += 1
            }
        }
        assertEquals(2, failed)
    }

    @Test
    fun `epub terbaca dengan metadata bab gaya dan sampul`() {
        val draft = readImport("buku.epub", buildEpub())
        assertEquals("epub", draft.format)
        assertEquals("Buku EPUB", draft.title)
        assertEquals("Penulis EPUB", draft.author)
        assertEquals(listOf("Bab Satu", "Bab Dua"), draft.chapters.map { it.title })
        val first = draft.chapters[0]
        assertTrue(first.body.contains("Halo dunia."))
        assertTrue(styleAt(first.body, first.spans, RichStyle.ITALIC, "dunia"))
        assertTrue(styleAt(first.body, first.spans, RichStyle.BULLET, "Butir"))
        assertTrue(draft.chapters[1].body.contains("Isi kedua."))
        assertTrue(draft.coverImage != null && draft.coverImage!!.size == 4)
    }

    @Test
    fun `epub satu spine dipecah menurut heading`() {
        val draft = readImport("tunggal.epub", buildEpub(singleSpine = true))
        assertEquals(listOf("Bab A", "Bab B"), draft.chapters.map { it.title })
        assertTrue(draft.chapters[0].body.contains("Satu dua."))
    }

    @Test
    fun `epub ber-DRM dan paket rusak ditolak`() {
        var drm = false
        try {
            readImport("drm.epub", buildEpub(drm = true))
        } catch (error: ImportException) {
            drm = true
            assertTrue(error.message!!.contains("DRM"))
        }
        assertTrue(drm)
        var broken = false
        try {
            readImport("rusak.epub", "bukan zip".toByteArray())
        } catch (_: ImportException) {
            broken = true
        }
        assertTrue(broken)
    }
}
