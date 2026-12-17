package id.libratamentum.app.data

// Operasi buku Libratamentum: buku, sampul, bagian/volume, dan pemulihan snapshot buku.

import java.util.UUID

internal class StoreBooks(private val store: LibratamentumStore) {
    fun createBook(title: String, tags: List<String>, cover: Int): String {
        val stamp = store.now()
        val id = UUID.randomUUID().toString()
        store.update { data ->
            data.copy(
                books = data.books + Book(
                    id = id,
                    title = title.ifBlank { "Tanpa judul" },
                    tags = normalizeTags(tags),
                    cover = cover,
                    createdAt = stamp,
                    updatedAt = stamp,
                )
            )
        }
        return id
    }

    fun updateBook(id: String, title: String, tags: List<String>, cover: Int, author: String = "") {
        store.update { data ->
            data.copy(
                books = data.books.map {
                    if (it.id == id) it.copy(
                        title = title.ifBlank { "Tanpa judul" },
                        author = author.trim(),
                        tags = normalizeTags(tags),
                        cover = cover,
                        updatedAt = store.now(),
                    ) else it
                }
            )
        }
    }

    /**
     * Simpan berkas gambar sampul lalu pasang ke buku.
     * [source] adalah gambar asli sebelum dipotong; dipakai untuk mengatur ulang potongan.
     * Gagal membaca gambar mengembalikan false.
     */
    fun setBookCover(id: String, image: ByteArray, source: ByteArray? = null): Boolean {
        if (store.book(id) == null) return false
        val name = runCatching { CoverFiles.save(store.appContext, id, image) }.getOrNull() ?: return false
        val previous = store.book(id)?.coverImage.orEmpty()
        if (source != null) runCatching { CoverFiles.saveSource(store.appContext, id, name, source) }
        store.update { data ->
            data.copy(
                books = data.books.map {
                    if (it.id == id) it.copy(coverImage = name, updatedAt = store.now()) else it
                }
            )
        }
        if (previous.isNotBlank() && previous != name) {
            CoverFiles.delete(store.appContext, id, previous)
            CoverFiles.delete(store.appContext, id, CoverFiles.sourceName(previous))
        }
        return true
    }

    /** Gambar asli sampul untuk mengatur ulang potongan, atau sampulnya sendiri bila tidak ada. */
    fun coverSource(id: String): ByteArray? {
        val name = store.book(id)?.coverImage.orEmpty()
        if (name.isBlank()) return null
        return CoverFiles.read(store.appContext, id, CoverFiles.sourceName(name))
            ?: CoverFiles.read(store.appContext, id, name)
    }

    fun removeBookCover(id: String) {
        val previous = store.book(id)?.coverImage.orEmpty()
        if (previous.isBlank()) return
        store.update { data ->
            data.copy(
                books = data.books.map {
                    if (it.id == id) it.copy(coverImage = "", updatedAt = store.now()) else it
                }
            )
        }
        CoverFiles.delete(store.appContext, id, previous)
        CoverFiles.delete(store.appContext, id, CoverFiles.sourceName(previous))
    }

    fun deleteBook(id: String) {
        CoverFiles.deleteAll(store.appContext, id)
        val stamp = store.now()
        val chapterIds = store.currentData().chapters.filter { it.bookId == id }.map { it.id }.toSet()
        store.update { data ->
            data.copy(
                books = data.books.filterNot { it.id == id },
                chapters = data.chapters.filterNot { it.bookId == id },
                snapshots = data.snapshots.filterNot { it.chapterId in chapterIds },
                // Tombstone buku cukup: semua bab di dalamnya ikut terhapus di perangkat lain.
                tombstones = data.tombstones.fresh(stamp).filterNot { it.id == id && it.kind == "book" } +
                    Tombstone(id = id, kind = "book", deletedAt = stamp),
                settings = data.settings.copy(
                    lastDocId = data.settings.lastDocId?.takeIf { it !in chapterIds }
                ),
            )
        }
    }

    fun addVolume(bookId: String, title: String) {
        store.update { data ->
            data.copy(
                books = data.books.map {
                    if (it.id == bookId) it.copy(
                        volumes = it.volumes + Volume(UUID.randomUUID().toString(), title.ifBlank { "Bagian baru" }),
                        updatedAt = store.now(),
                    ) else it
                }
            )
        }
    }

    fun deleteVolume(bookId: String, volumeId: String) {
        store.update { data ->
            data.copy(
                books = data.books.map {
                    if (it.id == bookId) it.copy(
                        volumes = it.volumes.filterNot { volume -> volume.id == volumeId },
                        updatedAt = store.now(),
                    ) else it
                },
                chapters = data.chapters.map {
                    if (it.bookId == bookId && it.volumeId == volumeId) it.copy(volumeId = null) else it
                },
            )
        }
    }

    fun reorderVolumes(bookId: String, orderedIds: List<String>) {
        store.update { data ->
            data.copy(
                books = data.books.map { book ->
                    if (book.id != bookId) book
                    else {
                        val byId = book.volumes.associateBy { it.id }
                        val ordered = orderedIds.mapNotNull { byId[it] } +
                            book.volumes.filterNot { it.id in orderedIds }
                        book.copy(volumes = ordered, updatedAt = store.now())
                    }
                }
            )
        }
    }

    fun renameVolume(bookId: String, volumeId: String, title: String) {
        store.update { data ->
            data.copy(
                books = data.books.map { book ->
                    if (book.id != bookId) book
                    else book.copy(
                        volumes = book.volumes.map { volume ->
                            if (volume.id == volumeId) volume.copy(title = title.ifBlank { "Bagian baru" })
                            else volume
                        },
                        updatedAt = store.now(),
                    )
                }
            )
        }
    }

    /** Pasang kembali buku beserta bab, bagian, dan riwayatnya dari salinan [state]. */
    fun restoreBookSnapshot(state: AppData) {
        store.update { data ->
            val missingBooks = state.books.filter { saved -> data.books.none { it.id == saved.id } }
            if (missingBooks.isEmpty()) return@update data
            val ids = missingBooks.map { it.id }.toSet()
            data.copy(
                books = data.books + missingBooks,
                chapters = data.chapters.filterNot { it.bookId in ids } +
                    state.chapters.filter { it.bookId in ids },
                snapshots = data.snapshots + state.snapshots.filter { snap ->
                    state.chapters.any { it.id == snap.chapterId && it.bookId in ids }
                },
                // Buku yang dipulihkan tidak boleh dihapus lagi oleh tombstone lama.
                tombstones = data.tombstones.filterNot {
                    (it.kind == "book" && it.id in ids) ||
                        (it.kind == "chapter" && state.chapters.any { ch -> ch.id == it.id && ch.bookId in ids })
                },
                settings = data.settings.copy(
                    lastDocId = state.settings.lastDocId?.takeIf { doc ->
                        state.chapters.any { it.id == doc && it.bookId in ids }
                    } ?: data.settings.lastDocId,
                ),
            )
        }
    }

    /** Spasi dipangkas, entri kosong dibuang, dan tag kembar (tanpa beda huruf) disatukan. */
    private fun normalizeTags(tags: List<String>): List<String> =
        tags.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .take(6)
}
