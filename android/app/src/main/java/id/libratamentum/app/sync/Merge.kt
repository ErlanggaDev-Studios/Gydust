package id.libratamentum.app.sync

import id.libratamentum.app.data.AppData
import id.libratamentum.app.data.Book
import id.libratamentum.app.data.Chapter
import id.libratamentum.app.data.DayStat
import id.libratamentum.app.data.Snapshot
import id.libratamentum.app.data.Volume

/** Ringkasan hasil penggabungan, untuk pesan di layar. */
data class MergeReport(
    val newBooks: Int = 0,
    val newChapters: Int = 0,
    val changedChapters: Int = 0,
    val newSnapshots: Int = 0,
) {
    val changed: Boolean
        get() = newBooks + newChapters + changedChapters + newSnapshots > 0

    val text: String
        get() = when {
            !changed -> "Sudah sama dengan cadangan di sana."
            else -> buildList {
                if (newBooks > 0) add("$newBooks buku baru")
                if (newChapters > 0) add("$newChapters bab baru")
                if (changedChapters > 0) add("$changedChapters bab diperbarui")
                if (newSnapshots > 0) add("$newSnapshots versi riwayat")
            }.joinToString(", ") + "."
        }
}

/**
 * Gabungkan dua isi pustaka tanpa menghapus tulisan.
 *
 * Aturan:
 * - Buku, bab, dan versi riwayat digabung menurut `id`.
 * - Untuk id yang sama, data dengan `updatedAt` lebih baru menang. Bila sama,
 *   data lokal dipertahankan supaya hasilnya tetap sama setiap kali dijalankan.
 * - Bab yang bukunya tidak ada dibuang, dan bagian yang hilang menjadi `null`.
 * - Statistik harian memakai angka terbesar, bukan jumlah, agar sinkronisasi
 *   berulang tidak menggandakan hitungan.
 * - Setelan perangkat (tema, huruf, cadangan, kunci sinkronisasi) tidak diubah.
 *
 * Fungsi ini murni: tidak menyentuh berkas atau jaringan, jadi bisa diuji.
 */
object Merge {
    private const val MAX_SNAPSHOTS = 40
    private const val SCHEMA = 2

    fun merge(local: AppData, remote: AppData): AppData {
        val books = mergeBooks(local.books, remote.books)
        val bookIds = books.map { it.id }.toSet()
        val volumeIds = books.flatMap { it.volumes }.map { it.id }.toSet()
        val chapters = mergeChapters(local.chapters, remote.chapters)
            .filter { it.bookId in bookIds }
            .map { chapter ->
                if (chapter.volumeId != null && chapter.volumeId !in volumeIds) {
                    chapter.copy(volumeId = null)
                } else {
                    chapter
                }
            }
        val chapterIds = chapters.map { it.id }.toSet()
        val snapshots = mergeSnapshots(local.snapshots, remote.snapshots)
            .filter { it.chapterId in chapterIds }
        val daily = mergeDaily(local.daily, remote.daily)
        return AppData(
            schema = SCHEMA,
            books = books,
            chapters = chapters,
            snapshots = snapshots,
            daily = daily,
            settings = local.settings.copy(
                lastDocId = local.settings.lastDocId?.takeIf { it in chapterIds },
            ),
        )
    }

    /** Selisih antara isi sebelum dan sesudah penggabungan. */
    fun report(before: AppData, after: AppData): MergeReport {
        val oldBooks = before.books.map { it.id }.toSet()
        val oldChapters = before.chapters.associate { it.id to (it.updatedAt to it.deletedAt) }
        val oldSnapshots = before.snapshots.map { it.id }.toSet()
        return MergeReport(
            newBooks = after.books.count { it.id !in oldBooks },
            newChapters = after.chapters.count { it.id !in oldChapters },
            changedChapters = after.chapters.count { chapter ->
                val old = oldChapters[chapter.id] ?: return@count false
                old.first != chapter.updatedAt || old.second != chapter.deletedAt
            },
            newSnapshots = after.snapshots.count { it.id !in oldSnapshots },
        )
    }

    private fun mergeBooks(local: List<Book>, remote: List<Book>): List<Book> {
        val merged = LinkedHashMap<String, Book>()
        local.forEach { merged[it.id] = it }
        remote.forEach { incoming ->
            val current = merged[incoming.id]
            merged[incoming.id] = if (current == null) incoming else mergeBook(current, incoming)
        }
        return merged.values.toList()
    }

    private fun mergeBook(local: Book, remote: Book): Book {
        val useRemote = remote.updatedAt > local.updatedAt
        val winner = if (useRemote) remote else local
        val loser = if (useRemote) local else remote
        // Bagian digabung: urutan pemenang dulu, lalu bagian yang hanya ada di sisi lain.
        val volumes = LinkedHashMap<String, Volume>()
        winner.volumes.forEach { volumes[it.id] = it }
        loser.volumes.forEach { volumes.putIfAbsent(it.id, it) }
        return winner.copy(volumes = volumes.values.toList())
    }

    private fun mergeChapters(local: List<Chapter>, remote: List<Chapter>): List<Chapter> {
        val merged = LinkedHashMap<String, Chapter>()
        local.forEach { merged[it.id] = it }
        remote.forEach { incoming ->
            val current = merged[incoming.id]
            merged[incoming.id] = if (current == null) incoming else newest(current, incoming)
        }
        return merged.values.toList()
    }

    private fun newest(local: Chapter, remote: Chapter): Chapter =
        if (remote.updatedAt > local.updatedAt) remote else local

    private fun mergeSnapshots(local: List<Snapshot>, remote: List<Snapshot>): List<Snapshot> {
        val merged = LinkedHashMap<String, Snapshot>()
        local.forEach { merged[it.id] = it }
        // Versi riwayat tidak berubah setelah dibuat, jadi isi yang sudah ada dipakai.
        remote.forEach { merged.putIfAbsent(it.id, it) }
        return merged.values
            .groupBy { it.chapterId }
            .flatMap { (_, snapshots) -> capSnapshots(snapshots) }
            .sortedByDescending { it.createdAt }
    }

    /** Sama dengan aturan LibratamentumStore: versi manual tidak ikut terpotong. */
    private fun capSnapshots(snapshots: List<Snapshot>): List<Snapshot> {
        val sorted = snapshots.sortedByDescending { it.createdAt }
        val manual = sorted.filter { it.kind == "manual" }
        val automatic = sorted
            .filterNot { it.kind == "manual" }
            .take((MAX_SNAPSHOTS - manual.size).coerceAtLeast(0))
        return manual + automatic
    }

    private fun mergeDaily(local: List<DayStat>, remote: List<DayStat>): List<DayStat> {
        val words = LinkedHashMap<String, Int>()
        local.forEach { words[it.date] = it.words }
        remote.forEach { day ->
            if ((words[day.date] ?: 0) < day.words) words[day.date] = day.words
        }
        return words.entries
            .sortedBy { it.key }
            .map { DayStat(it.key, it.value) }
    }
}
