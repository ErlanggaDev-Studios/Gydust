package id.libratamentum.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TextTest {

    @Test
    fun `jumlah kata sama dengan aturan spasi lama`() {
        assertEquals(0, Text.wordCount(""))
        assertEquals(0, Text.wordCount("   \n\t  "))
        assertEquals(3, Text.wordCount("satu dua\ttiga"))
        assertEquals(4, Text.wordCount("  satu   dua\n\ntiga\r\nempat  "))
        assertEquals(1, Text.wordCount("satu"))
    }

    @Test
    fun `spasi bukan ASCII bukan pemisah kata seperti Regex spasi bawaan`() {
        // Regex "\\s+" di JVM hanya memecah spasi ASCII; perilaku itu dipertahankan.
        assertEquals(1, Text.wordCount("a\u00A0b"))
        assertEquals(2, Text.wordCount("a b\u00A0c"))
    }

    @Test
    fun `naskah panjang dihitung tanpa mengubah hasil`() {
        val text = buildString {
            repeat(2000) { index ->
                append("kata")
                append(index)
                append(' ')
                if (index % 20 == 0) append("\n\n")
            }
        }
        assertEquals(2000, Text.wordCount(text))
    }
}
