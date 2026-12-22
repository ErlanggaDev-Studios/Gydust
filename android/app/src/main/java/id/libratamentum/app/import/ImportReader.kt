package id.libratamentum.app.import

// Titik masuk pembaca impor Android: pilih pembaca sesuai format berkas.
// Tahap 1 mendukung TXT, Markdown, dan HTML; format lain menyusul.

import android.content.Context
import java.security.MessageDigest

/** SHA-256 heksadesimal dari isi berkas, untuk mencegah impor ganda. */
fun importFingerprint(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
}

private fun checkImportSize(format: String, bytes: ByteArray) {
    val limit = importMaxBytes(format)
    if (bytes.size > limit) {
        val mb = limit / (1024 * 1024)
        throw ImportException("Berkas terlalu besar untuk diimpor (batas $mb MB untuk format ini).")
    }
}

/** Baca satu berkas menjadi draf impor. Melempar [ImportException] bila gagal. */
fun readImport(
    fileName: String,
    bytes: ByteArray,
    fingerprint: String = "",
    context: Context? = null,
): ImportDraft {
    val format = importFormatFromFilename(fileName)
        ?: throw ImportException("Format berkas tidak didukung. Pakai PDF, DOCX, EPUB, HTML, Markdown, TXT, atau gambar PNG/JPG/WebP.")
    if (bytes.isEmpty()) throw ImportException("Berkas kosong (0 byte).")
    checkImportSize(format, bytes)
    val print = fingerprint.ifEmpty { importFingerprint(bytes) }
    val lower = importBaseName(fileName).lowercase()
    return when (format) {
        "txt", "markdown", "html" -> {
            val text = decodeImportText(bytes)
            if (text.isBlank()) throw ImportException("Berkas teks kosong.")
            when {
                lower.endsWith(".html") || lower.endsWith(".htm") -> readHtmlImport(text, fileName, bytes.size, print)
                lower.endsWith(".md") || lower.endsWith(".markdown") -> readMarkdownImport(text, fileName, bytes.size, print)
                else -> readTxtImport(text, fileName, bytes.size, print)
            }
        }
        "docx" -> readDocxImport(bytes, fileName, print)
        "epub" -> readEpubImport(bytes, fileName, print)
        "pdf" -> readPdfImport(bytes, fileName, print, context)
        "image" -> {
            val appContext = context ?: throw ImportException("OCR gambar membutuhkan konteks aplikasi.")
            readImageImport(appContext, bytes, fileName, print)
        }
        else -> throw ImportException("Format ${format.uppercase()} belum didukung.")
    }
}
