package id.gydust.app.sync

import id.gydust.app.data.AppData
import id.gydust.app.data.Book
import id.gydust.app.data.Chapter
import id.gydust.app.data.DayStat
import id.gydust.app.data.Settings
import id.gydust.app.data.Snapshot
import id.gydust.app.data.Volume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeTest {
    private fun book(
        id: String = "b1",
        updatedAt: Long = 10L,
        volumes: List<Volume> = emptyList(),
        deletedAt: Long? = null,
    ) = Book(id = id, title = "Buku $id", volumes = volumes, createdAt = 1L, updatedAt = updatedAt, deletedAt = deletedAt)

    private fun chapter(
        id: String,
        body: String = "",
        bookId: String = "b1",
        volumeId: String? = null,
        updatedAt: Long = 10L,
        deletedAt: Long? = null,
    ) = Chapter(
        id = id,
        bookId = bookId,
        volumeId = volumeId,
        title = "Bab $id",
        body = body,
        createdAt = 1L,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
    )

    @Test
    fun `remote chapter with newer stamp wins`() {
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "lama", updatedAt = 10)))
        val remote = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "baru", updatedAt = 20)))
        val merged = Merge.merge(local, remote)
        assertEquals("baru", merged.chapters.single().body)
    }

    @Test
    fun `local chapter with newer stamp is kept`() {
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "lokal", updatedAt = 30)))
        val remote = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "lama", updatedAt = 20)))
        val merged = Merge.merge(local, remote)
        assertEquals("lokal", merged.chapters.single().body)
    }

    @Test
    fun `equal stamps keep local data`() {
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "lokal", updatedAt = 20)))
        val remote = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "remote", updatedAt = 20)))
        assertEquals("lokal", Merge.merge(local, remote).chapters.single().body)
    }

    @Test
    fun `chapters from both sides are kept`() {
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1")))
        val remote = AppData(books = listOf(book()), chapters = listOf(chapter("c2")))
        val merged = Merge.merge(local, remote)
        assertEquals(listOf("c1", "c2"), merged.chapters.map { it.id })
    }

    @Test
    fun `newer tombstone hides chapter`() {
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", updatedAt = 10)))
        val remote = AppData(
            books = listOf(book()),
            chapters = listOf(chapter("c1", updatedAt = 20, deletedAt = 20)),
        )
        val merged = Merge.merge(local, remote)
        assertEquals(20L, merged.chapters.single().deletedAt)
    }

    @Test
    fun `older tombstone does not hide newer edit`() {
        val local = AppData(
            books = listOf(book()),
            chapters = listOf(chapter("c1", updatedAt = 30)),
        )
        val remote = AppData(
            books = listOf(book()),
            chapters = listOf(chapter("c1", updatedAt = 20, deletedAt = 20)),
        )
        assertNull(Merge.merge(local, remote).chapters.single().deletedAt)
    }

    @Test
    fun `volumes from both sides are united`() {
        val local = AppData(
            books = listOf(book(updatedAt = 30, volumes = listOf(Volume("v1", "Satu")))),
        )
        val remote = AppData(
            books = listOf(book(updatedAt = 20, volumes = listOf(Volume("v2", "Dua")))),
        )
        val merged = Merge.merge(local, remote)
        assertEquals(listOf("v1", "v2"), merged.books.single().volumes.map { it.id })
        assertEquals("Buku b1", merged.books.single().title)
    }

    @Test
    fun `chapter pointing to a missing volume is detached`() {
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", volumeId = "v9")))
        assertNull(Merge.merge(local, AppData()).chapters.single().volumeId)
    }

    @Test
    fun `chapter without its book is dropped`() {
        val local = AppData(books = emptyList(), chapters = listOf(chapter("c1", bookId = "ghost")))
        assertTrue(Merge.merge(local, AppData()).chapters.isEmpty())
    }

    @Test
    fun `daily words take the larger value`() {
        val local = AppData(daily = listOf(DayStat("2026-01-01", 100), DayStat("2026-01-02", 50)))
        val remote = AppData(daily = listOf(DayStat("2026-01-01", 80), DayStat("2026-01-03", 20)))
        val merged = Merge.merge(local, remote)
        assertEquals(
            listOf("2026-01-01" to 100, "2026-01-02" to 50, "2026-01-03" to 20),
            merged.daily.map { it.date to it.words },
        )
    }

    @Test
    fun `settings stay with the local device`() {
        val local = AppData(settings = Settings(theme = "malam", dailyGoal = 900))
        val remote = AppData(settings = Settings(theme = "kertas", dailyGoal = 200))
        val merged = Merge.merge(local, remote)
        assertEquals("malam", merged.settings.theme)
        assertEquals(900, merged.settings.dailyGoal)
    }

    @Test
    fun `sync config is not copied from the other device`() {
        val local = AppData(settings = Settings(sync = Settings().sync.copy(provider = "github")))
        val remote = AppData(settings = Settings(sync = Settings().sync.copy(provider = "dropbox")))
        assertEquals("github", Merge.merge(local, remote).settings.sync.provider)
    }

    @Test
    fun `snapshots are united and capped`() {
        val local = AppData(
            books = listOf(book()),
            chapters = listOf(chapter("c1")),
            snapshots = (1..30).map {
                Snapshot(id = "s$it", chapterId = "c1", body = "a", createdAt = it.toLong())
            },
        )
        val remote = AppData(
            books = listOf(book()),
            chapters = listOf(chapter("c1")),
            snapshots = (31..50).map {
                Snapshot(id = "s$it", chapterId = "c1", body = "b", createdAt = it.toLong())
            },
        )
        val merged = Merge.merge(local, remote)
        assertEquals(40, merged.snapshots.size)
        assertEquals("s50", merged.snapshots.first().id)
    }

    @Test
    fun `merging twice gives the same result`() {
        val local = AppData(
            books = listOf(book()),
            chapters = listOf(chapter("c1", body = "lokal", updatedAt = 10)),
        )
        val remote = AppData(
            books = listOf(book(updatedAt = 30)),
            chapters = listOf(
                chapter("c1", body = "jauh", updatedAt = 20),
                chapter("c2", bookId = "b1"),
            ),
        )
        val once = Merge.merge(local, remote)
        val twice = Merge.merge(once, remote)
        assertEquals(once, twice)
    }

    @Test
    fun `report counts what changed`() {
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", updatedAt = 10)))
        val remote = AppData(
            books = listOf(book(id = "b2", updatedAt = 20)),
            chapters = listOf(
                chapter("c1", body = "baru", updatedAt = 20),
                chapter("c2", bookId = "b2"),
            ),
        )
        val merged = Merge.merge(local, remote)
        val report = Merge.report(local, merged)
        assertTrue(report.changed)
        assertEquals(1, report.newBooks)
        assertEquals(1, report.newChapters)
        assertEquals(1, report.changedChapters)
        assertFalse(Merge.report(local, local).changed)
    }

    @Test
    fun `books and chapters that exist on one side are always merged`() {
        val local = AppData(
            books = listOf(book("b1")),
            chapters = listOf(chapter("c1", body = "novel A", bookId = "b1", updatedAt = 10)),
        )
        val remote = AppData(
            books = listOf(book("b2")),
            chapters = listOf(chapter("c2", body = "novel B", bookId = "b2", updatedAt = 10)),
        )
        val (merged, conflicts) = Merge.mergeWith(local, remote, 100)
        assertEquals(listOf("b1", "b2"), merged.books.map { it.id }.sorted())
        assertEquals(listOf("c1", "c2"), merged.chapters.map { it.id }.sorted())
        assertTrue(conflicts.isEmpty())
    }

    @Test
    fun `blank chapter loses to filled chapter without conflict`() {
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "   ", updatedAt = 30)))
        val remote = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "isi bab", updatedAt = 10)))
        val (merged, conflicts) = Merge.mergeWith(local, remote, 100)
        assertEquals("isi bab", merged.chapters.single().body)
        assertTrue(conflicts.isEmpty())
    }

    @Test
    fun `blank remote chapter does not beat filled local chapter`() {
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "isi bab", updatedAt = 10)))
        val remote = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "", updatedAt = 30)))
        val (merged, conflicts) = Merge.mergeWith(local, remote, 100)
        assertEquals("isi bab", merged.chapters.single().body)
        assertTrue(conflicts.isEmpty())
    }

    @Test
    fun `side unchanged since last sync does not cause conflict`() {
        val base = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "awal", updatedAt = 10)))
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "awal", updatedAt = 10)))
        val remote = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "diubah remote", updatedAt = 20)))
        val (merged, conflicts) = Merge.mergeWith(local, remote, 100, base)
        assertEquals("diubah remote", merged.chapters.single().body)
        assertTrue(conflicts.isEmpty())
    }

    @Test
    fun `changed local side wins when remote is unchanged`() {
        val base = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "awal", updatedAt = 10)))
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "diubah lokal", updatedAt = 20)))
        val remote = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "awal", updatedAt = 10)))
        val (merged, conflicts) = Merge.mergeWith(local, remote, 100, base)
        assertEquals("diubah lokal", merged.chapters.single().body)
        assertTrue(conflicts.isEmpty())
    }

    @Test
    fun `both sides changed keeps newest and stores conflict snapshot`() {
        val base = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "awal", updatedAt = 10)))
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "ubah lokal", updatedAt = 20)))
        val remote = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "ubah remote", updatedAt = 30)))
        val (merged, conflicts) = Merge.mergeWith(local, remote, 100, base)
        assertEquals("ubah remote", merged.chapters.single().body)
        assertEquals(listOf("konflik-c1-20"), conflicts)
        assertEquals("ubah lokal", merged.snapshots.single { it.id == "konflik-c1-20" }.body)
    }

    @Test
    fun `word count decides when update stamps are less than a minute apart`() {
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "pendek", updatedAt = 30_000)))
        val remote = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "lebih panjang teksnya", updatedAt = 10_000)))
        val (merged, conflicts) = Merge.mergeWith(local, remote, 100_000)
        assertEquals("lebih panjang teksnya", merged.chapters.single().body)
        assertEquals(listOf("konflik-c1-30000"), conflicts)
        assertEquals("pendek", merged.snapshots.single { it.id == "konflik-c1-30000" }.body)
    }

    @Test
    fun `newest stamp wins when stamps are more than a minute apart even if shorter`() {
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "pendek", updatedAt = 100_000)))
        val remote = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "lebih panjang teksnya", updatedAt = 10_000)))
        val merged = Merge.merge(local, remote)
        assertEquals("pendek", merged.chapters.single().body)
    }

    @Test
    fun `same stamp uses word count then local`() {
        val local = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "dua kata", updatedAt = 20)))
        val remote = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "tiga kata lagi", updatedAt = 20)))
        assertEquals("tiga kata lagi", Merge.merge(local, remote).chapters.single().body)
        val same = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "teks lokal", updatedAt = 20)))
        val other = AppData(books = listOf(book()), chapters = listOf(chapter("c1", body = "teks jauh", updatedAt = 20)))
        assertEquals("teks lokal", Merge.merge(same, other).chapters.single().body)
    }

    @Test
    fun `book metadata uses newest updated stamp`() {
        val local = AppData(
            books = listOf(book(updatedAt = 10).copy(title = "Judul lama", cover = 0, author = "Lama")),
        )
        val remote = AppData(
            books = listOf(book(updatedAt = 30).copy(title = "Judul baru", cover = 2, author = "Baru")),
        )
        val merged = Merge.merge(local, remote)
        assertEquals("Judul baru", merged.books.single().title)
        assertEquals(2, merged.books.single().cover)
        assertEquals("Baru", merged.books.single().author)
    }

    @Test
    fun `last opened chapter survives when it still exists`() {
        val local = AppData(
            books = listOf(book()),
            chapters = listOf(chapter("c1")),
            settings = Settings(lastDocId = "c1"),
        )
        assertEquals("c1", Merge.merge(local, AppData()).settings.lastDocId)
        val gone = Merge.merge(local, AppData(books = listOf(book()), chapters = emptyList()))
        assertEquals("c1", gone.settings.lastDocId)
    }

    @Test
    fun `newer book delete beats older edit and stays in trash`() {
        val local = AppData(
            books = listOf(book(updatedAt = 30).copy(title = "Judul baru")),
            chapters = listOf(chapter("c1", body = "isi", updatedAt = 30)),
        )
        val remote = AppData(
            books = listOf(book(updatedAt = 10).copy(deletedAt = 50)),
            chapters = listOf(chapter("c1", body = "isi", updatedAt = 10)),
        )
        val merged = Merge.merge(local, remote)
        assertEquals(1, merged.books.size)
        assertEquals(50L, merged.books.single().deletedAt)
        assertEquals(1, merged.chapters.size)
    }

    @Test
    fun `newer book edit beats older delete`() {
        val local = AppData(
            books = listOf(book(updatedAt = 60).copy(title = "Judul baru")),
        )
        val remote = AppData(
            books = listOf(book(updatedAt = 10).copy(deletedAt = 50)),
        )
        val merged = Merge.merge(local, remote)
        assertEquals("Judul baru", merged.books.single().title)
        assertNull(merged.books.single().deletedAt)
    }

    @Test
    fun `newer chapter delete beats older edit and stays in trash`() {
        val local = AppData(
            books = listOf(book()),
            chapters = listOf(chapter("c1", body = "versi baru", updatedAt = 30)),
        )
        val remote = AppData(
            books = listOf(book()),
            chapters = listOf(chapter("c1", body = "versi lama", updatedAt = 10, deletedAt = 50)),
        )
        val merged = Merge.merge(local, remote)
        assertEquals("versi lama", merged.chapters.single().body)
        assertEquals(50L, merged.chapters.single().deletedAt)
    }

    @Test
    fun `newer chapter edit beats older delete`() {
        val local = AppData(
            books = listOf(book()),
            chapters = listOf(chapter("c1", body = "versi baru", updatedAt = 60)),
        )
        val remote = AppData(
            books = listOf(book()),
            chapters = listOf(chapter("c1", body = "versi lama", updatedAt = 10, deletedAt = 50)),
        )
        val merged = Merge.merge(local, remote)
        assertEquals("versi baru", merged.chapters.single().body)
        assertNull(merged.chapters.single().deletedAt)
    }

    @Test
    fun `delete on one side when other side has no data goes to trash`() {
        val local = AppData(
            books = listOf(book(deletedAt = 50)),
            chapters = listOf(chapter("c1", body = "isi", deletedAt = 50)),
        )
        val merged = Merge.merge(local, AppData())
        assertEquals(1, merged.books.size)
        assertEquals(50L, merged.books.single().deletedAt)
        assertEquals(1, merged.chapters.size)
        assertEquals(50L, merged.chapters.single().deletedAt)
    }

    @Test
    fun `restore from trash beats older delete and tombstone`() {
        val local = AppData(
            books = listOf(book(updatedAt = 90)),
            chapters = listOf(chapter("c1", body = "isi", updatedAt = 90)),
        )
        val remote = AppData(
            books = listOf(book(updatedAt = 10, deletedAt = 50)),
            chapters = listOf(chapter("c1", body = "isi", updatedAt = 10, deletedAt = 50)),
            tombstones = listOf(id.gydust.app.data.Tombstone("b1", "book", 60)),
        )
        val merged = Merge.merge(local, remote)
        assertEquals(1, merged.books.size)
        assertNull(merged.books.single().deletedAt)
        assertEquals(1, merged.chapters.size)
        assertNull(merged.chapters.single().deletedAt)
    }
}
