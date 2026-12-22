package id.libratamentum.app.import

// Kontrak impor buku/naskah Android (tahap 0): batas, tipe draf, pembersihan judul,
// dan penyusun data buku dari hasil impor. Semua pembaca format memakai tipe di sini.

import id.libratamentum.app.data.AppData
import id.libratamentum.app.data.Book
import id.libratamentum.app.data.Chapter
import id.libratamentum.app.data.StyleSpan
import id.libratamentum.app.ui.editor.normalizeSpans

/** Batas ukuran dan jumlah, sama dengan `IMPORT_LIMITS` di web. */
object ImportLimits {
    const val TEXT_BYTES = 10 * 1024 * 1024
    const val PACKAGE_BYTES = 50 * 1024 * 1024
    const val IMAGE_BYTES = 20 * 1024 * 1024
    const val OCR_PAGES = 30
    const val ZIP_ENTRIES = 5_000
    const val ZIP_UNCOMPRESSED_BYTES = 200L * 1024 * 1024
    const val TEXT_CHARS = 5_000_000
    const val TITLE_CHARS = 120
    const val CHAPTER_TITLE_CHARS = 160
}

/** Galat impor dengan pesan yang aman ditampilkan langsung ke pengguna. */
class ImportException(message: String) : Exception(message)

data class ImportChapter(
    val title: String,
    val body: String,
    val spans: List<StyleSpan> = emptyList(),
)

/** Buku siap simpan: hanya judul, penulis, sampul opsional, dan daftar bab. */
data class ImportBookInput(
    val title: String,
    val author: String = "",
    val coverImage: ByteArray? = null,
    val coverSource: ByteArray? = null,
    val chapters: List<ImportChapter>,
)

data class ImportDraft(
    val format: String,
    val title: String,
    val author: String,
    val chapters: List<ImportChapter>,
    val coverImage: ByteArray? = null,
    val coverSource: ByteArray? = null,
    val warnings: List<String> = emptyList(),
    val fingerprint: String = "",
    val fileName: String = "",
    val fileBytes: Int = 0,
)

private val EXTENSION_FORMATS = mapOf(
    "pdf" to "pdf",
    "docx" to "docx",
    "epub" to "epub",
    "html" to "html",
    "htm" to "html",
    "md" to "markdown",
    "markdown" to "markdown",
    "txt" to "txt",
    "png" to "image",
    "jpg" to "image",
    "jpeg" to "image",
    "webp" to "image",
)

/** Nama berkas saja, tanpa folder, aman ditampilkan. */
fun importBaseName(fileName: String): String =
    fileName.substringAfterLast('/').substringAfterLast('\\').trim()

fun importFormatFromFilename(fileName: String): String? {
    val name = importBaseName(fileName)
    val dot = name.lastIndexOf('.')
    if (dot < 0) return null
    return EXTENSION_FORMATS[name.substring(dot + 1).lowercase()]
}

fun importMaxBytes(format: String): Int = when (format) {
    "txt", "markdown", "html" -> ImportLimits.TEXT_BYTES
    "image" -> ImportLimits.IMAGE_BYTES
    else -> ImportLimits.PACKAGE_BYTES
}

private fun squash(value: String): String = value.replace(Regex("\\s+"), " ").trim()

/** Judul buku usulan dari nama berkas, tanpa ekstensi dan tanpa garis bawah. */
fun importTitleFromFilename(fileName: String): String {
    val name = importBaseName(fileName)
    val base = if (name.contains('.')) name.substringBeforeLast('.') else name
    return cleanBookTitle(base.replace(Regex("_+"), " "))
}

fun cleanBookTitle(value: String, fallback: String = "Tanpa judul"): String {
    val clean = squash(value).take(ImportLimits.TITLE_CHARS).trim()
    return clean.ifEmpty { fallback }
}

fun cleanChapterTitle(value: String, fallback: String): String {
    val clean = squash(value).take(ImportLimits.CHAPTER_TITLE_CHARS).trim()
    return clean.ifEmpty { fallback }
}

/** Normalisasi satu bab: judul aman dan rentang gaya dipotong ke panjang teks. */
fun normalizeImportChapter(chapter: ImportChapter, index: Int): ImportChapter = ImportChapter(
    title = cleanChapterTitle(chapter.title, "Bab ${index + 1}"),
    body = chapter.body,
    spans = normalizeSpans(chapter.spans, chapter.body),
)

fun normalizeImportChapters(chapters: List<ImportChapter>): List<ImportChapter> =
    chapters.mapIndexed { index, chapter -> normalizeImportChapter(chapter, index) }

fun importTotalChars(chapters: List<ImportChapter>): Long =
    chapters.sumOf { it.body.length.toLong() }

fun assertImportHasContent(chapters: List<ImportChapter>) {
    if (chapters.isEmpty() || chapters.none { it.body.isNotBlank() }) {
        throw ImportException("Berkas kosong — tidak ada teks yang bisa diimpor.")
    }
}

fun assertImportTextBudget(chapters: List<ImportChapter>) {
    val total = importTotalChars(chapters)
    if (total > ImportLimits.TEXT_CHARS) {
        throw ImportException(
            "Teks hasil impor terlalu panjang ($total karakter, batas ${ImportLimits.TEXT_CHARS}).",
        )
    }
}

/** Susun draf impor siap pratinjau; menolak naskah kosong atau di atas batas. */
fun makeImportDraft(
    format: String,
    title: String,
    author: String,
    chapters: List<ImportChapter>,
    fileName: String,
    fileBytes: Int,
    fingerprint: String = "",
    coverImage: ByteArray? = null,
    coverSource: ByteArray? = null,
    warnings: List<String> = emptyList(),
): ImportDraft {
    val normalized = normalizeImportChapters(chapters)
    assertImportHasContent(normalized)
    assertImportTextBudget(normalized)
    return ImportDraft(
        format = format,
        title = cleanBookTitle(title, importTitleFromFilename(fileName)),
        author = squash(author),
        chapters = normalized,
        coverImage = coverImage,
        coverSource = coverSource,
        warnings = warnings,
        fingerprint = fingerprint,
        fileName = importBaseName(fileName),
        fileBytes = fileBytes,
    )
}

/**
 * Tambahkan buku hasil impor ke data: satu buku biasa, semua bab datar dengan
 * urutan 0..n-1, dan bab pertama jadi naskah terakhir. Statistik kata harian
 * tidak diubah karena impor bukan tulisan hari ini.
 */
fun buildImportedData(
    data: AppData,
    input: ImportBookInput,
    now: Long,
    bookId: String,
    chapterIds: List<String>,
): AppData {
    val chapters = normalizeImportChapters(input.chapters)
    assertImportHasContent(chapters)
    assertImportTextBudget(chapters)
    require(bookId.isNotBlank()) { "ID buku kosong." }
    require(chapterIds.size == chapters.size) { "Jumlah ID bab tidak cocok." }
    val book = Book(
        id = bookId,
        title = cleanBookTitle(input.title),
        author = input.author.trim(),
        tags = emptyList(),
        cover = 0,
        volumes = emptyList(),
        createdAt = now,
        updatedAt = now,
    )
    val added = chapters.mapIndexed { index, chapter ->
        Chapter(
            id = chapterIds[index],
            bookId = bookId,
            volumeId = null,
            title = chapter.title,
            body = chapter.body,
            markdown = false,
            spans = chapter.spans,
            order = index,
            createdAt = now,
            updatedAt = now,
            deletedAt = null,
        )
    }
    return data.copy(
        books = data.books + book,
        chapters = data.chapters + added,
        settings = data.settings.copy(lastDocId = added.first().id),
    )
}
