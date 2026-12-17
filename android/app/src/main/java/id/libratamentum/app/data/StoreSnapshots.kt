package id.libratamentum.app.data

// Riwayat Libratamentum: snapshot otomatis/manual, pemulihan versi, dan ganti teks massal.

import id.libratamentum.app.ui.editor.ReplaceEdit
import id.libratamentum.app.ui.editor.normalizeSpans
import id.libratamentum.app.ui.editor.spansAfterReplace
import java.util.UUID

internal class StoreSnapshots(private val store: LibratamentumStore) {
    /**
     * Versi pengaman sebelum pemulihan atau penggantian massal.
     *
     * Isi yang sama tidak membuat kartu kembar: versi manual hanya menaikkan label
     * versi terakhir. Saat kuota tercapai, versi MANUAL tidak ikut tergeser; hanya
     * versi otomatis yang dipotong sampai total 40.
     */
    private fun withSnapshot(data: AppData, chapter: Chapter, kind: String): AppData {
        if (chapter.body.isBlank()) return data
        val own = data.snapshots.filter { it.chapterId == chapter.id }
        val latest = own.maxByOrNull { it.createdAt }
        val same = latest != null &&
            latest.body == chapter.body &&
            latest.spans == chapter.spans &&
            latest.title == chapter.title
        if (same) {
            if (kind == "manual" && latest.kind != "manual") {
                val promoted = latest.copy(kind = "manual", createdAt = store.now())
                return data.copy(
                    snapshots = data.snapshots.map { if (it.id == promoted.id) promoted else it }
                )
            }
            return data
        }
        val snapshot = Snapshot(
            id = UUID.randomUUID().toString(),
            chapterId = chapter.id,
            body = chapter.body,
            kind = kind,
            createdAt = store.now(),
            title = chapter.title,
            spans = chapter.spans,
        )
        val others = data.snapshots.filterNot { it.chapterId == chapter.id }
        val merged = (listOf(snapshot) + own).sortedByDescending { it.createdAt }
        val manual = merged.filter { it.kind == "manual" }
        val automatic = merged
            .filterNot { it.kind == "manual" }
            .take((MAX_SNAPSHOTS - manual.size).coerceAtLeast(0))
        val kept = (manual + automatic).sortedByDescending { it.createdAt }
        return data.copy(snapshots = others + kept)
    }

    fun snapshotIfChanged(id: String) {
        val data = store.currentData()
        val chapter = store.chapterOf(data, id) ?: return
        store.update { current -> withSnapshot(current, chapter, "auto") }
    }

    fun manualSnapshot(id: String) {
        val chapter = store.chapterOf(store.currentData(), id) ?: return
        store.update { data -> withSnapshot(data, chapter, "manual") }
    }

    fun snapshotsFor(id: String): List<Snapshot> =
        store.currentData().snapshots.filter { it.chapterId == id }.sortedByDescending { it.createdAt }

    fun restoreSnapshot(snapshotId: String) {
        val data = store.currentData()
        val snapshot = data.snapshots.firstOrNull { it.id == snapshotId } ?: return
        val chapter = store.chapterOf(data, snapshot.chapterId) ?: return
        store.update { current ->
            val safe = withSnapshot(current, chapter, "sebelum-pulih")
            safe.copy(
                chapters = safe.chapters.map {
                    if (it.id == chapter.id) it.copy(
                        body = snapshot.body,
                        spans = normalizeSpans(snapshot.spans, snapshot.body.length),
                        title = snapshot.title.ifBlank { it.title },
                        updatedAt = store.now(),
                    ) else it
                },
            )
        }
    }

    /**
     * Ganti teks di semua naskah terpilih. [tag] membatasi ke buku yang punya tag itu.
     * Kata kunci kosong hanya diperbolehkan bila [tag] diisi: hasilnya 0 perubahan.
     */
    fun replaceAll(
        query: String,
        replacement: String,
        regex: Boolean,
        caseSensitive: Boolean,
        bookId: String?,
        tag: String? = null,
    ): Int {
        if (query.isEmpty()) return 0
        // Tag tanpa kata kunci tidak bisa mengganti apa pun.
        val allowedBooks = tag?.let { wanted ->
            store.currentData().books.filter { book ->
                book.tags.any { it.equals(wanted, ignoreCase = true) }
            }.map { it.id }.toSet()
        }
        store.markLastReplace(null)
        val pattern = try {
            val options = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            if (regex) Regex(query, options) else Regex(Regex.escape(query), options)
        } catch (_: Exception) {
            return -1
        }
        if (pattern.matches("")) return -1
        var count = 0
        store.update { data ->
            val changed = mutableListOf<Chapter>()
            val kept = data.chapters.map { chapter ->
                if (chapter.deletedAt != null || (bookId != null && chapter.bookId != bookId)) return@map chapter
                if (allowedBooks != null && chapter.bookId !in allowedBooks) return@map chapter
                val replaced = replaceWithEdits(pattern, chapter.body, replacement) ?: return@map chapter
                count += replaced.edits.size
                val updated = chapter.copy(
                    body = replaced.text,
                    spans = spansAfterReplace(chapter.body, replaced.text, chapter.spans, replaced.edits),
                    updatedAt = store.now(),
                )
                changed += chapter
                updated
            }
            if (changed.isEmpty()) return@update data
            var next = data.copy(chapters = kept)
            changed.forEach { next = withSnapshot(next, it, "sebelum-ganti") }
            next
        }
        if (count > 0) store.markLastReplace(count)
        return count
    }

    /** Ambil kembali isi naskah sebelum penggantian massal terakhir. */
    fun undoReplace(): Int {
        val newest = store.currentData().snapshots
            .filter { it.kind == "sebelum-ganti" }
            .groupBy { it.chapterId }
            .mapNotNull { (_, versions) -> versions.maxByOrNull { it.createdAt } }
        var restored = 0
        for (version in newest) {
            val chapter = store.chapterOf(store.currentData(), version.chapterId) ?: continue
            store.updateChapterBody(version.chapterId, version.body, version.spans)
            if (version.title.isNotBlank()) store.updateChapterTitle(chapter.id, version.title)
            // Buang versi itu agar Urungkan berikutnya tidak mengembalikan hal sama.
            store.update { data ->
                data.copy(snapshots = data.snapshots.filterNot { it.id == version.id })
            }
            restored += 1
        }
        store.markLastReplace(null)
        return restored
    }

    /** Ganti semua kecocokan dan catat posisi lama/baru tiap bagian. */
    private fun replaceWithEdits(pattern: Regex, body: String, replacement: String): Replaced? {
        val matcher = pattern.toPattern().matcher(body)
        // StringBuffer, bukan StringBuilder: overload Matcher untuk StringBuilder baru
        // ada di API 34, sedangkan minSdk aplikasi 26.
        val builder = StringBuffer(body.length)
        val edits = mutableListOf<ReplaceEdit>()
        var lastEnd = 0
        while (matcher.find()) {
            val newStart = builder.length + (matcher.start() - lastEnd)
            matcher.appendReplacement(builder, replacement)
            edits += ReplaceEdit(matcher.start(), matcher.end(), newStart, builder.length)
            lastEnd = matcher.end()
        }
        if (edits.isEmpty()) return null
        matcher.appendTail(builder)
        return Replaced(builder.toString(), edits)
    }

    private data class Replaced(val text: String, val edits: List<ReplaceEdit>)
}
