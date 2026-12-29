package id.gydust.app.sync

import id.gydust.app.data.AppData
import id.gydust.app.data.Book
import id.gydust.app.data.Chapter
import id.gydust.app.data.DayStat
import id.gydust.app.data.Settings
import id.gydust.app.data.Snapshot
import id.gydust.app.data.StyleSpan
import id.gydust.app.data.TOMBSTONE_TTL_MILLIS
import id.gydust.app.data.Tombstone
import id.gydust.app.data.Volume
import id.gydust.app.util.Text
import kotlin.math.abs

/** Ringkasan hasil penggabungan, untuk pesan di layar. */
data class MergeReport(
    val newBooks: Int = 0,
    val newChapters: Int = 0,
    val changedChapters: Int = 0,
    val newSnapshots: Int = 0,
    val conflicts: Int = 0,
    val changedBooks: Int = 0,
) {
    val changed: Boolean
        get() = newBooks + newChapters + changedChapters + newSnapshots + changedBooks > 0

    val text: String
        get() = when {
            !changed -> "Sudah sama dengan cadangan di sana."
            else -> buildList {
                if (newBooks > 0) add("$newBooks buku baru")
                if (changedBooks > 0) add("$changedBooks buku diperbarui")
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
 * - Buku, bab, dan versi riwayat yang hanya ada di satu sisi selalu ikut digabung.
 * - Bab yang kosong kalah dari bab yang terisi, tanpa konflik.
 * - Bila ada [base] (keadaan cloud saat terakhir dibaca) dan hanya satu sisi yang
 *   mengubah bab, versi yang berubah menang, tanpa konflik.
 * - Bila kedua sisi mengubah bab yang sama, waktu ubah terbaru menang; bila selisihnya
 *   di bawah 1 menit, jumlah kata lebih banyak menang (lalu waktu, lalu lokal).
 * - Metadata buku (judul, sampul, dan lainnya) memakai `updatedAt` terbaru; bagian digabung.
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
    /** Selisih waktu ubah yang masih dianggap tipis; di bawah ini jumlah kata ikut menentukan. */
    private const val WORD_TIE_WINDOW_MILLIS = 60_000L

    fun merge(local: AppData, remote: AppData, base: AppData? = null): AppData =
        mergeWith(local, remote, System.currentTimeMillis(), base).first

    /**
     * Gabungkan dua isi pustaka dan catat konflik bab.
     *
     * Konflik terjadi bila bab yang sama benar-benar diubah di dua sisi. Versi yang
     * kalah disimpan sebagai snapshot `konflik` dan id-nya dikembalikan di daftar kedua.
     * Hasil merge selalu sama dengan [merge].
     */
    fun mergeWith(
        local: AppData,
        remote: AppData,
        now: Long,
        base: AppData? = null,
    ): Pair<AppData, List<String>> {
        val tombstones = mergeTombstones(local.tombstones, remote.tombstones, now)
        val bookStones = tombstones.filter { it.kind == "book" }.associateBy { it.id }
        val chapterStones = tombstones.filter { it.kind == "chapter" }.associateBy { it.id }
        val deletedVolumeIds = tombstones.filter { it.kind == "volume" }.map { it.id }.toSet()

        val books = mergeBooks(local.books, remote.books, deletedVolumeIds).filter { book ->
            val stone = bookStones[book.id]
            stone == null || stone.deletedAt < latestActivity(book.updatedAt, book.deletedAt)
        }
        val bookIds = books.map { it.id }.toSet()
        val volumeIds = books.flatMap { it.volumes }.map { it.id }.toSet()

        val conflicts = mutableListOf<String>()
        val conflictSnapshots = mutableListOf<Snapshot>()
        val chapters = mergeChapters(local.chapters, remote.chapters, base?.chapters, conflictSnapshots)
            .filter { it.bookId in bookIds }
            .filter { chapter ->
                val stone = bookStones[chapter.bookId]
                stone == null || stone.deletedAt < latestActivity(chapter.updatedAt, chapter.deletedAt)
            }
            .filter { chapter ->
                val stone = chapterStones[chapter.id]
                stone == null || stone.deletedAt < latestActivity(chapter.updatedAt, chapter.deletedAt)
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

    /** Waktu perubahan terakhir: hapus lunak juga dihitung sebagai perubahan. */
    private fun latestActivity(updatedAt: Long, deletedAt: Long?): Long =
        maxOf(updatedAt, deletedAt ?: Long.MIN_VALUE)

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
        val oldBooks = before.books.associateBy { it.id }
        val oldChapters = before.chapters.associate { it.id to (it.updatedAt to it.deletedAt) }
        val oldSnapshots = before.snapshots.map { it.id }.toSet()
        return MergeReport(
            newBooks = after.books.count { it.id !in oldBooks },
            changedBooks = after.books.count { book ->
                val old = oldBooks[book.id] ?: return@count false
                old.updatedAt != book.updatedAt || old.deletedAt != book.deletedAt
            },
            newChapters = after.chapters.count { it.id !in oldChapters },
            changedChapters = after.chapters.count { chapter ->
                val old = oldChapters[chapter.id] ?: return@count false
                old.first != chapter.updatedAt || old.second != chapter.deletedAt
            },
            newSnapshots = after.snapshots.count { it.id !in oldSnapshots },
            conflicts = conflicts.size,
        )
    }

    private fun mergeBooks(
        local: List<Book>,
        remote: List<Book>,
        deletedVolumeIds: Set<String> = emptySet(),
    ): List<Book> {
        val merged = LinkedHashMap<String, Book>()
        local.forEach { merged[it.id] = it }
        remote.forEach { incoming ->
            val current = merged[incoming.id]
            merged[incoming.id] = if (current == null) incoming else mergeBook(current, incoming, deletedVolumeIds)
        }
        return if (deletedVolumeIds.isEmpty()) merged.values.toList()
        else merged.values.map { book ->
            val filtered = book.volumes.filterNot { it.id in deletedVolumeIds }
            if (filtered.size == book.volumes.size) book else book.copy(volumes = filtered)
        }
    }

    private fun mergeBook(
        local: Book,
        remote: Book,
        deletedVolumeIds: Set<String> = emptySet(),
    ): Book {
        val winner = chooseBook(local, remote)
        val loser = if (winner === remote) local else remote
        // Bagian digabung: urutan pemenang dulu, lalu bagian yang hanya ada di sisi lain.
        val volumes = LinkedHashMap<String, Volume>()
        winner.volumes.forEach { if (it.id !in deletedVolumeIds) volumes[it.id] = it }
        loser.volumes.forEach { if (it.id !in deletedVolumeIds) volumes.putIfAbsent(it.id, it) }
        return winner.copy(volumes = volumes.values.toList())
    }

    /** Strict newest: hapus lunak menang hanya bila deletedAt lebih baru dari tulisan sisi lain. */
    private fun chooseBook(local: Book, remote: Book): Book {
        val localDeleted = local.deletedAt
        val remoteDeleted = remote.deletedAt
        if (localDeleted == null && remoteDeleted == null) {
            return if (remote.updatedAt > local.updatedAt) remote else local
        }
        if (localDeleted != null && remoteDeleted != null) {
            return if (remoteDeleted > localDeleted) remote else local
        }
        if (localDeleted != null) {
            return if (localDeleted > remote.updatedAt) local else remote
        }
        return if (remoteDeleted!! > local.updatedAt) remote else local
    }

    private fun mergeChapters(
        local: List<Chapter>,
        remote: List<Chapter>,
        base: List<Chapter>?,
        conflicts: MutableList<Snapshot>,
    ): List<Chapter> {
        val merged = LinkedHashMap<String, Chapter>()
        local.forEach { merged[it.id] = it }
        val baseById = base?.associateBy { it.id }.orEmpty()
        remote.forEach { incoming ->
            val current = merged[incoming.id]
            if (current == null) {
                merged[incoming.id] = incoming
                return@forEach
            }
            val choice = chooseChapter(current, incoming, baseById[incoming.id])
            val winner = choice.winner
            merged[incoming.id] = winner
            if (choice.conflict) {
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

    private data class ChapterChoice(val winner: Chapter, val conflict: Boolean)

    private fun sameSpans(a: List<StyleSpan>, b: List<StyleSpan>): Boolean =
        a.size == b.size && a.indices.all { index ->
            val span = a[index]
            val other = b[index]
            span.start == other.start && span.end == other.end && span.style == other.style
        }

    /** Isi bab sama, tanpa melihat cap waktu ubah. Dipakai untuk tahu sisi mana yang mengubah. */
    private fun sameChapterContent(a: Chapter, b: Chapter): Boolean =
        a.title == b.title && a.body == b.body && a.bookId == b.bookId &&
            a.volumeId == b.volumeId && a.order == b.order &&
            a.deletedAt == b.deletedAt && sameSpans(a.spans, b.spans)

    private fun isBlankBody(chapter: Chapter): Boolean = chapter.body.isBlank()

    /** Waktu ubah terbaru menang; bila selisihnya di bawah 1 menit, jumlah kata lebih banyak menang. */
    private fun chapterByTime(local: Chapter, remote: Chapter): Chapter {
        val gap = abs(local.updatedAt - remote.updatedAt)
        if (gap < WORD_TIE_WINDOW_MILLIS) {
            val localWords = Text.wordCount(local.body)
            val remoteWords = Text.wordCount(remote.body)
            if (localWords != remoteWords) return if (remoteWords > localWords) remote else local
        }
        return if (remote.updatedAt > local.updatedAt) remote else local
    }

    /**
     * 1. Isi sama: ambil cap waktu terbaru, bukan konflik.
     * 2. Salah satu di sampah: bukan konflik.
     * 3. Satu sisi kosong/bawaan: versi yang terisi menang, bukan konflik.
     * 4. Bila ada data dasar dan hanya satu sisi berubah: versi yang berubah menang.
     * 5. Bila keduanya berubah: waktu ubah terbaru menang, kecuali selisihnya di bawah
     *    1 menit -> jumlah kata lebih banyak yang menang. Versi kalah menjadi riwayat `konflik`.
     */
    private fun chooseChapter(local: Chapter, remote: Chapter, base: Chapter?): ChapterChoice {
        if (sameChapterContent(local, remote)) {
            return ChapterChoice(chapterByTime(local, remote), conflict = false)
        }
        if (local.deletedAt != null || remote.deletedAt != null) {
            val localDeleted = local.deletedAt
            val remoteDeleted = remote.deletedAt
            val winner = when {
                localDeleted != null && remoteDeleted != null ->
                    if (remoteDeleted > localDeleted) remote else local
                localDeleted != null ->
                    if (localDeleted > remote.updatedAt) local else remote
                else ->
                    if (remoteDeleted!! > local.updatedAt) remote else local
            }
            return ChapterChoice(winner, conflict = false)
        }
        val localBlank = isBlankBody(local)
        val remoteBlank = isBlankBody(remote)
        if (localBlank || remoteBlank) {
            if (localBlank && remoteBlank) {
                return ChapterChoice(chapterByTime(local, remote), conflict = false)
            }
            return ChapterChoice(if (localBlank) remote else local, conflict = false)
        }
        if (base != null) {
            val localChanged = !sameChapterContent(local, base)
            val remoteChanged = !sameChapterContent(remote, base)
            if (localChanged != remoteChanged) {
                val winner = if (remoteChanged) remote else local
                return ChapterChoice(winner, conflict = false)
            }
        }
        return ChapterChoice(chapterByTime(local, remote), conflict = !sameText(local, remote))
    }

    /** Teks dan judul bab sama; perbedaan hanya pindah bagian atau urutan bukan konflik isi. */
    private fun sameText(a: Chapter, b: Chapter): Boolean =
        a.title == b.title && a.body == b.body && sameSpans(a.spans, b.spans)

    private fun nowStamp(vararg stamps: Long): Long = stamps.maxOrNull() ?: 0L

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

    /** Sama dengan aturan GydustStore: versi manual tidak ikut terpotong. */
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
