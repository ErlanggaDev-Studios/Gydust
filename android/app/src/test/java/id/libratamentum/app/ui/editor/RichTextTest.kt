package id.libratamentum.app.ui.editor

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import id.libratamentum.app.data.RichStyle
import id.libratamentum.app.data.StyleSpan
import id.libratamentum.app.export.richToMarkdown
import id.libratamentum.app.ui.theme.Kertas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RichTextTest {

    private fun field(text: String, start: Int, end: Int = start) =
        TextFieldValue(text, TextRange(start, end))

    private fun bold(start: Int, end: Int) = StyleSpan(start, end, RichStyle.BOLD)

    private fun typeWith(style: Set<RichStyle>, vararg steps: String): List<StyleSpan> {
        var spans = emptyList<StyleSpan>()
        var previous = ""
        for (step in steps) {
            spans = spansAfterEdit(previous, step, spans, style)
            previous = step
        }
        return spans
    }

    // --- mengetik dengan gaya menyala -------------------------------------------

    @Test
    fun `huruf yang diketik saat bold menyala menjadi tebal permanen`() {
        val spans = typeWith(setOf(RichStyle.BOLD), "t", "te", "tebal")
        assertEquals(listOf(bold(0, 5)), spans)
    }

    @Test
    fun `melepas tombol bold tidak menghapus tebal yang sudah ada`() {
        val spans = typeWith(setOf(RichStyle.BOLD), "t", "tebal")
        val after = spansAfterEdit("tebal", "tebal biasa", spans, emptySet())
        assertEquals(listOf(bold(0, 5)), after)
    }

    @Test
    fun `mengetik di tengah kata tebal melanjutkan tebal`() {
        val after = spansAfterEdit("tebal", "tebaxl", listOf(bold(0, 5)), setOf(RichStyle.BOLD))
        assertEquals(listOf(bold(0, 6)), after)
    }

    @Test
    fun `mengetik di ujung kata tebal tanpa bold tetap biasa`() {
        val after = spansAfterEdit("tebal", "tebal ", listOf(bold(0, 5)), emptySet())
        assertEquals(listOf(bold(0, 5)), after)
    }

    @Test
    fun `mengetik di awal kata tebal tidak menebalkan huruf baru`() {
        val after = spansAfterEdit("tebal", " tebal", listOf(bold(0, 5)), emptySet())
        assertEquals(listOf(bold(1, 6)), after)
    }

    @Test
    fun `menghapus teks menyempitkan rentang`() {
        val after = spansAfterEdit("tebal", "teb", listOf(bold(0, 5)), emptySet())
        assertEquals(listOf(bold(0, 3)), after)
    }

    @Test
    fun `menghapus seluruh teks tebal membuang rentangnya`() {
        val after = spansAfterEdit("tebal", "", listOf(bold(0, 5)), emptySet())
        assertTrue(after.isEmpty())
    }

    // --- tombol format ---------------------------------------------------------

    @Test
    fun `toggle bold membungkus seleksi tanpa penanda`() {
        val spans = toggleInlineStyle(emptyList(), "halo", TextRange(0, 4), RichStyle.BOLD)
        assertEquals(listOf(bold(0, 4)), spans)
    }

    @Test
    fun `toggle bold melepas hanya rentang yang dipilih`() {
        val spans = toggleInlineStyle(listOf(bold(0, 4)), "halo dunia", TextRange(1, 3), RichStyle.BOLD)
        assertEquals(2, spans.size)
        assertEquals(bold(0, 1), spans[0])
        assertEquals(bold(3, 4), spans[1])
    }

    @Test
    fun `tebal dan miring bisa menumpuk`() {
        val bolded = toggleInlineStyle(emptyList(), "halo", TextRange(0, 4), RichStyle.BOLD)
        val both = toggleInlineStyle(bolded, "halo", TextRange(0, 4), RichStyle.ITALIC)
        assertEquals(
            setOf(RichStyle.BOLD, RichStyle.ITALIC),
            both.map { it.style }.toSet(),
        )
    }

    @Test
    fun `gaya baris hanya berlaku pada baris kursor`() {
        val spans = toggleLineStyle(emptyList(), "satu\ndua", TextRange(1), RichStyle.HEADING)
        assertEquals(listOf(StyleSpan(0, 4, RichStyle.HEADING)), spans)
    }

    @Test
    fun `gaya baris saling menggantikan`() {
        val heading = toggleLineStyle(emptyList(), "satu", TextRange(0), RichStyle.HEADING)
        val bullet = toggleLineStyle(heading, "satu", TextRange(0), RichStyle.BULLET)
        assertEquals(listOf(StyleSpan(0, 4, RichStyle.BULLET)), bullet)
    }

    @Test
    fun `menekan enter di akhir judul tidak membuat baris baru berjudul`() {
        val spans = listOf(StyleSpan(0, 5, RichStyle.HEADING))
        val after = spansAfterEdit("Judul", "Judul\n", spans, emptySet())
        assertEquals(listOf(StyleSpan(0, 5, RichStyle.HEADING)), after)
    }

    @Test
    fun `mengetik di baris judul tetap berjudul`() {
        val spans = listOf(StyleSpan(0, 5, RichStyle.HEADING))
        val after = spansAfterEdit("Judul", "Judul baru", spans, emptySet())
        assertEquals(listOf(StyleSpan(0, 10, RichStyle.HEADING)), after)
    }

    @Test
    fun `judul kosong tetap bisa diketik`() {
        val spans = toggleLineStyle(emptyList(), "", TextRange(0), RichStyle.HEADING)
        assertEquals(listOf(StyleSpan(0, 0, RichStyle.HEADING)), spans)
        val after = spansAfterEdit("", "Judul", spans, emptySet())
        assertEquals(listOf(StyleSpan(0, 5, RichStyle.HEADING)), after)
    }

    // --- status chip -----------------------------------------------------------

    @Test
    fun `chip menyala di dalam rentang saja`() {
        val spans = listOf(bold(2, 5))
        assertTrue(RichStyle.BOLD in inlineStylesAt(spans, TextRange(3)))
        assertTrue(RichStyle.BOLD in inlineStylesAt(spans, TextRange(5)))
        assertFalse(RichStyle.BOLD in inlineStylesAt(spans, TextRange(1)))
        assertFalse(RichStyle.ITALIC in inlineStylesAt(spans, TextRange(3)))
    }

    @Test
    fun `gaya baris mengikuti baris kursor`() {
        val spans = listOf(StyleSpan(0, 5, RichStyle.HEADING))
        assertEquals(RichStyle.HEADING, activeLineStyle(spans, "Judul\nbiasa", TextRange(2)))
        assertEquals(null, activeLineStyle(spans, "Judul\nbiasa", TextRange(8)))
    }

    // --- ganti semua -----------------------------------------------------------

    @Test
    fun `ganti semua yang memanjang tetap menempel pada kata yang sama`() {
        val old = "halo dunia"
        val new = "halo dunia baru"
        val edits = listOf(ReplaceEdit(5, 10, 5, 10))
        assertEquals(
            listOf(bold(5, 10)),
            spansAfterReplace(old, new, listOf(bold(5, 10)), edits),
        )
    }

    @Test
    fun `ganti semua yang memendek memotong rentang`() {
        val old = "halo dunia indah"
        val new = "halo bumi indah"
        val edits = listOf(ReplaceEdit(5, 10, 5, 9))
        assertEquals(
            listOf(bold(5, 9)),
            spansAfterReplace(old, new, listOf(bold(5, 10)), edits),
        )
    }

    @Test
    fun `ganti semua menggeser kata setelahnya`() {
        val old = "satu dua tiga"
        val new = "satu duaa tiga"
        val edits = listOf(ReplaceEdit(5, 8, 5, 9))
        assertEquals(
            listOf(bold(10, 14)),
            spansAfterReplace(old, new, listOf(bold(9, 13)), edits),
        )
    }

    @Test
    fun `ganti semua menjaga judul pada barisnya`() {
        val old = "Judul\nisi lama"
        val new = "Judul panjang\nisi baru"
        val edits = listOf(ReplaceEdit(0, 5, 0, 13), ReplaceEdit(7, 14, 14, 22))
        val heading = StyleSpan(0, 5, RichStyle.HEADING)
        assertEquals(
            listOf(StyleSpan(0, 13, RichStyle.HEADING)),
            spansAfterReplace(old, new, listOf(heading), edits),
        )
    }

    // --- pratinjau dan penyimpanan --------------------------------------------

    @Test
    fun `pratinjau menyembunyikan butir dan memakai indeks teks murni`() {
        val result = richTransformed("satu\ndua", listOf(StyleSpan(5, 8, RichStyle.BULLET)), Kertas, 19f)
        assertEquals("satu\n• dua", result.text.text)
        for (i in 0.."satu\ndua".length) {
            assertEquals(i, result.offsetMapping.transformedToOriginal(result.offsetMapping.originalToTransformed(i)))
        }
    }

    @Test
    fun `pratinjau tebal tidak menggeser indeks`() {
        val body = "halo dunia"
        val result = richTransformed(body, listOf(bold(0, 4)), Kertas, 19f)
        assertEquals(body, result.text.text)
        assertEquals(1, result.text.spanStyles.size)
        assertEquals(0, result.text.spanStyles[0].start)
        assertEquals(4, result.text.spanStyles[0].end)
    }

    @Test
    fun `pratinjau judul memakai gaya judul`() {
        val result = richTransformed("Judul", listOf(StyleSpan(0, 5, RichStyle.HEADING)), Kertas, 19f)
        assertEquals(1, result.text.spanStyles.size)
        assertEquals(0, result.text.spanStyles[0].start)
        assertEquals(5, result.text.spanStyles[0].end)
    }

    @Test
    fun `mengetik miring di baris judul tidak membelah bentuk huruf`() {
        // Kursor di tengah baris berjudul tidak boleh membuat huruf setelahnya
        // memakai bentuk huruf lain (miring). Gaya miring yang menyala berlaku
        // untuk seluruh baris, jadi bentuk hurufnya tetap satu.
        val heading = StyleSpan(0, 6, RichStyle.HEADING)
        val after = spansAfterEdit("Judul ", "Judul miring", listOf(heading), setOf(RichStyle.ITALIC))
        val debug = "after=$after"
        assertTrue(debug, after.contains(StyleSpan(0, 12, RichStyle.HEADING)))
        assertTrue(debug, after.contains(StyleSpan(0, 12, RichStyle.ITALIC)))
        val result = richTransformed("Judul miring", after, Kertas, 19f)
        assertEquals("Judul miring", result.text.text)
        val styles = result.text.spanStyles
        assertTrue("$debug styles=${styles.map { "${it.start}-${it.end}" }}", styles.map { it.start to it.end }.distinct().size == 1)
        assertEquals(0, styles.first().start)
        assertEquals(12, styles.last().end)
        assertEquals(
            androidx.compose.ui.text.font.FontStyle.Italic,
            styles.first().item.fontStyle,
        )
        assertTrue(styles.all { it.item.fontSynthesis == androidx.compose.ui.text.font.FontSynthesis.None })
    }

    @Test
    fun `mengetik tebal di baris judul tidak membelah bentuk huruf`() {
        val heading = StyleSpan(0, 6, RichStyle.HEADING)
        val after = spansAfterEdit("Judul ", "Judul tebal", listOf(heading), setOf(RichStyle.BOLD))
        val debug = "after=$after"
        assertTrue(debug, after.contains(StyleSpan(0, 11, RichStyle.BOLD)))
        val styles = richTransformed("Judul tebal", after, Kertas, 19f).text.spanStyles
        assertTrue("$debug styles=${styles.map { "${it.start}-${it.end}" }}", styles.map { it.start to it.end }.distinct().size == 1)
        assertEquals(
            androidx.compose.ui.text.font.FontWeight.Bold,
            styles.first().item.fontWeight,
        )
        assertTrue(styles.all { it.item.fontSynthesis == androidx.compose.ui.text.font.FontSynthesis.None })
    }

    @Test
    fun `ekspor mengubah rentang menjadi markdown`() {
        val body = "Judul\n\nhalo tebal"
        val spans = listOf(
            StyleSpan(0, 5, RichStyle.HEADING),
            bold(12, 17),
        )
        assertEquals("## Judul\n\nhalo **tebal**", richToMarkdown(body, spans))
    }

    @Test
    fun `naskah Markdown lama dimigrasikan tanpa penanda`() {
        val (text, spans) = markdownToRich("# Judul\n\nhalo **tebal** dan *miring*\n\n- satu")
        assertEquals("Judul\n\nhalo tebal dan miring\n\nsatu", text)
        assertFalse(text.contains("**"))
        assertEquals(StyleSpan(0, 5, RichStyle.HEADING), spans.first { it.style == RichStyle.HEADING })
        assertEquals(RichStyle.BOLD, spans.first { it.style == RichStyle.BOLD }.style)
        assertEquals("tebal", text.substring(
            spans.first { it.style == RichStyle.BOLD }.start,
            spans.first { it.style == RichStyle.BOLD }.end,
        ))
        assertEquals(RichStyle.BULLET, spans.first { it.style == RichStyle.BULLET }.style)
    }

    @Test
    fun `rentang selalu di dalam batas setelah perubahan acak`() {
        val random = java.util.Random(11)
        val tokens = listOf("a", "b", "kata", " ", "\n")
        repeat(400) {
            val old = buildString {
                repeat(random.nextInt(20)) { append(tokens[random.nextInt(tokens.size)]) }
            }
            val cut = if (old.isEmpty()) 0 else random.nextInt(old.length + 1)
            val tail = if (cut >= old.length) "" else old.substring(cut)
            val insert = buildString {
                repeat(random.nextInt(6)) { append(tokens[random.nextInt(tokens.size)]) }
            }
            val new = old.substring(0, cut) + insert + tail
            val spans = listOfNotNull(
                StyleSpan(random.nextInt(old.length + 1), old.length, RichStyle.HEADING),
                if (old.isEmpty()) null else StyleSpan(cut.coerceAtMost(old.length - 1), old.length, RichStyle.BOLD),
            )
            val after = spansAfterEdit(old, new, spans, setOf(RichStyle.BOLD))
            for (span in after) {
                assertTrue(span.start in 0..new.length)
                assertTrue(span.end in span.start..new.length)
            }
            val preview = richTransformed(new, after, Kertas, 19f)
            val shown = preview.text.length
            for (i in 0..new.length) {
                assertTrue(preview.offsetMapping.originalToTransformed(i) in 0..shown)
            }
            for (i in 0..shown) {
                assertTrue(preview.offsetMapping.transformedToOriginal(i) in 0..new.length)
            }
        }
    }

    @Test
    fun `gaya baris kursor ditemukan di baris terakhir naskah panjang`() {
        val lines = (0 until 3000).map { "baris $it" }
        val body = lines.joinToString("\n")
        val lastStart = body.length - lines.last().length
        val spans = listOf(StyleSpan(lastStart, body.length, RichStyle.HEADING))
        assertEquals(RichStyle.HEADING, activeLineStyle(spans, body, TextRange(body.length)))
        assertEquals(null, activeLineStyle(spans, body, TextRange(lastStart - 1)))
        // Kursor di baris baru setelah baris berjudul tidak ikut bergaya.
        val withNewline = "$body\n"
        val heading = listOf(StyleSpan(lastStart, body.length, RichStyle.HEADING))
        assertEquals(
            null,
            activeLineStyle(heading, withNewline, TextRange(withNewline.length)),
        )
    }

    @Test
    fun `ketik di akhir naskah panjang tidak mengubah gaya baris lain`() {
        val body = (0 until 2000).joinToString("\n") { "kalimat $it" }
        val lastStart = body.length - "kalimat 1999".length
        val spans = listOf(
            StyleSpan(0, "kalimat 0".length, RichStyle.HEADING),
            bold(lastStart, body.length),
        )
        val next = "$body!"
        val after = spansAfterEdit(body, next, spans, emptySet())
        // Tanda "!" yang diketik tanpa gaya bold tidak ikut tebal; rentang lama tetap.
        assertEquals(
            listOf(
                StyleSpan(0, "kalimat 0".length, RichStyle.HEADING),
                bold(lastStart, body.length),
            ),
            after.sortedWith(compareBy({ it.start }, { it.style.ordinal })),
        )
        assertEquals(next, body + "!")
    }

    @Test
    fun `tanpa gaya inline dan rentang, ketikan cepat tidak membuat rentang`() {
        assertTrue(spansAfterEdit("a", "ab", emptyList(), emptySet()).isEmpty())
        assertTrue(spansAfterEdit("a", "ab", emptyList(), setOf(RichStyle.HEADING)).isEmpty())
    }

    @Test
    fun `pratinjau beberapa gaya baris memakai gayanya masing-masing`() {
        val body = "Judul\nisi\nkutip"
        val spans = listOf(
            StyleSpan(0, 5, RichStyle.HEADING),
            StyleSpan(10, 15, RichStyle.QUOTE),
        )
        val result = richTransformed(body, spans, Kertas, 19f)
        assertEquals("Judul\nisi\n│ kutip", result.text.text)
        val starts = result.text.spanStyles.map { it.start to it.end }
        assertTrue("gaya=$starts", starts.contains(0 to 5))
        assertTrue("gaya=$starts", starts.any { it.first == 12 && it.second == 17 })
        assertFalse("gaya=$starts", starts.any { it.first == 6 && it.second == 9 })
    }

    @Test
    fun `fungsi toggle selalu menghasilkan rentang sah`() {
        val random = java.util.Random(5)
        val tokens = listOf("a", "b", " ", "\n")
        repeat(300) {
            val text = buildString {
                repeat(random.nextInt(18)) { append(tokens[random.nextInt(tokens.size)]) }
            }
            val field = field(text, random.nextInt(text.length + 1), random.nextInt(text.length + 1))
            for (style in RichStyle.entries) {
                val inline = toggleInlineStyle(emptyList(), field.text, field.selection, style)
                val line = toggleLineStyle(emptyList(), field.text, field.selection, style)
                for (span in inline + line) {
                    assertTrue(span.start in 0..field.text.length)
                    assertTrue(span.end in span.start..field.text.length)
                }
                spinner(field, inline, line)
            }
        }
    }

    private fun spinner(field: TextFieldValue, inline: List<StyleSpan>, line: List<StyleSpan>) {
        val preview = richTransformed(field.text, inline + line, Kertas, 19f)
        assertEquals(field.text.length, preview.offsetMapping.transformedToOriginal(preview.text.length))
    }
}
