package id.libratamentum.app.sync

import id.libratamentum.app.data.AppData
import id.libratamentum.app.data.Book
import id.libratamentum.app.data.Chapter
import id.libratamentum.app.data.DayStat
import id.libratamentum.app.data.Settings
import id.libratamentum.app.data.Snapshot
import id.libratamentum.app.data.TOMBSTONE_TTL_MILLIS
import id.libratamentum.app.data.Tombstone
import id.libratamentum.app.data.Volume

/** Ringkasan hasil penggabungan, untuk pesan di layar. */
data class MergeReport(
    val newBooks: Int = 0,
    val newChapters: Int = 0,
    val changedChapters: Int = 0,
    val newSnapshots: Int = 0,
    val conflicts: Int = 0,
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

    fun merge(local: AppData, remote: AppData): AppData = mergeWith(local, remote, System.currentTimeMillis()).first

    /**
     * Gabungkan dua isi pustaka dan catat konflik bab.
     *
     * Konflik terjadi bila bab yang sama diubah di dua sisi sejak sync terakhir.
     * Versi yang kalah disimpan sebagai snapshot `konflik` dan id-nya dikembalikan
     * di daftar kedua. Hasil merge selalu sama dengan [merge].
     */
    fun mergeWith(local: AppData, remote: AppData, now: Long): Pair<AppData, List<String>> {
        val tombstones = mergeTombstones(local.tombstones, remote.tombstones, now)
        val bookStones = tombstones.filter { it.kind == "book" }.associateBy { it.id }
        val chapterStones = tombstones.filter { it.kind == "chapter" }.associateBy { it.id }

        val books = mergeBooks(local.books, remote.books).filter { book ->
            val stone = bookStones[book.id]
            stone == null || stone.deletedAt < book.updatedAt
        }
        val bookIds = books.map { it.id }.toSet()
        val volumeIds = books.flatMap { it.volumes }.map { it.id }.toSet()
        val bookStoneHidden = tombstoneChapterIds(bookStones, local.chapters, remote.chapters)

        val conflicts = mutableListOf<String>()
        val conflictSnapshots = mutableListOf<Snapshot>()
        val chapters = mergeChapters(local.chapters, remote.chapters, conflictSnapshots)
            .filter { it.bookId in bookIds }
            .filter { chapter -> chapter.id !in bookStoneHidden }
            .filter { chapter ->
                val stone = chapterStones[chapter.id]
                stone == null || stone.deletedAt < chapter.updatedAt
            }
            .map { chapter ->
                if (chapter.volumeId != null && chapter.volumeId !in volumeIds) {
                    chapter.copy(volumeId = null)
                } else {
                    chapter
                }
            }
        conflicts += conflictSnapshots.map { it.id }
        val chapterIds = chapters.map { it.id }.toSet()
        val snapshots = mergeSnapshots(local.snapshots, remote.snapshots, conflictSnapshots)
            .filter { it.chapterId in chapterIds }
        val daily = mergeDaily(local.daily, remote.daily)
        val merged = AppData(
            schema = SCHEMA,
            books = books,
            chapters = chapters,
            snapshots = snapshots,
            daily = daily,
            tombstones = tombstones,
            settings = mergeSettings(local.settings, remote.settings),
        )
        return merged to conflicts
    }

    private fun tombstoneChapterIds(
        bookStones: Map<String, Tombstone>,
        local: List<Chapter>,
        remote: List<Chapter>,
    ): Set<String> {
        if (bookStones.isEmpty()) return emptySet()
        return (local + remote)
            .filter { chapter ->
                val stone = bookStones[chapter.bookId]
                stone != null && stone.deletedAt >= chapter.updatedAt
            }
            .map { it.id }
            .toSet()
    }

    /** Tombstone hidup (90 hari). Untuk id yang sama, waktu hapus terbaru menang. */
    private fun mergeTombstones(local: List<Tombstone>, remote: List<Tombstone>, now: Long): List<Tombstone> {
        val fresh = (local + remote).filter { now - it.deletedAt < TOMBSTONE_TTL_MILLIS }
        return fresh
            .groupBy { it.kind to it.id }
            .map { (_, list) -> list.maxBy { it.deletedAt } }
            .sortedBy { it.deletedAt }
    }

    /** Setelan portabel ikut yang paling baru diubah. Setelan perangkat tidak disentuh. */
    private fun mergeSettings(local: Settings, remote: Settings): Settings {
        if (remote.sync.portableUpdatedAt <= local.sync.portableUpdatedAt) return local
        return local.copy(
            profile = remote.profile,
            phrases = remote.phrases,
            dailyGoal = remote.dailyGoal,
            exportFont = remote.exportFont,
            sync = local.sync.copy(portableUpdatedAt = remote.sync.portableUpdatedAt),
        )
    }

    /** Selisih antara isi sebelum dan sesudah penggabungan. */
    fun report(before: AppData, after: AppData): MergeReport = report(before, after, emptyList())

    fun report(before: AppData, after: AppData, conflicts: List<String>): MergeReport {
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
            conflicts = conflicts.size,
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

    private fun mergeChapters(
        local: List<Chapter>,
        remote: List<Chapter>,
        conflicts: MutableList<Snapshot>,
    ): List<Chapter> {
        val merged = LinkedHashMap<String, Chapter>()
        local.forEach { merged[it.id] = it }
        remote.forEach { incoming ->
            val current = merged[incoming.id]
            if (current == null) {
                merged[incoming.id] = incoming
                return@forEach
            }
            val winner = newest(current, incoming)
            merged[incoming.id] = winner
            if (isConflict(current, incoming)) {
                val loser = if (winner === current) incoming else current
                if (conflicts.none { it.chapterId == incoming.id }) {
                    conflicts += Snapshot(
                        id = "konflik-${incoming.id}-${loser.updatedAt}",
                        chapterId = incoming.id,
                        body = loser.body,
                        kind = "konflik",
                        createdAt = nowStamp(loser.updatedAt, winner.updatedAt),
                        title = loser.title.ifBlank { winner.title },
                        spans = loser.spans,
                    )
                }
            }
        }
        return merged.values.toList()
    }

    /**
     * Dua sisi mengubah bab yang sama sejak sync terakhir: isi atau judul berbeda dan
     * waktu ubah berbeda. Perubahan yang hanya pada `deletedAt` (masuk/pulih dari
     * sampah) dan bab yang baru dihapus di sampah tidak dihitung konflik.
     */
    private fun isConflict(a: Chapter, b: Chapter): Boolean {
        if (a.updatedAt == b.updatedAt) return false
        if (a.deletedAt != null || b.deletedAt != null) return false
        return a.body != b.body || a.title != b.title || a.spans != b.spans
    }

    private fun nowStamp(vararg stamps: Long): Long = stamps.maxOrNull() ?: 0L

    private fun newest(local: Chapter, remote: Chapter): Chapter =
        if (remote.updatedAt > local.updatedAt) remote else local

    private fun mergeSnapshots(
        local: List<Snapshot>,
        remote: List<Snapshot>,
        conflicts: List<Snapshot> = emptyList(),
    ): List<Snapshot> {
        val merged = LinkedHashMap<String, Snapshot>()
        local.forEach { merged[it.id] = it }
        // Versi riwayat tidak berubah setelah dibuat, jadi isi yang sudah ada dipakai.
        remote.forEach { merged.putIfAbsent(it.id, it) }
        conflicts.forEach { merged.putIfAbsent(it.id, it) }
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
