package id.libratamentum.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncDataTest {
    private fun chapter(
        id: String = "c1",
        body: String = "isi",
        markdown: Boolean = false,
    ) = Chapter(
        id = id,
        bookId = "b1",
        title = "Bab",
        body = body,
        markdown = markdown,
        createdAt = 1L,
        updatedAt = 1L,
    )

    private fun base(schema: Int, chapters: List<Chapter> = emptyList(), tombstones: List<Tombstone> = emptyList()) =
        AppData(
            schema = schema,
            books = listOf(Book(id = "b1", title = "Buku", createdAt = 1L, updatedAt = 1L)),
            chapters = chapters,
            tombstones = tombstones,
        )

    @Test
    fun `migrasi skema 2 ke 3 menaikkan skema dan menjaga tombstone baru`() {
        val now = 1_000_000L
        val data = base(
            schema = 2,
            chapters = listOf(chapter()),
            tombstones = listOf(
                Tombstone("c1", "chapter", now - 1_000L),
                Tombstone("c2", "chapter", now - TOMBSTONE_TTL_MILLIS - 1_000L),
            ),
        )
        val migrated = migrateData(data, now)
        assertEquals(3, migrated.schema)
        assertEquals(listOf("c1"), migrated.tombstones.map { it.id })
        assertEquals("isi", migrated.chapters.single().body)
    }

    @Test
    fun `migrasi skema 1 mengubah markdown menjadi teks dan gaya`() {
        val data = base(schema = 1, chapters = listOf(chapter(body = "**tebal** dan biasa", markdown = true)))
        val migrated = migrateData(data, 1_000L)
        assertEquals(3, migrated.schema)
        assertFalse(migrated.chapters.single().body.contains("**"))
        assertTrue(migrated.chapters.single().spans.isNotEmpty())
        assertTrue(migrated.chapters.single().markdown)
    }

    @Test
    fun `skema 3 tidak diubah`() {
        val data = base(schema = 3, chapters = listOf(chapter(body = "**tetap**")))
        assertEquals(data, migrateData(data, 1_000L))
    }

    @Test
    fun `ekspor tanpa token client id dan penanda terakhir`() {
        val settings = Settings(
            lastDocId = "c1",
            backupDocUri = "content://cadangan",
            sync = SyncSettings(
                provider = "drive",
                webdavPassword = "sandi",
                githubToken = "ghp_x",
                clientId = "client-123",
                clientSecret = "rahasia",
                accessToken = "akses",
                refreshToken = "segar",
                tokenExpiresAt = 123L,
            ),
        )
        val data = base(schema = 3).copy(settings = settings)
        val safe = sanitizeForExport(data)
        assertEquals(CURRENT_SCHEMA, safe.schema)
        assertNull(safe.settings.lastDocId)
        assertEquals("", safe.settings.backupDocUri)
        assertEquals("", safe.settings.sync.webdavPassword)
        assertEquals("", safe.settings.sync.githubToken)
        assertEquals("", safe.settings.sync.clientId)
        assertEquals("", safe.settings.sync.clientSecret)
        assertEquals("", safe.settings.sync.accessToken)
        assertEquals("", safe.settings.sync.refreshToken)
        assertEquals(0L, safe.settings.sync.tokenExpiresAt)
    }
}
