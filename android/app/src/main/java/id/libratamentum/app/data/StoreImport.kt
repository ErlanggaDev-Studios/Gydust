package id.libratamentum.app.data

// Simpan buku hasil impor sebagai buku biasa: satu update data untuk buku dan
// semua babnya, lalu sampul (bila ada) lewat jalur CoverFiles yang sudah dipakai.

import id.libratamentum.app.import.ImportBookInput
import id.libratamentum.app.import.ImportChapter
import id.libratamentum.app.import.ImportException
import id.libratamentum.app.import.assertImportHasContent
import id.libratamentum.app.import.assertImportTextBudget
import id.libratamentum.app.import.buildImportedData
import id.libratamentum.app.import.normalizeImportChapters
import java.util.UUID

internal class StoreImport(private val store: LibratamentumStore) {
    fun importBook(input: ImportBookInput): String {
        val bookId = UUID.randomUUID().toString()
        val now = store.now()
        store.update { data ->
            val chapterIds = input.chapters.map { UUID.randomUUID().toString() }
            buildImportedData(data, input, now, bookId, chapterIds)
        }
        val cover = input.coverImage
        if (cover != null) {
            // Sampul bersifat pelengkap: bila gambar rusak, buku tetap tersimpan
            // dengan sampul warna.
            runCatching { store.setBookCover(bookId, cover, input.coverSource) }
        }
        return bookId
    }

    /** Tambahkan bab hasil impor di akhir buku yang sudah ada. Mengembalikan jumlah bab. */
    fun appendToBook(bookId: String, chapters: List<ImportChapter>): Int {
        var added = 0
        val now = store.now()
        store.update { data ->
            if (data.books.none { it.id == bookId }) throw ImportException("Buku tujuan tidak ditemukan.")
            val normalized = normalizeImportChapters(chapters)
            assertImportHasContent(normalized)
            assertImportTextBudget(normalized)
            var order = (data.chapters.filter { it.bookId == bookId }.maxOfOrNull { it.order } ?: -1) + 1
            val created = normalized.map { chapter ->
                Chapter(
                    id = UUID.randomUUID().toString(),
                    bookId = bookId,
                    volumeId = null,
                    title = chapter.title,
                    body = chapter.body,
                    markdown = false,
                    spans = chapter.spans,
                    order = order++,
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = null,
                )
            }
            added = created.size
            data.copy(
                books = data.books.map { if (it.id == bookId) it.copy(updatedAt = now) else it },
                chapters = data.chapters + created,
            )
        }
        return added
    }
}
