package id.gydust.app.data

// Operasi naskah Gydust: bab, bagian, urutan, duplikat, pindah, sampah, dan buka naskah.

import id.gydust.app.ui.editor.normalizeSpans
import id.gydust.app.util.Text
import java.util.UUID

internal class StoreChapters(private val store: GydustStore) {
    fun createChapter(bookId: String, volumeId: String?, title: String): String {
        val stamp = store.now()
        val id = UUID.randomUUID().toString()
        store.update { data ->
            if (data.books.none { it.id == bookId && it.deletedAt == null }) return@update data
            val order = (data.chapters.filter { it.bookId == bookId }.maxOfOrNull { it.order } ?: -1) + 1
            data.copy(
                chapters = data.chapters + Chapter(
                    id = id,
                    bookId = bookId,
                    volumeId = volumeId,
                    title = title.ifBlank { "Bab tanpa judul" },
                    order = order,
                    createdAt = stamp,
                    updatedAt = stamp,
                ),
                books = data.books.map {
                    if (it.id == bookId) it.copy(updatedAt = stamp) else it
                },
                settings = data.settings.copy(lastDocId = id),
            )
        }
        return id
    }

    fun updateChapterTitle(id: String, title: String) {
        val chapter = store.chapterOf(store.currentData(), id) ?: return
        val next = title.ifBlank { "Bab tanpa judul" }
        // Judul yang tidak berubah tidak boleh menaikkan updatedAt; membuka bab
        // saja tidak boleh membuat versi lama menang saat sinkronisasi.
        if (chapter.title == next) return
        val stamp = store.now()
        store.update { data ->
            data.copy(
                chapters = data.chapters.map {
                    if (it.id == id) it.copy(title = next, updatedAt = stamp) else it
                },
                books = data.books.map {
                    if (it.id == store.chapterOf(data, id)?.bookId) it.copy(updatedAt = stamp) else it
                },
                settings = data.settings.copy(lastDocId = id),
            )
        }
    }

    fun updateChapterBody(id: String, body: String, spans: List<StyleSpan>) {
        val data = store.currentData()
        val chapter = store.chapterOf(data, id) ?: return
        val safe = normalizeSpans(spans, body.length)
        if (chapter.body == body && chapter.spans == safe) return
        val delta = (Text.wordCount(body) - Text.wordCount(chapter.body)).coerceAtLeast(0)
        val stamp = store.now()
        store.update { current ->
            current.copy(
                chapters = current.chapters.map {
                    if (it.id == id) it.copy(body = body, spans = safe, updatedAt = stamp) else it
                },
                daily = store.addWords(current.daily, delta),
                books = current.books.map {
                    if (it.id == chapter.bookId) it.copy(updatedAt = stamp) else it
                },
                settings = current.settings.copy(lastDocId = id),
            )
        }
    }

    fun moveChapter(id: String, volumeId: String?) {
        val stamp = store.now()
        store.update { data ->
            data.copy(chapters = data.chapters.map {
                if (it.id == id && it.volumeId != volumeId) it.copy(volumeId = volumeId, updatedAt = stamp)
                else it
            })
        }
    }

    /** Urutan bab per buku. Id yang tidak disebut tetap di belakang, urut lama. */
    fun reorderChapters(bookId: String, orderedIds: List<String>) {
        if (orderedIds.isEmpty()) return
        val stamp = store.now()
        store.update { data ->
            val index = orderedIds.withIndex().associate { (position, id) -> id to position }
            val live = data.chapters
                .filter { it.bookId == bookId && it.deletedAt == null }
                .sortedBy { it.order }
            var next = orderedIds.size
            val fallback = live
                .filterNot { it.id in index }
                .associate { chapter -> chapter.id to next++ }
            data.copy(
                chapters = data.chapters.map { chapter ->
                    if (chapter.bookId != bookId || chapter.deletedAt != null) chapter
                    else {
                        val newOrder = index[chapter.id] ?: fallback[chapter.id] ?: chapter.order
                        if (newOrder != chapter.order) chapter.copy(order = newOrder, updatedAt = stamp)
                        else chapter
                    }
                }
            )
        }
    }

    /** Pindah bab ke buku lain, ke urutan paling akhir di buku itu. */
    fun moveChapterToBook(id: String, bookId: String, volumeId: String?) {
        val chapter = store.chapterOf(store.currentData(), id) ?: return
        if (store.book(bookId) == null) return
        if (chapter.bookId == bookId) {
            moveChapter(id, volumeId)
            return
        }
        val stamp = store.now()
        store.update { data ->
            val order = (data.chapters.filter { it.bookId == bookId }.maxOfOrNull { it.order } ?: -1) + 1
            data.copy(
                chapters = data.chapters.map {
                    if (it.id == id) it.copy(bookId = bookId, volumeId = volumeId, order = order, updatedAt = stamp)
                    else it
                },
                books = data.books.map {
                    if (it.id == bookId) it.copy(updatedAt = stamp) else it
                },
            )
        }
    }

    /** Hapus permanen semua buku dan naskah di sampah beserta riwayatnya. */
    fun emptyTrash() {
        val stamp = store.now()
        val current = store.currentData()
        val deletedBooks = current.books.filter { it.deletedAt != null }
        val deletedBookIds = deletedBooks.map { it.id }.toSet()
        val deletedChapters = current.chapters.filter {
            it.deletedAt != null || it.bookId in deletedBookIds
        }
        val deletedChapterIds = deletedChapters.map { it.id }.toSet()
        if (deletedBooks.isEmpty() && deletedChapters.isEmpty()) return
        deletedBooks.forEach { CoverFiles.deleteAll(store.appContext, it.id) }
        store.update { data ->
            val remainingBooks = data.books.filterNot { it.id in deletedBookIds }
            val remainingChapters = data.chapters.filterNot { it.id in deletedChapterIds }
            val cleaned = data.tombstones.fresh(stamp).filterNot {
                (it.kind == "book" && it.id in deletedBookIds) ||
                    (it.kind == "chapter" && it.id in deletedChapterIds)
            }
            val withChapters = deletedChapterIds.fold(cleaned) { list, id ->
                list.put(id, "chapter", stamp, stamp)
            }
            data.copy(
                books = remainingBooks,
                chapters = remainingChapters,
                snapshots = data.snapshots.filterNot { it.chapterId in deletedChapterIds },
                tombstones = deletedBookIds.fold(withChapters) { list, id ->
                    list.put(id, "book", stamp, stamp)
                },
                settings = data.settings.copy(
                    lastDocId = data.settings.lastDocId?.takeIf { it !in deletedChapterIds }
                ),
            )
        }
    }

    fun duplicateChapter(id: String): String? {
        val data = store.currentData()
        val source = store.chapterOf(data, id) ?: return null
        val stamp = store.now()
        val newId = UUID.randomUUID().toString()
        store.update { current ->
            val order = (current.chapters.filter { it.bookId == source.bookId }.maxOfOrNull { it.order } ?: -1) + 1
            current.copy(
                chapters = current.chapters + source.copy(
                    id = newId,
                    title = "${source.title} (salinan)",
                    order = order,
                    createdAt = stamp,
                    updatedAt = stamp,
                ),
                settings = current.settings.copy(lastDocId = newId),
            )
        }
        return newId
    }

    fun deleteChapter(id: String) {
        val stamp = store.now()
        store.update { data ->
            data.copy(
                chapters = data.chapters.map {
                    if (it.id == id) it.copy(deletedAt = stamp) else it
                },
                settings = data.settings.copy(lastDocId = data.settings.lastDocId?.takeIf { it != id }),
            )
        }
    }

    fun restoreChapter(id: String) {
        store.update { data ->
            data.copy(
                chapters = data.chapters.map {
                    if (it.id == id) it.copy(deletedAt = null, updatedAt = store.now()) else it
                },
                tombstones = data.tombstones.remove(id),
            )
        }
    }

    fun purgeChapter(id: String) {
        val stamp = store.now()
        store.update { data ->
            data.copy(
                chapters = data.chapters.filterNot { it.id == id },
                snapshots = data.snapshots.filterNot { it.chapterId == id },
                tombstones = data.tombstones.put(id, "chapter", stamp, stamp),
                settings = data.settings.copy(lastDocId = data.settings.lastDocId?.takeIf { it != id }),
            )
        }
    }

    fun openChapter(id: String) {
        val chapter = store.chapterOf(store.currentData(), id) ?: return
        store.snapshotIfChanged(id)
        store.update { data -> data.copy(settings = data.settings.copy(lastDocId = id)) }
    }
}
