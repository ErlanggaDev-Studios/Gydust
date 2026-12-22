package id.libratamentum.app.import

import id.libratamentum.app.data.RichStyle
import id.libratamentum.app.data.StyleSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportReadersTest {
    private fun fixture(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("import/$name")!!.readBytes()

    private fun styleAt(body: String, spans: List<StyleSpan>, style: RichStyle, word: String): Boolean {
        val start = body.indexOf(word)
        if (start < 0) return false
        val end = start + word.length
        return spans.any { it.style == style && it.start <= start && it.end >= end }
    }

    @Test
    fun `txt memecah bab dari penanda BAB dan menjaga paragraf`() {
        val draft = readImport("catatan_harian.txt", fixture("sample.txt"))
        assertEquals("txt", draft.format)
        assertEquals("catatan harian", draft.title)
        assertEquals(listOf("BAB 1", "BAB 2"), draft.chapters.map { it.title })
        assertTrue(draft.chapters[0].body.contains("Matahari sudah tinggi"))
        assertTrue(draft.chapters[1].body.contains("Hujan turun sejak sore."))
        assertTrue(draft.chapters[0].spans.isEmpty())
    }

    @Test
    fun `txt tanpa penanda bab menjadi satu bab`() {
        val draft = readImport("puisi.txt", "Baris satu.\nBaris dua.".toByteArray())
        assertEquals(1, draft.chapters.size)
        assertEquals("puisi", draft.chapters[0].title)
        assertEquals("Baris satu.\nBaris dua.", draft.chapters[0].body)
        assertTrue(draft.warnings.isNotEmpty())
    }

    @Test
    fun `dekode txt mengenali BOM dan Windows-1252`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Halo".toByteArray()
        assertEquals("Halo", decodeImportText(bom))
        assertEquals("café", decodeImportText(byteArrayOf(0x63, 0x61, 0x66, 0xE9.toByte())))
    }

    @Test
    fun `menolak berkas kosong dan terlalu besar`() {
        var empty = false
        try {
            readImport("kosong.txt", ByteArray(0))
        } catch (error: ImportException) {
            empty = true
        }
        assertTrue(empty)
        var big = false
        try {
            readImport("besar.txt", ByteArray(ImportLimits.TEXT_BYTES + 1) { 'A'.code.toByte() })
        } catch (error: ImportException) {
            big = true
            assertTrue(error.message!!.contains("terlalu besar"))
        }
        assertTrue(big)
    }

    @Test
    fun `markdown mengambil front matter bab dan gaya sebaris`() {
        val draft = readImport("abaikan.md", fixture("sample.md"))
        assertEquals("markdown", draft.format)
        assertEquals("Catatan Perjalanan", draft.title)
        assertEquals("Putra", draft.author)
        assertEquals(listOf("Pelabuhan"), draft.chapters.map { it.title })
        val first = draft.chapters[0]
        assertFalse(first.body.contains("**"))
        assertTrue(first.body.contains("Pagi itu cerah sekali."))
        assertTrue(styleAt(first.body, first.spans, RichStyle.BOLD, "cerah"))
        assertTrue(styleAt(first.body, first.spans, RichStyle.ITALIC, "lembut"))
        assertTrue(styleAt(first.body, first.spans, RichStyle.QUOTE, "Laut selalu"))
        assertTrue(styleAt(first.body, first.spans, RichStyle.BULLET, "Tiket"))
        assertTrue(first.body.contains("* * *"))
        assertTrue(styleAt(first.body, first.spans, RichStyle.HEADING, "Malam"))
        assertTrue(styleAt(first.body, first.spans, RichStyle.CODE, "kapal"))
    }

    @Test
    fun `markdown tanpa heading menjadi satu bab bergaya`() {
        val draft = readImport("naskah.md", "Teks **tebal** dan *miring*.".toByteArray())
        assertEquals(1, draft.chapters.size)
        assertEquals("naskah", draft.title)
        assertEquals("Teks tebal dan miring.", draft.chapters[0].body)
        assertTrue(styleAt(draft.chapters[0].body, draft.chapters[0].spans, RichStyle.BOLD, "tebal"))
        assertTrue(styleAt(draft.chapters[0].body, draft.chapters[0].spans, RichStyle.ITALIC, "miring"))
    }

    @Test
    fun `html mengambil judul penulis bab dan gaya tanpa script`() {
        val draft = readImport("buku.html", fixture("sample.html"))
        assertEquals("html", draft.format)
        assertEquals("Buku HTML", draft.title)
        assertEquals("Sari", draft.author)
        assertEquals(listOf("Bab Satu", "Bab Dua"), draft.chapters.map { it.title })
        val first = draft.chapters[0]
        assertTrue(first.body.contains("Halo dunia yang indah."))
        assertTrue(styleAt(first.body, first.spans, RichStyle.BOLD, "dunia"))
        assertTrue(styleAt(first.body, first.spans, RichStyle.ITALIC, "indah"))
        assertTrue(styleAt(first.body, first.spans, RichStyle.QUOTE, "Kutipan pertama."))
        assertTrue(styleAt(first.body, first.spans, RichStyle.BULLET, "Butir satu"))
        assertTrue(first.body.contains("* * *"))
        assertFalse(first.body.contains("alert"))
        assertTrue(styleAt(draft.chapters[1].body, draft.chapters[1].spans, RichStyle.CODE, "kode"))
    }

    @Test
    fun `html tanpa heading menjadi satu bab`() {
        val draft = readImport("catatan.htm", "<html><body><p>Satu dua <b>tiga</b>.</p></body></html>".toByteArray())
        assertEquals(1, draft.chapters.size)
        assertEquals("catatan", draft.chapters[0].title)
        assertEquals("Satu dua tiga.", draft.chapters[0].body)
        assertTrue(styleAt(draft.chapters[0].body, draft.chapters[0].spans, RichStyle.BOLD, "tiga"))
    }

    @Test
    fun `menolak ekstensi tak dikenal`() {
        var failed = false
        try {
            readImport("buku.mobi", "isi".toByteArray())
        } catch (error: ImportException) {
            failed = true
            assertTrue(error.message!!.contains("tidak didukung"))
        }
        assertTrue(failed)
    }
}
