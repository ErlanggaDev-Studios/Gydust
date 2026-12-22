package id.libratamentum.app.import

// Pembaca PDF Android: teks diambil dengan PdfBox-Android (Apache-2.0) dan
// sampul dirender dari halaman pertama dengan PdfRenderer (Android 8+).
// Hanya PDF berlapis teks yang didukung; PDF pindai dan berkata sandi ditolak.

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.io.File

/** Susun draf impor dari teks per halaman PDF (logika murni, diuji di JVM). */
fun buildPdfImportDraft(
    pages: List<String>,
    title: String,
    author: String,
    cover: ByteArray?,
    fileName: String,
    fileBytes: Int,
    fingerprint: String,
): ImportDraft {
    if (pages.none { it.isNotBlank() }) {
        throw ImportException(
            "PDF tidak memiliki lapisan teks (kemungkinan hasil pindai). Impor sebagai gambar untuk OCR.",
        )
    }
    val fallbackTitle = importTitleFromFilename(fileName)
    val bookTitle = title.trim().ifEmpty { fallbackTitle }
    val sections = mutableListOf<Pair<String, MutableList<String>>>()
    var current: Pair<String, MutableList<String>>? = null
    for (page in pages) {
        for (raw in page.replace(Regex("\\r\\n?"), "\n").split('\n')) {
            val line = raw.replace(Regex("\\s+$"), "")
            if (line.isBlank()) continue
            val heading = looksLikeImportHeading(line)
            if (heading != null) {
                current?.let { sections += it }
                current = heading to mutableListOf()
                continue
            }
            val active = current ?: ("" to mutableListOf<String>()).also { current = it }
            active.second += line
        }
    }
    current?.let { sections += it }
    val filled = sections.filter { it.second.isNotEmpty() || it.first.isNotEmpty() }
    val rawChapters = filled.mapIndexed { index, (sectionTitle, lines) ->
        RawImportChapter(
            title = sectionTitle.ifEmpty { if (filled.size == 1) bookTitle else "Bab ${index + 1}" },
            lines = lines.map { plainImportLine(it.trim()) }.toMutableList(),
        )
    }
    return makeImportDraft(
        format = "pdf",
        title = bookTitle,
        author = author.trim(),
        chapters = chaptersFromImportLines(rawChapters),
        fileName = fileName,
        fileBytes = fileBytes,
        fingerprint = fingerprint,
        coverImage = cover,
        coverSource = cover,
        warnings = listOf("PDF hanya mengimpor teks dan paragraf; gambar, grafik, dan tata letak kolom tidak dipertahankan."),
    )
}

private val PDF_HEADING_NUMBERED = Regex("^(BAB|BAGIAN|CHAPTER|PART)\\s+([0-9]+|[IVXLCDM]+|[A-Za-z]+)\\b.*$", RegexOption.IGNORE_CASE)
private val PDF_HEADING_PART = Regex("^(PROLOG|EPILOG)\\b.*$", RegexOption.IGNORE_CASE)

private fun looksLikeImportHeading(line: String): String? {
    val text = line.trim()
    if (text.isEmpty() || text.length > 80) return null
    if (PDF_HEADING_NUMBERED.matches(text) || PDF_HEADING_PART.matches(text)) return text
    return null
}

private fun renderPdfCover(context: Context, bytes: ByteArray): ByteArray? {
    val temp = File(context.cacheDir, "import-cover.pdf")
    return try {
        temp.writeBytes(bytes)
        val descriptor = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            val renderer = PdfRenderer(descriptor)
            try {
                if (renderer.pageCount <= 0) return null
                val page = renderer.openPage(0)
                try {
                    val width = 600
                    val height = (width.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val out = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    bitmap.recycle()
                    out.toByteArray()
                } finally {
                    page.close()
                }
            } finally {
                renderer.close()
            }
        } finally {
            descriptor.close()
        }
    } catch (_: Exception) {
        null
    } finally {
        runCatching { temp.delete() }
    }
}

fun readPdfImport(
    bytes: ByteArray,
    fileName: String,
    fingerprint: String,
    context: Context? = null,
): ImportDraft {
    val document = try {
        PDDocument.load(bytes)
    } catch (_: InvalidPasswordException) {
        throw ImportException("PDF berkata sandi atau terenkripsi tidak didukung.")
    } catch (_: Exception) {
        throw ImportException("PDF rusak atau tidak bisa dibaca.")
    }
    try {
        if (document.numberOfPages <= 0) throw ImportException("PDF tidak memiliki halaman.")
        val info = document.documentInformation
        val title = info?.title?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        val author = info?.author?.trim().orEmpty()
        val pages = mutableListOf<String>()
        try {
            val stripper = PDFTextStripper()
            for (number in 1..document.numberOfPages) {
                stripper.startPage = number
                stripper.endPage = number
                pages += stripper.getText(document)
            }
        } catch (_: Exception) {
            throw ImportException("Teks PDF tidak bisa dibaca.")
        }
        val cover = if (context != null) renderPdfCover(context, bytes) else null
        return buildPdfImportDraft(
            pages = pages,
            title = title,
            author = author,
            cover = cover,
            fileName = fileName,
            fileBytes = bytes.size,
            fingerprint = fingerprint,
        )
    } finally {
        runCatching { document.close() }
    }
}
