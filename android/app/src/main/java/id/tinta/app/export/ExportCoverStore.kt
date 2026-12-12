package id.tinta.app.export

import android.content.Context
import id.tinta.app.data.Book
import id.tinta.app.data.CoverFiles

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

    fun load(context: Context, book: Book) {
        image = book.coverImage
            .takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { CoverFiles.read(context, book.id, name) }.getOrNull() }
    }

    fun clear() {
        image = null
    }
}
