package id.libratamentum.app.export

import android.content.Context
import id.libratamentum.app.data.Book
import id.libratamentum.app.data.CoverFiles

/**
 * Menyiapkan gambar sampul sebelum [BookExport.book] menyusun dokumen ekspor.
 *
 * Penyusunan dokumen tidak memegang Context. Lembar ekspor memanggil [load]
 * lebih dulu, lalu mengosongkan gambar lewat [clear] setelah sheet ditutup.
 */
object ExportCoverStore {
    @Volatile
    var image: ByteArray? = null
        private set

    /** Nama penulis dari profil atau dari buku, dihitung sebelum dokumen disusun. */
    @Volatile
    var author: String? = null
        private set

    fun load(context: Context, book: Book, author: String) {
        this.author = author
        image = book.coverImage
            .takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { CoverFiles.read(context, book.id, name) }.getOrNull() }
    }

    fun clear() {
        image = null
        author = null
    }
}
