package id.libratamentum.app.import

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportOcrTest {
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4)
    private val jpg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)

    @Test
    fun `teks OCR dipecah per penanda bab`() {
        val draft = buildOcrImportDraft(
            pages = listOf("BAB 1\nHalo dunia dari gambar\nBAB 2\nIsi kedua"),
            title = "foto naskah",
            fileName = "foto_naskah.png",
            fileBytes = 100,
            fingerprint = "f",
        )
        assertEquals("image", draft.format)
        assertEquals("foto naskah", draft.title)
        assertEquals(listOf("BAB 1", "BAB 2"), draft.chapters.map { it.title })
        assertTrue(draft.chapters[0].body.contains("Halo dunia dari gambar"))
        assertTrue(draft.chapters[1].body.contains("Isi kedua"))
        assertTrue(draft.warnings.isNotEmpty())
    }

    @Test
    fun `teks OCR tanpa penanda bab menjadi satu bab`() {
        val draft = buildOcrImportDraft(
            pages = listOf("Halo dunia", "Baris kedua"),
            title = "",
            fileName = "halaman_1.jpg",
            fileBytes = 10,
            fingerprint = "f",
        )
        assertEquals(1, draft.chapters.size)
        assertEquals("halaman 1", draft.chapters[0].title)
        assertEquals("Halo dunia\nBaris kedua", draft.chapters[0].body)
    }

    @Test
    fun `teks OCR kosong ditolak`() {
        var failed = false
        try {
            buildOcrImportDraft(listOf("  ", "\n"), "", "a.png", 1, "f")
        } catch (error: ImportException) {
            failed = true
            assertTrue(error.message!!.contains("Teks tidak ditemukan"))
        }
        assertTrue(failed)
    }

    @Test
    fun `magic bytes mengenali PNG JPG dan menolak berkas lain`() {
        assertImageMagic(png)
        assertImageMagic(jpg)
        var failed = false
        try {
            assertImageMagic("bukan gambar".toByteArray())
        } catch (_: ImportException) {
            failed = true
        }
        assertTrue(failed)
    }
}
