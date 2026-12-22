package id.libratamentum.app.import

// Impor gambar Android dengan OCR lokal ML Kit Text Recognition v2 (model Latin
// dibundel di APK, gratis, tanpa jaringan). Tidak ada gambar yang dikirim keluar.

import android.content.Context
import android.graphics.BitmapFactory
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

fun assertImageMagic(bytes: ByteArray) {
    fun at(index: Int): Int = if (index < bytes.size) bytes[index].toInt() and 0xFF else -1
    val png = bytes.size >= 8 && at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47
    val jpeg = bytes.size >= 3 && at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF
    val webp = bytes.size >= 12 && at(0) == 0x52 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x46 &&
        at(8) == 0x57 && at(9) == 0x45 && at(10) == 0x42 && at(11) == 0x50
    if (!png && !jpeg && !webp) {
        throw ImportException("Berkas gambar rusak atau bukan PNG/JPG/WebP.")
    }
}

private val OCR_HEADING_NUMBERED = Regex("^(BAB|BAGIAN|CHAPTER|PART)\\s+([0-9]+|[IVXLCDM]+|[A-Za-z]+)\\b.*$", RegexOption.IGNORE_CASE)
private val OCR_HEADING_PART = Regex("^(PROLOG|EPILOG)\\b.*$", RegexOption.IGNORE_CASE)

private fun looksLikeOcrHeading(line: String): String? {
    val text = line.trim()
    if (text.isEmpty() || text.length > 80) return null
    if (OCR_HEADING_NUMBERED.matches(text) || OCR_HEADING_PART.matches(text)) return text
    return null
}

/** Susun draf impor dari teks hasil OCR per gambar (logika murni, diuji di JVM). */
fun buildOcrImportDraft(
    pages: List<String>,
    title: String,
    fileName: String,
    fileBytes: Int,
    fingerprint: String,
): ImportDraft {
    if (pages.none { it.isNotBlank() }) {
        throw ImportException("Teks tidak ditemukan pada gambar. Coba gambar yang lebih jelas atau lebih dekat.")
    }
    val fallbackTitle = importTitleFromFilename(fileName)
    val bookTitle = title.trim().ifEmpty { fallbackTitle }.ifEmpty { "Hasil OCR" }
    val sections = mutableListOf<Pair<String, MutableList<String>>>()
    var current: Pair<String, MutableList<String>>? = null
    for (page in pages) {
        for (raw in page.replace(Regex("\\r\\n?"), "\n").split('\n')) {
            val line = raw.replace(Regex("\\s+$"), "")
            if (line.isBlank()) continue
            val heading = looksLikeOcrHeading(line)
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
        format = "image",
        title = bookTitle,
        author = "",
        chapters = chaptersFromImportLines(rawChapters),
        fileName = fileName,
        fileBytes = fileBytes,
        fingerprint = fingerprint,
        warnings = listOf(
            "Teks dibaca dengan OCR lokal. Periksa ejaan; tulisan tangan, aksara non-Latin, dan gambar buram tidak dikenali.",
        ),
    )
}

private fun recognizeImage(context: Context, bytes: ByteArray): String {
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        ?: throw ImportException("Berkas gambar rusak atau bukan PNG/JPG/WebP.")
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    return try {
        val image = InputImage.fromBitmap(bitmap, 0)
        Tasks.await(recognizer.process(image)).text
    } catch (error: ImportException) {
        throw error
    } catch (_: Exception) {
        throw ImportException("OCR gagal dijalankan. Coba gambar lain.")
    } finally {
        runCatching { recognizer.close() }
        runCatching { bitmap.recycle() }
    }
}

/** Baca satu gambar menjadi draf impor; hanya teks polos tanpa gaya. */
fun readImageImport(context: Context, bytes: ByteArray, fileName: String, fingerprint: String): ImportDraft {
    assertImageMagic(bytes)
    val text = recognizeImage(context, bytes)
    return buildOcrImportDraft(
        pages = listOf(text),
        title = importTitleFromFilename(fileName),
        fileName = fileName,
        fileBytes = bytes.size,
        fingerprint = fingerprint,
    )
}

/** Baca beberapa gambar (maks. 30) sebagai satu buku; tiap gambar jadi halaman OCR. */
fun readImagesImport(
    context: Context,
    files: List<Pair<String, ByteArray>>,
    fingerprint: String,
): ImportDraft {
    if (files.isEmpty()) throw ImportException("Tidak ada gambar yang dipilih.")
    if (files.size > ImportLimits.OCR_PAGES) {
        throw ImportException("Terlalu banyak gambar (maksimal ${ImportLimits.OCR_PAGES} gambar per impor).")
    }
    val pages = mutableListOf<String>()
    var totalBytes = 0
    for ((_, bytes) in files) {
        assertImageMagic(bytes)
        totalBytes += bytes.size
        pages += recognizeImage(context, bytes)
    }
    return buildOcrImportDraft(
        pages = pages,
        title = importTitleFromFilename(files.first().first),
        fileName = files.first().first,
        fileBytes = totalBytes,
        fingerprint = fingerprint,
    )
}
