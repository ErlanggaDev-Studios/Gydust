package id.libratamentum.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionVisibilityTest {
    @Test
    fun posisiBelumDiketahuiSelaluMenampilkanItem() {
        assertEquals(1f, entranceAlpha(canReveal = false, motion = true, progress = 0f, exitAlpha = 0f))
    }

    @Test
    fun animasiMatiSelaluMenampilkanItem() {
        assertEquals(1f, entranceAlpha(canReveal = true, motion = false, progress = 0f, exitAlpha = 0f))
    }

    @Test
    fun itemTerlihatMengikutiProgresDanPudar() {
        assertEquals(1f, entranceAlpha(canReveal = true, motion = true, progress = 1f, exitAlpha = 1f))
        assertEquals(0.5f, entranceAlpha(canReveal = true, motion = true, progress = 0.5f, exitAlpha = 1f))
        assertEquals(0.25f, entranceAlpha(canReveal = true, motion = true, progress = 1f, exitAlpha = 0.25f))
    }

    @Test
    fun itemMasihTerlihatTidakPernahPudarNol() {
        assertEquals(1f, revealExitAlpha(topPx = 0f, heightPx = 80f))
        assertTrue(revealExitAlpha(topPx = -39f, heightPx = 80f) > 0f)
        assertTrue(revealExitAlpha(topPx = -79f, heightPx = 80f) > 0f)
        assertEquals(0f, revealExitAlpha(topPx = -80f, heightPx = 80f))
    }

    @Test
    fun viewportKosongTidakDianggapMelihatItem() {
        assertFalse(isRevealVisible(topPx = 0f, bottomPx = 80f, viewportHeightPx = 0f))
        assertTrue(isRevealVisible(topPx = 0f, bottomPx = 80f, viewportHeightPx = 800f))
        assertTrue(isRevealVisible(topPx = 760f, bottomPx = 840f, viewportHeightPx = 800f))
        assertFalse(isRevealVisible(topPx = 800f, bottomPx = 880f, viewportHeightPx = 800f))
    }

    @Test
    fun durasiDanKurvaSamaDenganWeb() {
        assertTrue(LIBRATAMENTUM_ENTER_MIN_MILLIS == 450)
        assertTrue(LIBRATAMENTUM_ENTER_MAX_MILLIS == 600)
        assertTrue(LIBRATAMENTUM_ENTER_MILLIS in 450..600)
        assertTrue(LIBRATAMENTUM_EXIT_MILLIS in 180..220)
        assertEquals(LibratamentumEntranceEase, LibratamentumEaseSoft)
    }

    @Test
    fun daftarPendekTetapTerlihatSemua() {
        val heights = listOf(0f, 80f, 160f, 240f)
        heights.forEach { top ->
            assertTrue(isRevealVisible(top, top + 80f, viewportHeightPx = 800f))
            assertEquals(1f, entranceAlpha(true, true, progress = 1f, exitAlpha = 1f))
        }
    }
}
