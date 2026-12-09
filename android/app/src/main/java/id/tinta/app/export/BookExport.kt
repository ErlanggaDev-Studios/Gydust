package id.tinta.app.export

import id.tinta.app.data.AppData
import id.tinta.app.data.Book
import id.tinta.app.data.Chapter

/** Menyusun [ExportDocument] dari data aplikasi. */
object BookExport {
    fun chapter(chapter: Chapter): ExportDocument {
        val title = chapter.title.ifBlank { "Tanpa judul" }
        return ExportDocument(
            title = title,
            sections = listOf(
                ExportSection(
                    title = title,
                    markdown = chapter.body,
                    markdownEnabled = chapter.markdown,
                )
            ),
        )
    }

    fun book(book: Book, chapters: List<Chapter>): ExportDocument {
        val ordered = orderedChapters(book, chapters)
        val sections = ordered.mapIndexed { index, chapter ->
            ExportSection(
                title = chapter.title.ifBlank { "Bab ${index + 1}" },
                markdown = chapter.body,
                markdownEnabled = chapter.markdown,
            )
        }
        return ExportDocument(
            title = book.title.ifBlank { "Tanpa judul" },
            sections = sections,
        )
    }

    fun library(data: AppData): ExportDocument {
        val sections = data.books.flatMap { book ->
            orderedChapters(book, data.chapters).map { chapter ->
                ExportSection(
                    title = "${book.title} — ${chapter.title.ifBlank { "Tanpa judul" }}",
                    markdown = chapter.body,
                    markdownEnabled = chapter.markdown,
                )
            }
        }
        return ExportDocument(title = "Pustaka Tinta", sections = sections)
    }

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
