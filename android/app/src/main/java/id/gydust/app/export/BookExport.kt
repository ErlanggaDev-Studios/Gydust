package id.gydust.app.export

import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import id.gydust.app.data.AppData
import id.gydust.app.data.Book
import id.gydust.app.data.Chapter
import id.gydust.app.ui.theme.CoverGradients
import id.gydust.app.util.Text

/** Menyusun [ExportDocument] dari data aplikasi. */
object BookExport {
    fun chapter(chapter: Chapter): ExportDocument {
        val title = chapter.title.ifBlank { "Tanpa judul" }
        return ExportDocument(
            title = title,
            sections = listOf(section(title, chapter)),
        )
    }

    fun book(book: Book, chapters: List<Chapter>): ExportDocument {
        val ordered = orderedChapters(book, chapters)
        val sections = ordered.mapIndexed { index, chapter ->
            section(chapter.title.ifBlank { "Bab ${index + 1}" }, chapter)
        }
        val author = ExportCoverStore.author ?: "Tanpa penulis"
        return ExportDocument(
            title = book.title.ifBlank { "Tanpa judul" },
            author = author,
            sections = sections,
            cover = cover(book, author),
        )
    }

    fun library(data: AppData): ExportDocument {
        val sections = data.books.filter { it.deletedAt == null }.flatMap { book ->
            orderedChapters(book, data.chapters).map { chapter ->
                section("${book.title} — ${chapter.title.ifBlank { "Tanpa judul" }}", chapter)
            }
        }
        return ExportDocument(title = "Pustaka Gydust", sections = sections)
    }

    /**
     * Sampul buku untuk ekspor. Gambar diisi lewat [ExportCoverStore] oleh
     * lembar ekspor, karena penyusunan dokumen tidak memegang Context.
     */
    fun cover(book: Book, author: String): ExportCover {
        val gradient = CoverGradients[Math.floorMod(book.cover, CoverGradients.size)]
        return ExportCover(
            title = book.title.ifBlank { "Tanpa judul" },
            author = author,
            colorTop = gradient.first().toArgb(),
            colorBottom = gradient.last().toArgb(),
            ink = Color.WHITE,
            image = ExportCoverStore.image?.takeIf { it.isNotEmpty() },
        )
    }

    /** Naskah disimpan sebagai teks murni; Markdown dibentuk hanya untuk ekspor. */
    private fun section(title: String, chapter: Chapter): ExportSection =
        ExportSection(
            title = title,
            markdown = richToMarkdown(chapter.body, chapter.spans),
            markdownEnabled = true,
        )

    /** Urut sesuai bagian, lalu bab tanpa bagian. Bab di sampah tidak ikut. */
    fun orderedChapters(book: Book, chapters: List<Chapter>): List<Chapter> {
        val live = chapters.filter { it.bookId == book.id && it.deletedAt == null }
        val grouped = book.volumes.flatMap { volume ->
            live.filter { it.volumeId == volume.id }.sortedBy { it.order }
        }
        val loose = live
            .filter { chapter -> book.volumes.none { it.id == chapter.volumeId } }
            .sortedBy { it.order }
        return grouped + loose
    }
}
