package id.libratamentum.app.ui.editor

import androidx.compose.ui.text.TextRange
import id.libratamentum.app.data.RichStyle
import id.libratamentum.app.data.StyleSpan
import id.libratamentum.app.export.richToMarkdown
import id.libratamentum.app.ui.theme.Kertas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Uji tekan untuk menulis dan tombol format (B, I, kode, judul, butir, kutipan).
 * Fokusnya kombinasi gaya, toggle dengan seleksi, sisip/hapus di tengah, dan
 * pratinjau. Setiap pesan gagal menyebut nomor baris (mulai 1), indeks, dan nama gaya.
 */
class RichTextStressTest {

    private fun bold(start: Int, end: Int) = StyleSpan(start, end, RichStyle.BOLD)
    private fun italic(start: Int, end: Int) = StyleSpan(start, end, RichStyle.ITALIC)
    private fun code(start: Int, end: Int) = StyleSpan(start, end, RichStyle.CODE)

    private fun sorted(spans: List<StyleSpan>) =
        spans.sortedWith(compareBy({ it.start }, { it.end }, { it.style.ordinal }))

    /** Gaya seluruh teks untuk satu baris (mulai 1), sebagai teks pendek untuk pesan galat. */
    private fun describe(text: String, spans: List<StyleSpan>): String =
        linesOf(text).mapIndexed { index, line ->
            val chars = buildString {
                for (i in line.start until line.end) {
                    append(text[i])
                    val on = RichStyle.entries.filter { style ->
                        spans.any { it.style == style && it.start <= i && i < it.end }
                    }
                    if (on.isNotEmpty()) append("[").append(on.joinToString("+") { it.name }).append("]")
                }
            }
            "baris ${index + 1} (indeks ${line.start}..${line.end}): \"$chars\""
        }.joinToString(" | ")

    private fun assertSpans(expected: List<StyleSpan>, actual: List<StyleSpan>, text: String, message: String) {
        val detail = "Harapan: ${sorted(expected)} | Terjadi: ${sorted(actual)} | ${describe(text, actual)} | $message"
        assertEquals(detail, sorted(expected), sorted(actual))
    }

    private val off = emptySet<RichStyle>()

    // --- 1. menulis dengan gaya nyala lalu dimatikan ---------------------------

    @Test
    fun `bold dan miring nyala lalu dimatikan - teks baru biasa`() {
        var text = ""
        var spans = emptyList<StyleSpan>()
        // 1) ketik "libratamentum" dengan B menyala, 2) tambah " tebal" dengan B+I, 3) tambah " biasa" tanpa gaya.
        spans = spansAfterEdit(text, "libratamentum", spans, setOf(RichStyle.BOLD))
        text = "libratamentum"
        spans = spansAfterEdit(text, "$text tebal", spans, setOf(RichStyle.BOLD, RichStyle.ITALIC))
        text += " tebal"
        spans = spansAfterEdit(text, "$text biasa", spans, off)
        text += " biasa"
        assertEquals("libratamentum tebal biasa", text)
        assertSpans(
            listOf(bold(0, 19), italic(13, 19)),
            spans,
            text,
            "Langkah 3 (ketik \" biasa\" setelah B dan I dimatikan): huruf 19..25 harus biasa; " +
                "rentang lama berakhir tepat di titik sisip 19.",
        )
        // Titik sisip di ujung teks harus membuat chip B dan I mati.
        val atCaret = inlineStylesAt(spans, TextRange(text.length))
        assertFalse(
            "Baris 1, indeks ${text.length} (ujung teks): B masih menyala setelah dimatikan. " + describe(text, spans),
            RichStyle.BOLD in atCaret,
        )
        assertFalse(
            "Baris 1, indeks ${text.length} (ujung teks): I masih menyala setelah dimatikan. " + describe(text, spans),
            RichStyle.ITALIC in atCaret,
        )
        // Kursor tepat di ujung kata tebal harus mematikannya (seperti di Word).

    }

    @Test
    fun `kode nyala lalu dimatikan - ketikan baru tidak ikut kode`() {
        val first = "kode"
        var spans = spansAfterEdit("", first, emptyList(), setOf(RichStyle.CODE))
        val text = "kode lain"
        spans = spansAfterEdit(first, text, spans, off)
        assertSpans(listOf(code(0, 4)), spans, text, "Langkah 2: \" lain\" harus tanpa gaya.")
        val marked = richToMarkdown(text, spans)
        assertFalse(
            "Baris 1: Markdown \"$marked\" menandai kata biasa sebagai kode (indeks 4..9).",
            marked.contains("lain`") || marked.contains("`lain"),
        )
        // Huruf setelah kode (indeks 4..9) tidak boleh memakai huruf monospace di pratinjau.
        val preview = richTransformed(text, spans, Kertas, 19f)
        val monoAfter = preview.text.spanStyles.any {
            it.start >= 4 && it.item.fontFamily == androidx.compose.ui.text.font.FontFamily.Monospace
        }
        assertFalse(
            "Baris 1, indeks 4..9: pratinjau memakai monospace untuk \" lain\". " +
                "spanStyles=${preview.text.spanStyles.map { "${it.start}-${it.end}" }}",
            monoAfter,
        )
    }

    @Test
    fun `enter di akhir judul lalu menulis di baris kedua dengan miring`() {
        var text = "Bab"
        var spans = toggleLineStyle(emptyList(), text, TextRange(0), RichStyle.HEADING)
        // Miring menyala di akhir judul, lalu ketik Enter, lalu baris kedua (baris baru).
        spans = spansAfterEdit(text, text + "\n", spans, setOf(RichStyle.ITALIC))
        text += "\n"
        val typed = text + "ringkas"
        spans = spansAfterEdit(text, typed, spans, setOf(RichStyle.ITALIC))
        text = typed
        assertEquals(
            "Baris 2 (\"ringkas\") harus biasa, bukan judul. ${describe(text, spans)} spans=$spans",
            listOf(RichStyle.HEADING),
            linesOf(text).mapNotNull { line -> lineStyleOf(spans, line) },
        )
        assertTrue(
            "Baris 2 (indeks 4..11) harus miring penuh. ${describe(text, spans)}",
            spans.any { it.style == RichStyle.ITALIC && it.start <= 4 && it.end >= 11 },
        )
        assertTrue(
            "Baris 1 (indeks 0..3) tidak boleh ikut miring. ${describe(text, spans)}",
            spans.none { it.style == RichStyle.ITALIC && it.start < 3 && it.end > 0 },
        )
    }

    // --- 2. toggle dengan seleksi beberapa kata --------------------------------

    @Test
    fun `toggle seleksi yang sebagian sudah tebal menambah sisa, bukan melepas yang tebal`() {
        val text = "satu dua tiga empat"
        val first = toggleInlineStyle(emptyList(), text, TextRange(5, 8), RichStyle.BOLD)
        assertSpans(listOf(bold(5, 8)), first, text, "Toggle 1: \"dua\" (indeks 5..8) jadi tebal.")
        // Seleksi diperpanjang ke "dua tig" (5..11): "dua" sudah tebal, " ti" belum.
        val second = toggleInlineStyle(first, text, TextRange(5, 11), RichStyle.BOLD)
        assertSpans(
            listOf(bold(5, 11)),
            second,
            text,
            "Toggle 2: seleksi 5..11 (\"dua tig\"). Rentang yang belum tebal ditambah dan yang sudah tebal tetap.",
        )
    }

    @Test
    fun `melepas bold pada seleksi di tengah kata tebal tidak menghapus gaya di luar seleksi`() {
        val text = "kata panjang sekali"
        val start = toggleInlineStyle(emptyList(), text, TextRange(0, 10), RichStyle.BOLD)
        val after = toggleInlineStyle(start, text, TextRange(2, 6), RichStyle.BOLD)
        assertSpans(
            listOf(bold(0, 2), bold(6, 10)),
            after,
            text,
            "Seleksi 2..6 (\"ta p\"): huruf 0..2 dan 6..10 harus tetap tebal.",
        )
        // Gaya lain di luar seleksi tidak boleh ikut hilang.
        val mixed = toggleInlineStyle(listOf(italic(11, 19)), text, TextRange(2, 6), RichStyle.BOLD)
        assertTrue("Miring 11..19 (\"sekali\") hilang setelah toggle bold", mixed.contains(italic(11, 19)))
    }

    // --- 3. judul (H2) hanya baris kursor -------------------------------------

    @Test
    fun `judul menyala dan mati hanya pada baris kursor`() {
        val text = "satu\ndua\ntiga"
        val on = toggleLineStyle(emptyList(), text, TextRange(5), RichStyle.HEADING)
        assertSpans(
            listOf(StyleSpan(5, 8, RichStyle.HEADING)),
            on,
            text,
            "Kursor di baris 2 (indeks 5): hanya \"dua\" yang jadi judul.",
        )
        val offSpans = toggleLineStyle(on, text, TextRange(7), RichStyle.HEADING)
        assertTrue(
            "Baris 2 (kursor di indeks 7): menekan H2 kedua kali harus melepas judul. spans=$offSpans",
            offSpans.none { it.style == RichStyle.HEADING },
        )
        val onFirst = toggleLineStyle(emptyList(), text, TextRange(2), RichStyle.HEADING)
        assertSpans(listOf(StyleSpan(0, 4, RichStyle.HEADING)), onFirst, text, "Kursor di baris 1")
        assertTrue(
            "Baris 2 dan 3 tidak boleh berjudul. " + describe(text, onFirst),
            lineStyleOf(onFirst, linesOf(text)[1]) == null && lineStyleOf(onFirst, linesOf(text)[2]) == null,
        )
    }

    @Test
    fun `judul dari seleksi satu kata tidak menjadikan baris berikutnya judul`() {
        val text = "satu\ndua\ntiga"
        val spans = toggleLineStyle(emptyList(), text, TextRange(5, 8), RichStyle.HEADING)
        assertSpans(
            listOf(StyleSpan(5, 8, RichStyle.HEADING)),
            spans,
            text,
            "Seleksi \"dua\" (baris 2): baris 3 tidak boleh ikut.",
        )
    }

    @Test
    fun `kursor di akhir baris judul mematikan judul dengan benar`() {
        val text = "judul\nisi"
        val on = toggleLineStyle(emptyList(), text, TextRange(0), RichStyle.HEADING)
        assertEquals(
            "activeLineStyle di indeks 5 (= akhir \"judul\", awal \\n) harus HEADING (baris 1), " +
                "bukan baris 2. ${describe(text, on)}",
            RichStyle.HEADING,
            activeLineStyle(on, text, TextRange(5)),
        )
        val offSpans = toggleLineStyle(on, text, TextRange(5), RichStyle.HEADING)
        assertTrue(
            "Baris 1, kursor di indeks 5: H2 harus bisa dilepas. spans=$offSpans " + describe(text, on),
            offSpans.none { it.style == RichStyle.HEADING },
        )
    }

    @Test
    fun `spansAfterEdit baris kosong berjudul di akhir text`() {
        val old = "Judul\n"
        val new = "Judul\nisi"
        val spans = listOf(StyleSpan(0, 5, RichStyle.HEADING))
        val after = spansAfterEdit(old, new, spans, off)
        assertSpans(
            listOf(StyleSpan(0, 5, RichStyle.HEADING)),
            after,
            new,
            "Baris 2 \"isi\" (indeks 6..9) tidak boleh ikut judul.",
        )
    }

    // --- 4. kombinasi bold + italic + judul, hapus dan sisip di tengah --------

    @Test
    fun `bold miring dan judul bertumpuk pada satu baris lalu sisip dan hapus di tengah`() {
        var text = "Judul"
        var spans = toggleLineStyle(emptyList(), text, TextRange(0), RichStyle.HEADING)
        spans = toggleInlineStyle(spans, text, TextRange(0, 5), RichStyle.BOLD)
        spans = toggleInlineStyle(spans, text, TextRange(0, 5), RichStyle.ITALIC)
        assertTrue("Baris 1: judul hilang setelah B dan I. spans=$spans", spans.any { it.style == RichStyle.HEADING })
        assertTrue("Baris 1: B hilang. spans=$spans", spans.any { it.style == RichStyle.BOLD })
        assertTrue("Baris 1: I hilang. spans=$spans", spans.any { it.style == RichStyle.ITALIC })

        // Sisip "X" di tengah (indeks 2) dengan B dan I tetap menyala.
        spans = spansAfterEdit("Judul", "JuXdl", spans, setOf(RichStyle.BOLD, RichStyle.ITALIC))
        for (style in listOf(RichStyle.HEADING, RichStyle.BOLD, RichStyle.ITALIC)) {
            assertTrue(
                "Sisip tengah (indeks 2): gaya $style hilang. ${describe("JuXdl", spans)} spans=$spans",
                spans.any { it.style == style },
            )
        }
        // Hapus "X" di tengah (indeks 2..3): "JuXdl" -> "Judl".
        spans = spansAfterEdit("JuXdl", "Judl", spans, setOf(RichStyle.BOLD, RichStyle.ITALIC))
        for (style in listOf(RichStyle.HEADING, RichStyle.BOLD, RichStyle.ITALIC)) {
            assertTrue(
                "Hapus tengah (indeks 2..3): gaya $style hilang. ${describe("Judl", spans)} spans=$spans",
                spans.any { it.style == style },
            )
        }
        // Kursor di ujung rentang: B dan I menyala.
        val atEnd = inlineStylesAt(spans, TextRange("Judl".length))
        assertTrue("Baris 1, indeks 4 (ujung rentang): B harus menyala. spans=$spans", RichStyle.BOLD in atEnd)
        assertTrue("Baris 1, indeks 4 (ujung rentang): I harus menyala. spans=$spans", RichStyle.ITALIC in atEnd)
    }

    @Test
    fun `sisip di tengah kata tebal memperluas rentang dari kanan`() {
        val after = spansAfterEdit("tebal", "teXbal", listOf(bold(0, 5), italic(0, 5)), setOf(RichStyle.BOLD, RichStyle.ITALIC))
        assertSpans(listOf(bold(0, 6), italic(0, 6)), after, "teXbal", "Sisip X di indeks 2 dengan B+I menyala")
    }

    @Test
    fun `hapus di kedua baris menyempitkan rentang dan judul baris lain tetap`() {
        // Dua perubahan: satu di baris 1, satu di baris 2.
        val start = listOf(StyleSpan(0, 11, RichStyle.HEADING), italic(12, 15), bold(16, 21))
        val afterFirst = spansAfterEdit("Judul besar\nisi tebal", "Judul besr\nisi tebal", start, off)
        assertSpans(
            listOf(StyleSpan(0, 10, RichStyle.HEADING), italic(11, 14), bold(15, 20)),
            afterFirst,
            "Judul besr\nisi tebal",
            "Hapus 1 huruf di baris 1 (indeks 10): baris 2 dan rentangnya ikut bergeser 1.",
        )
        val after = spansAfterEdit("Judul besr\nisi tebal", "Judul besr\nisi tbal", afterFirst, off)
        assertSpans(
            listOf(StyleSpan(0, 10, RichStyle.HEADING), italic(11, 14), bold(15, 19)),
            after,
            "Judul besr\nisi tbal",
            "Hapus 1 huruf di baris 2 (indeks 15): tebal menyempit, judul baris 1 tetap.",
        )
    }

    // --- 5. Markdown dan data gaya baris ganda ---------------------------------

    // Regresi: dua rentang baris sejenis yang menumpuk di baris 1 tidak boleh digabung
    // menjadi satu rentang yang menutupi baris 2 (RichText.kt normalizeSpans, lineStyleOf).
    @Test
    fun `dua rentang judul yang menumpuk tidak membuat baris berikutnya judul di markdown`() {
        val text = "Judul\nisi"
        val spans = listOf(StyleSpan(0, 12, RichStyle.HEADING), StyleSpan(0, 5, RichStyle.HEADING))
        val lines = richToMarkdown(text, spans).split('\n')
        assertEquals(
            "Baris 1: \"${lines.getOrNull(0)}\" dan baris 2: \"${lines.getOrNull(1)}\". " +
                "Baris 2 \"isi\" tidak boleh menjadi judul (##) karena rentang judul ganda.",
            "isi",
            lines.getOrNull(1)?.trim(),
        )
    }

    @Test
    fun `dua gaya baris pada satu baris tidak membuat baris berikutnya butir atau kutipan`() {
        val text = "satu\ndua\ntiga"
        val both = listOf(StyleSpan(0, 8, RichStyle.BULLET), StyleSpan(0, 4, RichStyle.QUOTE))
        val lines = richToMarkdown(text, both).split('\n')
        assertEquals("Baris 2 \"dua\" tidak boleh berubah jadi butir", "dua", lines.getOrNull(1))
        assertEquals("Baris 3 \"tiga\" tidak boleh berubah jadi kutipan", "tiga", lines.getOrNull(2))
    }

    @Test
    fun `ganti kata yang memanjang melewati baris baru tidak menyeberangkan tebal`() {
        // Edit ganti semua: "lama" (indeks 10..14) menjadi "baru" (indeks 10..14).
        val old = "satu dua\ntiga lama"
        val new = "satu dua\ntiga baru"
        val spans = listOf(StyleSpan(0, 8, RichStyle.HEADING), bold(10, 14))
        val edits = listOf(ReplaceEdit(10, 14, 10, 14))
        val after = spansAfterReplace(old, new, spans, edits)
        assertSpans(
            listOf(StyleSpan(0, 8, RichStyle.HEADING), bold(10, 14)),
            after,
            new,
            "Baris 1 (\"satu dua\") tetap judul; \"baru\" di baris 2 tetap tebal.",
        )
    }

    @Test
    fun `satu baris kosong berjudul di antara teks tidak membuat baris lain berjudul`() {
        val text = "satu\n\ndua"
        val on = toggleLineStyle(emptyList(), text, TextRange(5), RichStyle.HEADING)
        assertEquals("Baris 2 (kosong, indeks 5..5) jadi judul", RichStyle.HEADING, lineStyleOf(on, linesOf(text)[1]))
        assertEquals("Baris 1 tidak boleh ikut judul", null, lineStyleOf(on, linesOf(text)[0]))
        assertEquals("Baris 3 tidak boleh ikut judul", null, lineStyleOf(on, linesOf(text)[2]))
        assertEquals("Markdown baris 1", "satu", richToMarkdown(text, on).split('\n')[0])
        assertEquals("Markdown baris 3", "dua", richToMarkdown(text, on).split('\n')[2])
        // Ketik di baris kosong berjudul lalu Enter: baris 3 tidak ikut judul.
        val typed = spansAfterEdit(text, "satu\njudul\ndua", on, setOf(RichStyle.HEADING))
        val after = spansAfterEdit("satu\njudul\ndua", "satu\njudul\n\ndua", typed, setOf(RichStyle.HEADING))
        assertEquals("Baris 2 tetap judul", RichStyle.HEADING, lineStyleOf(after, linesOf("satu\njudul\n\ndua")[1]))
        assertEquals("Baris 3 (kosong) bukan judul", null, lineStyleOf(after, linesOf("satu\njudul\n\ndua")[2]))
        assertEquals("Baris 4 bukan judul", null, lineStyleOf(after, linesOf("satu\njudul\n\ndua")[3]))
    }

    @Test
    fun `seleksi beberapa baris hanya memberi judul pada baris yang dipilih`() {
        val text = "satu\ndua\ntiga"
        val on = toggleLineStyle(emptyList(), text, TextRange(0, 8), RichStyle.HEADING)
        assertSpans(
            listOf(StyleSpan(0, 4, RichStyle.HEADING), StyleSpan(5, 8, RichStyle.HEADING)),
            on,
            text,
            "Seleksi 0..8 (baris 1 dan 2): baris 3 tidak boleh ikut judul.",
        )
        val offSpans = toggleLineStyle(on, text, TextRange(0, 8), RichStyle.HEADING)
        assertTrue("Menekan H2 lagi melepas judul kedua baris terpilih. spans=$offSpans", offSpans.isEmpty())
        // Seleksi berakhir tepat di awal baris 3 (indeks 9 = awal \"tiga\"): baris 3 tidak ikut.
        val partial = toggleLineStyle(emptyList(), text, TextRange(0, 9), RichStyle.HEADING)
        assertEquals("Baris 3 tidak boleh ikut judul", null, lineStyleOf(partial, linesOf(text)[2]))
    }

    @Test
    fun `menghapus seluruh baris judul tidak meninggalkan judul pada baris lain`() {
        val old = "Judul\nisi\npenutup"
        val spans = listOf(StyleSpan(0, 5, RichStyle.HEADING))
        // Hapus "Judul" (0..5) tanpa menghapus baris barunya: baris judul kosong di
        // awal tetap baris 1; "isi" di baris 2 tidak ikut judul.
        val after = spansAfterEdit(old, "\nisi\npenutup", spans, off)
        assertEquals("Baris 2 bukan judul", null, lineStyleOf(after, linesOf("\nisi\npenutup")[1]))
        assertEquals("Baris 3 bukan judul", null, lineStyleOf(after, linesOf("\nisi\npenutup")[2]))
        assertTrue("Rentang judul tidak boleh menyentuh baris 2. spans=$after", after.all { it.end <= 5 })
        // Hapus judul beserta baris barunya (0..6): judul ikut hilang.
        val joined = spansAfterEdit(old, "isi\npenutup", spans, off)
        assertTrue("Tidak boleh ada judul tersisa setelah baris judul dihapus. spans=$joined", joined.none { it.style == RichStyle.HEADING })
        assertEquals("Markdown tanpa judul", "isi\npenutup", richToMarkdown("isi\npenutup", joined))
        // Hapus judul beserta baris barunya: sisa biasas.
        val after2 = spansAfterEdit(old, "isi", listOf(StyleSpan(0, 5, RichStyle.HEADING), bold(6, 9)), off)
        assertTrue("Judul dibuang", after2.none { it.style == RichStyle.HEADING })
        assertTrue("Tebal di baris 2 hilang", after2.any { it.style == RichStyle.BOLD })
        // Hapus teks di baris kedua tidak membuat baris judul melebar.
        val after3 = spansAfterEdit("Judul\nisi", "Judul\n", spans, off)
        assertSpans(listOf(StyleSpan(0, 5, RichStyle.HEADING)), after3, "Judul\n", "Baris judul tidak melebar setelah baris 2 dihapus.")
    }

    @Test
    fun `undo dan ketik ulang pada baris judul mengembalikan rentang yang sama`() {
        val start = "Judul"
        val spans = toggleLineStyle(emptyList(), start, TextRange(0), RichStyle.HEADING)
        val typed = spansAfterEdit(start, "Judul baru", spans, off)
        val undo = spansAfterEdit("Judul baru", start, typed, off)
        assertSpans(spans, undo, start, "Undo kembali ke \"Judul\" harus sama dengan sebelum mengetik.")
        val retype = spansAfterEdit(start, "Judul baru", undo, off)
        assertSpans(typed, retype, "Judul baru", "Ketik ulang harus sama dengan hasil sebelumnya.")
        assertSpans(listOf(StyleSpan(0, 10, RichStyle.HEADING)), retype, "Judul baru", "Judul mencakup seluruh baris.")
        assertEquals("Markdown baris judul", "## Judul baru\nparagraf", richToMarkdown("Judul baru\nparagraf", retype))
    }

    @Test
    fun `markdown baris sesudah judul tidak ikut judul atau penanda`() {
        val text = "Judul\nisi biasa\n**bukan tebal**"
        val spans = listOf(StyleSpan(0, 5, RichStyle.HEADING), bold(6, 9))
        val lines = richToMarkdown(text, spans).split('\n')
        assertEquals("Baris 1 jadi judul", "## Judul", lines[0])
        assertEquals("Baris 2 biasa dengan tebal", "**isi** biasa", lines[1])
        assertEquals("Baris 3 tetap teks", "**bukan tebal**", lines[2])
        // Judul dengan baris kosong sesudahnya.
        val withBlank = richToMarkdown("Judul\n\nisi", listOf(StyleSpan(0, 5, RichStyle.HEADING)))
        assertEquals("Judul, baris kosong, lalu paragraf", "## Judul\n\nisi", withBlank)
    }

    @Test
    fun `rentang tebal yang bersambung digabung dan tidak meluas ke kata sekitar`() {
        val text = "satu dua tiga"
        val on = toggleInlineStyle(emptyList(), text, TextRange(0, 8), RichStyle.BOLD)
        val partial = toggleInlineStyle(on, text, TextRange(8, 13), RichStyle.BOLD)
        assertSpans(listOf(bold(0, 13)), partial, text, "Bold 0..8 lalu 8..13 menjadi satu rentang 0..13.")
    }
}
