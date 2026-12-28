package id.gydust.app.data

import android.content.Context
import android.util.Base64

/** Gambar sampul ikut di cadangan sebagai data URL. Sinkron tidak memakai ini. */
internal fun embedCovers(context: Context, books: List<Book>): List<Book> = books.map { book ->
    val name = book.coverImage
    if (name.isBlank() || name.startsWith("data:")) return@map book
    val bytes = CoverFiles.read(context, book.id, name) ?: return@map book
    book.copy(coverImage = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP))
}

internal fun extractCovers(context: Context, data: AppData): AppData = data.copy(
    books = data.books.map { book ->
        if (!book.coverImage.startsWith("data:")) return@map book
        val name = runCatching {
            CoverFiles.save(context, book.id, Base64.decode(book.coverImage.substringAfter(','), Base64.DEFAULT))
        }.getOrDefault("")
        book.copy(coverImage = name)
    },
)
