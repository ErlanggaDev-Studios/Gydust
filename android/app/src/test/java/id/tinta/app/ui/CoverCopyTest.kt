package id.tinta.app.ui

import id.tinta.app.ui.components.coverMenuLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class CoverCopyTest {
    @Test
    fun bukuTanpaSampulMemakaiPasang() {
        assertEquals("Pasang gambar sampul…", coverMenuLabel(hasCover = false))
    }

    @Test
    fun bukuDenganSampulMemakaiGanti() {
        assertEquals("Ganti gambar sampul…", coverMenuLabel(hasCover = true))
    }
}
