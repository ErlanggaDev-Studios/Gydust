package id.libratamentum.app.import

import id.libratamentum.app.data.AppData
import id.libratamentum.app.data.RichStyle
import id.libratamentum.app.data.StyleSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportContractTest {
    @Test
    fun `mengenali tujuh format dari ekstensi`() {
        assertEquals("pdf", importFormatFromFilename("buku.pdf"))
        assertEquals("docx", importFormatFromFilename("Buku.DOCX"))
        assertEquals("epub", importFormatFromFilename("buku.epub"))
        assertEquals("html", importFormatFromFilename("buku.html"))
        assertEquals("html", importFormatFromFilename("buku.htm"))
        assertEquals("markdown", importFormatFromFilename("buku.md"))
        assertEquals("markdown", importFormatFromFilename("buku.markdown"))
        assertEquals("txt", importFormatFromFilename("buku.txt"))
        assertEquals("image", importFormatFromFilename("foto.png"))
        assertEquals("image", importFormatFromFilename("foto.JPG"))
        assertEquals("image", importFormatFromFilename("foto.jpeg"))
        assertEquals("image", importFormatFromFilename("foto.webp"))
    }

    @Test
    fun `menolak ekstensi tak dikenal dan nama tanpa ekstensi`() {
        assertNull(importFormatFromFilename("buku.mobi"))
        assertNull(importFormatFromFilename("buku"))
        assertNull(importFormatFromFilename(""))
    }

    @Test
    fun `mengambil nama berkas saja dari path`() {
        assertEquals("pdf", importFormatFromFilename("/sdcard/Download/buku.pdf"))
        assertEquals("markdown", importFormatFromFilename("C:\\Buku\\catatan.md"))
        assertEquals("buku.pdf", importBaseName("/sdcard/Download/buku.pdf"))
    }

    @Test
    fun `batas ukuran mengikuti format`() {
        assertEquals(ImportLimits.TEXT_BYTES, importMaxBytes("txt"))
        assertEquals(ImportLimits.TEXT_BYTES, importMaxBytes("markdown"))
        assertEquals(ImportLimits.TEXT_BYTES, importMaxBytes("html"))
        assertEquals(ImportLimits.PACKAGE_BYTES, importMaxBytes("pdf"))
        assertEquals(ImportLimits.PACKAGE_BYTES, importMaxBytes("docx"))
        assertEquals(ImportLimits.PACKAGE_BYTES, importMaxBytes("epub"))
        assertEquals(ImportLimits.IMAGE_BYTES, importMaxBytes("image"))
    }

    @Test
    fun `judul dari nama berkas tanpa ekstensi dan garis bawah`() {
        assertEquals("catatan harian penulis", importTitleFromFilename("catatan_harian_penulis.md"))
        assertEquals("Silat 2026", importTitleFromFilename("/unduhan/Silat 2026.epub"))
        assertEquals("tanpa-ekstensi", importTitleFromFilename("tanpa-ekstensi"))
        assertEquals("Tanpa judul", importTitleFromFilename("___"))
        assertEquals("Tanpa judul", importTitleFromFilename(""))
    }

    @Test
    fun `judul dipotong ke batas dan spasi dirapikan`() {
        assertEquals(ImportLimits.TITLE_CHARS, cleanBookTitle("a".repeat(ImportLimits.TITLE_CHARS + 40)).length)
        assertEquals("Naskah Baru", cleanBookTitle("  Naskah   Baru  "))
        assertEquals("Cadangan", cleanBookTitle("   ", "Cadangan"))
    }

    @Test
    fun `bab tanpa judul diberi nomor dan gaya dipotong ke panjang teks`() {
        val chapter = normalizeImportChapter(
            ImportChapter(
                title = "  ",
                body = "Halo dunia",
                spans = listOf(
                    StyleSpan(0, 4, RichStyle.BOLD),
                    StyleSpan(5, 999, RichStyle.ITALIC),
                    StyleSpan(50, 60, RichStyle.BOLD),
                ),
            ),
            2,
        )
        assertEquals("Bab 3", chapter.title)
        assertEquals(
            listOf(StyleSpan(0, 4, RichStyle.BOLD), StyleSpan(5, 10, RichStyle.ITALIC)),
            chapter.spans,
        )
    }

    @Test
    fun `makeImportDraft mengisi metadata yang hilang`() {
        val draft = makeImportDraft(
            format = "markdown",
            title = "",
            author = "  Putra  ",
            chapters = listOf(
                ImportChapter(
                    title = "# Bab",
                    body = "**tebal**",
                    spans = listOf(StyleSpan(0, 5, RichStyle.BOLD)),
                ),
            ),
            fileName = "/tmp/naskah satu.md",
            fileBytes = 12,
            fingerprint = "abc",
        )
        assertEquals("naskah satu", draft.title)
        assertEquals("Putra", draft.author)
        assertEquals("naskah satu.md", draft.fileName)
        assertEquals(listOf(StyleSpan(0, 5, RichStyle.BOLD)), draft.chapters.single().spans)
    }

    @Test
    fun `menolak naskah kosong`() {
        var failed = false
        try {
            makeImportDraft(
                format = "txt",
                title = "Kosong",
                author = "",
                chapters = listOf(ImportChapter("Bab", "   \n  ")),
                fileName = "kosong.txt",
                fileBytes = 3,
            )
        } catch (error: ImportException) {
            failed = true
            assertTrue(error.message!!.contains("Berkas kosong"))
        }
        assertTrue(failed)
    }

    @Test
    fun `menolak teks di atas batas karakter`() {
        val huge = "x".repeat(ImportLimits.TEXT_CHARS + 1)
        var failed = false
        try {
            makeImportDraft(
                format = "txt",
                title = "Besar",
                author = "",
                chapters = listOf(ImportChapter("Bab", huge)),
                fileName = "besar.txt",
                fileBytes = huge.length,
            )
        } catch (error: ImportException) {
            failed = true
            assertTrue(error.message!!.contains("terlalu panjang"))
        }
        assertTrue(failed)
    }

    @Test
    fun `buku hasil impor menjadi buku biasa dengan bab berurutan`() {
        val data = AppData()
        val input = ImportBookInput(
            title = "Naskah Impor",
            author = " Putra ",
            chapters = listOf(
                ImportChapter("Bab Satu", "Isi satu", listOf(StyleSpan(0, 3, RichStyle.BOLD))),
                ImportChapter("", "Isi dua"),
            ),
        )
        val next = buildImportedData(
            data = data,
            input = input,
            now = 1_000L,
            bookId = "b-1",
            chapterIds = listOf("c-1", "c-2"),
        )
        val book = next.books.single()
        assertEquals("b-1", book.id)
        assertEquals("Naskah Impor", book.title)
        assertEquals("Putra", book.author)
        assertEquals(0, book.cover)
        assertTrue(book.volumes.isEmpty())
        assertEquals(listOf("c-1", "c-2"), next.chapters.map { it.id })
        assertEquals(listOf(0, 1), next.chapters.map { it.order })
        assertTrue(next.chapters.all { it.bookId == "b-1" && it.volumeId == null && !it.markdown && it.deletedAt == null })
        assertEquals("Bab Satu", next.chapters[0].title)
        assertEquals("Bab 2", next.chapters[1].title)
        assertEquals(listOf(StyleSpan(0, 3, RichStyle.BOLD)), next.chapters[0].spans)
        assertEquals("c-1", next.settings.lastDocId)
        assertTrue(next.daily.isEmpty())
        assertEquals(data.books, next.copy(books = data.books).books)
    }

    @Test
    fun `buildImportedData menolak bab kosong tanpa mengubah data`() {
        val data = AppData()
        var failed = false
        try {
            buildImportedData(
                data = data,
                input = ImportBookInput(title = "Kosong", chapters = listOf(ImportChapter("Bab", "  "))),
                now = 1_000L,
                bookId = "b-1",
                chapterIds = listOf("c-1"),
            )
        } catch (error: ImportException) {
            failed = true
            assertTrue(error.message!!.contains("Berkas kosong"))
        }
        assertTrue(failed)
        assertTrue(data.books.isEmpty())
    }
}
