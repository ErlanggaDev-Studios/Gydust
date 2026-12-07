package id.tinta.app.ui.editor

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import id.tinta.app.ui.theme.Kertas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownEditingTest {

    private fun field(text: String, start: Int, end: Int = start) =
        TextFieldValue(text, TextRange(start, end))

    private fun transformed(source: String) =
        markdownTransformed(parseMarkdown(source), Kertas, 19f)

    // --- transformasi tampilan -------------------------------------------------

    @Test
    fun `penanda bold disembunyikan dan teks tampil tebal`() {
        val result = transformed("**tebal**")
        assertEquals("tebal", result.text.text)
        assertEquals(1, result.text.spanStyles.size)
        assertEquals(0, result.text.spanStyles[0].start)
        assertEquals(5, result.text.spanStyles[0].end)
    }

    @Test
    fun `miring dan kode memakai gaya masing-masing`() {
        val result = transformed("*miring* dan `kode`")
        assertEquals("miring dan kode", result.text.text)
        assertEquals(2, result.text.spanStyles.size)
        assertEquals(FontStyle.Italic, result.text.spanStyles[0].item.fontStyle)
        assertEquals(FontFamily.Monospace, result.text.spanStyles[1].item.fontFamily)
    }

    @Test
    fun `prefix heading disembunyikan`() {
        val result = transformed("## Judul")
        assertEquals("Judul", result.text.text)
        assertEquals(0, result.text.spanStyles[0].start)
        assertEquals(5, result.text.spanStyles[0].end)
        assertEquals(3, result.offsetMapping.transformedToOriginal(0))
        assertEquals(0, result.offsetMapping.originalToTransformed(3))
    }

    @Test
    fun `butir diganti bullet tanpa menggeser posisi`() {
        val result = transformed("- satu")
        assertEquals("• satu", result.text.text)
        for (i in 0.."- satu".length) {
            assertEquals(i, result.offsetMapping.originalToTransformed(i))
            assertEquals(i, result.offsetMapping.transformedToOriginal(i))
        }
    }

    @Test
    fun `prefix kutipan disembunyikan`() {
        val result = transformed("> satu")
        assertEquals("satu", result.text.text)
        assertEquals(2, result.offsetMapping.transformedToOriginal(0))
    }

    @Test
    fun `bold kosong tetap bisa menerima ketikan`() {
        val result = transformed("****")
        assertEquals("", result.text.text)
        assertEquals(0, result.offsetMapping.originalToTransformed(2))
        assertEquals(4, result.offsetMapping.transformedToOriginal(0))
        assertTrue(parseMarkdown("****").isInlineActive(TextRange(2), InlineFormat.BOLD))
    }

    @Test
    fun `pemetaan offset konsisten dan monoton`() {
        val corpus = listOf(
            "",
            "a",
            "**a**",
            "a**b**c",
            "***x***",
            "`k` **b**",
            "**",
            "** **",
            "## x\n\n- y\n> z",
            "1. satu\n2. dua",
            "*miring**tebal**",
        )
        for (source in corpus) {
            val result = transformed(source)
            val display = result.text.text
            assertEquals(source.length, result.offsetMapping.transformedToOriginal(display.length))
            assertEquals(display.length, result.offsetMapping.originalToTransformed(source.length))

            var previousDisplay = -1
            for (i in 0..source.length) {
                val mapped = result.offsetMapping.originalToTransformed(i)
                assertTrue("o2d turun pada $source @$i", mapped >= previousDisplay)
                previousDisplay = mapped
            }
            var previousOriginal = -1
            for (i in 0..display.length) {
                val mapped = result.offsetMapping.transformedToOriginal(i)
                assertTrue("d2o turun pada $source @$i", mapped >= previousOriginal)
                previousOriginal = mapped
            }
        }
    }

    // --- status chip -----------------------------------------------------------

    @Test
    fun `status aktif hanya di dalam rentang`() {
        val doc = parseMarkdown("**a**")
        assertTrue(doc.isInlineActive(TextRange(2), InlineFormat.BOLD))
        assertTrue(doc.isInlineActive(TextRange(3), InlineFormat.BOLD))
        assertFalse(doc.isInlineActive(TextRange(0), InlineFormat.BOLD))
        assertFalse(doc.isInlineActive(TextRange(5), InlineFormat.BOLD))
        assertFalse(doc.isInlineActive(TextRange(3), InlineFormat.ITALIC))
    }

    @Test
    fun `status blok mengikuti baris kursor`() {
        val doc = parseMarkdown("# a\n- b")
        assertEquals(BlockKind.H1, doc.blockAt(TextRange(2)))
        assertEquals(BlockKind.BULLET, doc.blockAt(TextRange(5)))
    }

    // --- toggle inline ---------------------------------------------------------

    @Test
    fun `toggle di dalam teks melepas penanda`() {
        val result = toggleInline(field("**tebal**", 4), InlineFormat.BOLD)
        assertEquals("tebal", result.text)
        assertEquals(TextRange(2), result.selection)
    }

    @Test
    fun `toggle di tepi pembuka memindahkan kursor ke dalam rentang`() {
        val result = toggleInline(field("a**b**", 1), InlineFormat.BOLD)
        assertEquals("a**b**", result.text)
        assertEquals(TextRange(3), result.selection)
    }

    @Test
    fun `toggle di tepi penutup memindahkan kursor ke dalam rentang`() {
        val result = toggleInline(field("**b** a", 5), InlineFormat.BOLD)
        assertEquals("**b** a", result.text)
        assertEquals(TextRange(3), result.selection)
    }

    @Test
    fun `toggle membungkus seleksi`() {
        val result = toggleInline(field("halo", 0, 4), InlineFormat.BOLD)
        assertEquals("**halo**", result.text)
        assertEquals(TextRange(2, 6), result.selection)
    }

    @Test
    fun `toggle pada kursor kosong menyisipkan sepasang penanda`() {
        val result = toggleInline(field("", 0), InlineFormat.BOLD)
        assertEquals("****", result.text)
        assertEquals(TextRange(2), result.selection)

        val typed = result.copy(
            text = result.text.replaceRange(2, 2, "x"),
            selection = TextRange(3),
        )
        assertEquals("**x**", typed.text)
        assertTrue(parseMarkdown(typed.text).isInlineActive(typed.selection, InlineFormat.BOLD))
    }

    @Test
    fun `toggle melepas semua rentang yang tersentuh seleksi`() {
        val result = toggleInline(field("**a** x **b**", 0, 13), InlineFormat.BOLD)
        assertEquals("a x b", result.text)
        assertEquals(TextRange(0, 5), result.selection)
    }

    @Test
    fun `toggle tepat di depan penanda tidak membuat penanda bersarang`() {
        val result = toggleInline(field("**a**", 0), InlineFormat.BOLD)
        assertEquals("**a**", result.text)
        assertEquals(TextRange(2), result.selection)
        assertFalse(result.text.contains("****"))
    }

    // --- toggle blok -----------------------------------------------------------

    @Test
    fun `heading bisa dinyalakan dan dimatikan`() {
        val on = toggleBlock(field("Judul", 2), BlockKind.H2)
        assertEquals("## Judul", on.text)
        assertEquals(TextRange(5), on.selection)

        val off = toggleBlock(on, BlockKind.H2)
        assertEquals("Judul", off.text)
        assertEquals(TextRange(2), off.selection)
    }

    @Test
    fun `gaya blok saling menggantikan`() {
        val quoted = toggleBlock(field("- satu", 2), BlockKind.QUOTE)
        assertEquals("> satu", quoted.text)
        assertEquals(TextRange(2), quoted.selection)
    }

    @Test
    fun `toggle blok tidak mengubah baris lain`() {
        val result = toggleBlock(field("satu\ndua", 1), BlockKind.H2)
        assertEquals("## satu\ndua", result.text)
    }

    @Test
    fun `perubahan teks membuang komposisi IME`() {
        val off = toggleInline(
            TextFieldValue("**tebal**", TextRange(4), TextRange(2, 4)),
            InlineFormat.BOLD,
        )
        assertEquals("tebal", off.text)
        assertNull(off.composition)

        val wrapped = toggleInline(
            TextFieldValue("halo", TextRange(0, 4), TextRange(0, 4)),
            InlineFormat.BOLD,
        )
        assertEquals("**halo**", wrapped.text)
        assertNull(wrapped.composition)

        val heading = toggleBlock(
            TextFieldValue("Judul", TextRange(0), TextRange(0, 5)),
            BlockKind.H2,
        )
        assertEquals("## Judul", heading.text)
        assertNull(heading.composition)
    }

    @Test
    fun `fuzz parse dan toggle selalu menghasilkan nilai dalam batas`() {
        val random = java.util.Random(7)
        val tokens = listOf("**", "*", "`", "\\", "a", "kata", " ", "\n", "# ", "## ", "- ", "> ", "1. ", "---")
        repeat(500) {
            val source = buildString {
                repeat(random.nextInt(24)) { append(tokens[random.nextInt(tokens.size)]) }
            }
            val a = random.nextInt(source.length + 1)
            val b = random.nextInt(source.length + 1)
            val value = TextFieldValue(source, TextRange(a, b))
            val doc = parseMarkdown(source)

            doc.spans.forEach { span ->
                assertTrue(span.openStart in 0..span.openEnd)
                assertTrue(span.contentStart <= span.contentEnd)
                assertTrue(span.closeEnd <= source.length)
            }
            doc.blocks.forEach { block ->
                assertTrue(block.lineStart <= block.lineEnd)
                assertTrue(block.prefixEnd in block.lineStart..block.lineEnd)
            }

            for (format in InlineFormat.entries) {
                val out = toggleInline(value, format, doc)
                assertTrue(out.selection.start in 0..out.text.length)
                assertTrue(out.selection.end in 0..out.text.length)
            }
            for (kind in listOf(BlockKind.H2, BlockKind.BULLET, BlockKind.QUOTE, BlockKind.ORDERED)) {
                val out = toggleBlock(value, kind, doc)
                assertTrue(out.selection.start in 0..out.text.length)
                assertTrue(out.selection.end in 0..out.text.length)
            }

            val transformed = markdownTransformed(doc, Kertas, 19f)
            val displayLength = transformed.text.length
            for (i in 0..source.length) {
                assertTrue(transformed.offsetMapping.originalToTransformed(i) in 0..displayLength)
            }
            for (i in 0..displayLength) {
                assertTrue(transformed.offsetMapping.transformedToOriginal(i) in 0..source.length)
            }
        }
    }

    @Test
    fun `format berbeda tidak saling melepas`() {
        val result = toggleInline(field("*miring*", 4), InlineFormat.BOLD)
        assertNotEquals("miring", result.text)
        assertTrue(parseMarkdown(result.text).spans.any { it.format == InlineFormat.ITALIC })
    }
}
