package id.libratamentum.app.import

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportPdfTest {
    private fun draft(
        pages: List<String>,
        title: String = "",
        author: String = "",
        fileName: String = "buku.pdf",
    ) = buildPdfImportDraft(
        pages = pages,
        title = title,
        author = author,
        cover = null,
        fileName = fileName,
        fileBytes = 100,
        fingerprint = "f",
    )

    @Test
    fun `memecah bab dari penanda BAB dan menjaga baris`() {
        val result = draft(
            pages = listOf("BAB 1\nHalo dunia\nBaris kedua\nBAB 2\nIsi bab dua"),
            title = "Buku PDF",
            author = "Penulis PDF",
        )
        assertEquals("pdf", result.format)
        assertEquals("Buku PDF", result.title)
        assertEquals("Penulis PDF", result.author)
        assertEquals(listOf("BAB 1", "BAB 2"), result.chapters.map { it.title })
        assertTrue(result.chapters[0].body.contains("Halo dunia"))
        assertTrue(result.chapters[0].body.contains("Baris kedua"))
        assertTrue(result.chapters[1].body.contains("Isi bab dua"))
    }

    @Test
    fun `tanpa penanda bab menjadi satu bab dengan judul dari nama berkas`() {
        val result = draft(pages = listOf("Baris satu\nBaris dua"), fileName = "catatan_pdf.pdf")
        assertEquals(1, result.chapters.size)
        assertEquals("catatan pdf", result.chapters[0].title)
        assertEquals("Baris satu\nBaris dua", result.chapters[0].body)
    }

    @Test
    fun `pdf tanpa lapisan teks ditolak`() {
        var failed = false
        try {
            draft(pages = listOf("   ", "\n"))
        } catch (error: ImportException) {
            failed = true
            assertTrue(error.message!!.contains("lapisan teks"))
        }
        assertTrue(failed)
    }

    @Test
    fun `sampul diteruskan ke draf`() {
        val cover = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
        val result = buildPdfImportDraft(
            pages = listOf("Halo"),
            title = "Buku",
            author = "",
            cover = cover,
            fileName = "buku.pdf",
            fileBytes = 5,
            fingerprint = "f",
        )
        assertEquals(cover.toList(), result.coverImage!!.toList())
        assertEquals(cover.toList(), result.coverSource!!.toList())
    }
}
