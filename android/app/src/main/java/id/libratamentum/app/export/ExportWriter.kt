package id.libratamentum.app.export

import android.content.Context
import android.net.Uri
import id.libratamentum.app.util.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Satu tempat untuk nama berkas, MIME, pembuatan byte, dan penulisan ke SAF. */
object ExportWriter {
    fun suggestedName(title: String, format: ExportFormat, archive: Boolean = false): String {
        val base = Text.slugify(title.ifBlank { "libratamentum" })
        return if (archive) "$base-gambar.zip" else "$base.${format.extension}"
    }

    fun mime(format: ExportFormat, archive: Boolean = false): String =
        if (archive) "application/zip" else format.mime

    fun build(
        context: Context,
        document: ExportDocument,
        format: ExportFormat,
        theme: ExportTheme,
        archive: Boolean = false,
        fontKey: String = ExportFonts.defaultKey(),
    ): ByteArray {
        if (format == ExportFormat.PNG) {
            val pages = ImageExport.pages(document, theme, ExportTypeface.of(context, fontKey))
            return if (archive || pages.size > 1) zipImages(pages) else pages.first()
        }
        return when (format) {
            ExportFormat.PDF -> PdfExport.bytes(document, theme, ExportTypeface.of(context, fontKey))
            ExportFormat.HTML -> MarkdownHtml.document(document).toByteArray(Charsets.UTF_8)
            ExportFormat.DOCX -> DocxExport.bytes(document)
            ExportFormat.EPUB -> EpubExport.bytes(document, ExportFonts.embed(context, fontKey))
            ExportFormat.MARKDOWN -> TextExport.markdown(document).toByteArray(Charsets.UTF_8)
            ExportFormat.TEXT -> TextExport.plain(document).toByteArray(Charsets.UTF_8)
            ExportFormat.PNG -> error("Format gambar ditangani di atas.")
        }
    }

    suspend fun save(
        context: Context,
        uri: Uri,
        document: ExportDocument,
        format: ExportFormat,
        theme: ExportTheme,
        archive: Boolean = false,
        fontKey: String = ExportFonts.defaultKey(),
    ): Result<Unit> = runCatching {
        val bytes = withContext(Dispatchers.Default) {
            build(context, document, format, theme, archive, fontKey)
        }
        withContext(Dispatchers.IO) {
            val stream = context.contentResolver.openOutputStream(uri)
                ?: error("Berkas tujuan tidak bisa dibuka.")
            stream.use { it.write(bytes) }
        }
    }

    private fun zipImages(pages: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            pages.forEachIndexed { index, bytes ->
                zip.putNextEntry(ZipEntry("gambar-${index + 1}.png"))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}

/** Format yang membawa bentuk huruf di dalam berkasnya. */
fun ExportFormat.usesFont(): Boolean =
    this == ExportFormat.PDF || this == ExportFormat.EPUB || this == ExportFormat.PNG
