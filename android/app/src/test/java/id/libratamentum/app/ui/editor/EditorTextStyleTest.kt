package id.libratamentum.app.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

class EditorTextStyleTest {
    @Test
    fun `gaya editor tidak memangkas ruang bawah baris terakhir`() {
        val style = editorTextStyle(FontFamily.Serif, 19f, 33.25f, Color.Black)
        val lineHeightStyle = style.lineHeightStyle
        assertNotNull(lineHeightStyle)
        assertEquals(LineHeightStyle.Trim.None, lineHeightStyle!!.trim)
        assertEquals(LineHeightStyle.Alignment.Proportional, lineHeightStyle.alignment)
        assertFalse(style.platformStyle?.includeFontPadding ?: true)
        assertEquals(19f.sp, style.fontSize)
        assertEquals(33.25f.sp, style.lineHeight)
    }

    @Test
    fun `judul memakai ukuran dan tebal yang diminta`() {
        val style = editorTextStyle(FontFamily.Serif, 25f, 32f, Color.Black, FontWeight.SemiBold)
        assertEquals(FontWeight.SemiBold, style.fontWeight)
        assertEquals(25f.sp, style.fontSize)
        assertEquals(32f.sp, style.lineHeight)
        assertEquals(LineHeightStyle.Trim.None, style.lineHeightStyle?.trim)
    }
}
