package id.libratamentum.app.data

// Simpan buku hasil impor sebagai buku biasa: satu update data untuk buku dan
// semua babnya, lalu sampul (bila ada) lewat jalur CoverFiles yang sudah dipakai.

import id.libratamentum.app.import.ImportBookInput
import id.libratamentum.app.import.buildImportedData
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
}
