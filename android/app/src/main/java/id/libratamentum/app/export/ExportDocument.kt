package id.libratamentum.app.export

import id.libratamentum.app.util.Text

/** Satu bab di dalam dokumen ekspor. */
data class ExportSection(
    val title: String,
    val markdown: String,
    val markdownEnabled: Boolean = true,
)

/**
 * Isi yang diekspor: judul, penulis, dan daftar bab berurutan.
 * Bab tunggal dipakai layar Editor; beberapa bab dipakai Buku dan Pustaka.
 */
data class ExportDocument(
    val title: String,
    val author: String = "Libratamentum",
    val sections: List<ExportSection>,
    /** Sampul halaman pertama. Buku memakainya; bab tunggal dan pustaka tidak. */
    val cover: ExportCover? = null,
) {
    val wordCount: Int
        get() = sections.sumOf { Text.wordCount(it.markdown) }

    val isSingle: Boolean
        get() = sections.size == 1
}
