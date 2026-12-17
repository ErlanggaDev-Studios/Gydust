package id.libratamentum.app.export

/** Format berkas yang bisa dipilih di lembar ekspor. */
enum class ExportFormat(
    val label: String,
    val detail: String,
    val extension: String,
    val mime: String,
) {
    PDF(
        label = "PDF",
        detail = "Halaman A4 dengan nomor halaman, siap cetak",
        extension = "pdf",
        mime = "application/pdf",
    ),
    DOCX(
        label = "Word (DOCX)",
        detail = "Dokumen yang bisa disunting di Word atau LibreOffice",
        extension = "docx",
        mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    ),
    EPUB(
        label = "EPUB",
        detail = "Buku digital untuk pembaca e-book",
        extension = "epub",
        mime = "application/epub+zip",
    ),
    HTML(
        label = "HTML",
        detail = "Satu halaman web mandiri, bisa dibuka di peramban",
        extension = "html",
        mime = "text/html",
    ),
    PNG(
        label = "Gambar",
        detail = "Satu gambar panjang; gambar dipisah bila naskah sangat panjang",
        extension = "png",
        mime = "image/png",
    ),
    MARKDOWN(
        label = "Markdown",
        detail = "Teks dengan penanda ** dan #",
        extension = "md",
        mime = "text/markdown",
    ),
    TEXT(
        label = "Teks polos",
        detail = "Tanpa penanda, mudah ditempel di tempat lain",
        extension = "txt",
        mime = "text/plain",
    ),
}

/** Warna ARGB yang dipakai renderer gambar dan PDF. */
data class ExportTheme(
    val bg: Int,
    val surface: Int,
    val ink: Int,
    val muted: Int,
    val accent: Int,
    val accentSoft: Int,
    val border: Int,
)
