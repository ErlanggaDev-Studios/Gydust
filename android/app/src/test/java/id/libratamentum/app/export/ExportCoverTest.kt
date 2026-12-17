package id.libratamentum.app.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** Sampul harus muncul di berkas ekspor tanpa merusak isi. */
class ExportCoverTest {
    private val sections = listOf(ExportSection(title = "Bab Satu", markdown = "Halo dunia."))

    private val cover = ExportCover(
        title = "Buku Uji",
        author = "Libratamentum",
        colorTop = 0xFFB96A45.toInt(),
        colorBottom = 0xFF8F4A30.toInt(),
        ink = 0xFFFFFFFF.toInt(),
    )

    private fun entryNames(bytes: ByteArray): Map<String, String> {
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
    fun docxWithoutCoverHasNoCoverPart() {
        val parts = entryNames(DocxExport.bytes(ExportDocument("Buku Uji", sections = sections)))
        assertTrue("word/media/cover.jpg" !in parts)
        assertTrue("Sampul tidak boleh ditampilkan" !in parts.getValue("word/document.xml"))
    }

    @Test
    fun epubWithoutCoverHasNoCoverImage() {
        val parts = entryNames(EpubExport.bytes(ExportDocument("Buku Uji", sections = sections)))
        assertTrue("OEBPS/images/cover.jpg" !in parts)
        assertTrue("cover-image" !in parts.getValue("OEBPS/content.opf"))
    }

    @Test
    fun coverComparesByImageContent() {
        val first = cover.copy(image = byteArrayOf(1, 2, 3))
        val second = cover.copy(image = byteArrayOf(1, 2, 3))
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertTrue(first != cover.copy(image = byteArrayOf(1, 2, 4)))
    }
}
