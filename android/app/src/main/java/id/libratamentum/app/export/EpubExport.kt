package id.libratamentum.app.export

import id.libratamentum.app.util.Text
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * EPUB 3 minimal tanpa library.
 *
 * Struktur: mimetype (tersimpan, tanpa kompresi), META-INF/container.xml,
 * OEBPS/content.opf, OEBPS/nav.xhtml, OEBPS/style.css, dan satu xhtml per bab.
 */
object EpubExport {
    fun bytes(document: ExportDocument, font: ByteArray? = null): ByteArray {
        // EPUB wajib punya minimal satu bab di spine dan satu butir di daftar isi.
        val sections = document.sections.ifEmpty {
            listOf(ExportSection(document.title.ifBlank { "Tanpa judul" }, ""))
        }
        // Sampul dirender sekali saja; EPUB menyimpan versi kecilnya.
        val cover = document.cover?.let { data ->
            CoverRender.image(data.image)?.let { bitmap ->
                val jpeg = CoverRender.jpeg(bitmap, 600)
                bitmap.recycle()
                CoverImage(data, jpeg)
            }
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val mime = "application/epub+zip".toByteArray(Charsets.UTF_8)
            val entry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mime.size.toLong()
                compressedSize = mime.size.toLong()
                crc = CRC32().apply { update(mime) }.value
            }
            zip.putNextEntry(entry)
            zip.write(mime)
            zip.closeEntry()

            put(zip, "META-INF/container.xml", container())
            put(zip, "OEBPS/content.opf", contentOpf(document, sections, font != null, cover != null))
            put(zip, "OEBPS/nav.xhtml", nav(sections))
            if (cover != null) putBytes(zip, "OEBPS/images/cover.jpg", cover.jpeg)
            if (font != null) putBytes(zip, "OEBPS/fonts/libratamentum.ttf", font)
            put(zip, "OEBPS/style.css", style(font != null))
            sections.forEachIndexed { index, section ->
                val repeatedTitle = sections.size == 1 && section.title == document.title
                put(
                zip,
                "OEBPS/text/s${index + 1}.xhtml",
                chapterXhtml(document, section, repeatedTitle, index == 0),
            )
            }
        }
        return out.toByteArray()
    }

    private data class CoverImage(val cover: ExportCover, val jpeg: ByteArray)

    private fun put(zip: ZipOutputStream, name: String, text: String) =
        putBytes(zip, name, text.toByteArray(Charsets.UTF_8))

    private fun putBytes(zip: ZipOutputStream, name: String, bytes: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun container(): String = """
        <?xml version="1.0" encoding="UTF-8"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
        <rootfiles>
        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
        </rootfiles>
        </container>
    """.trimIndent()

    private fun contentOpf(
        document: ExportDocument,
        sections: List<ExportSection>,
        hasFont: Boolean,
        hasCover: Boolean,
    ): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"pub-id\" xml:lang=\"id\">\n")
        append("<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">\n")
        append("<dc:identifier id=\"pub-id\">urn:uuid:")
        append(UUID.nameUUIDFromBytes((document.title + document.sections.size).toByteArray(Charsets.UTF_8)))
        append("</dc:identifier>\n")
        append("<dc:title>").append(Text.escapeHtml(document.title.ifBlank { "Tanpa judul" })).append("</dc:title>\n")
        append("<dc:language>id</dc:language>\n")
        append("<dc:creator>").append(Text.escapeHtml(document.author)).append("</dc:creator>\n")
        append("<meta property=\"dcterms:modified\">").append(modified()).append("</meta>\n")
        append("</metadata>\n")
        append("<manifest>\n")
        append("<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>\n")
        append("<item id=\"css\" href=\"style.css\" media-type=\"text/css\"/>\n")
        if (hasFont) {
            append("<item id=\"font\" href=\"fonts/libratamentum.ttf\" media-type=\"font/ttf\"/>\n")
        }
        if (hasCover) {
            append("<item id=\"cover-image\" href=\"images/cover.jpg\" media-type=\"image/jpeg\" properties=\"cover-image\"/>\n")
        }
        for (index in sections.indices) {
            append("<item id=\"ch").append(index + 1).append("\" href=\"text/s").append(index + 1)
            append(".xhtml\" media-type=\"application/xhtml+xml\"/>\n")
        }
        append("</manifest>\n")
        append("<spine>\n")
        for (index in sections.indices) {
            append("<itemref idref=\"ch").append(index + 1).append("\"/>\n")
        }
        append("</spine>\n")
        append("</package>\n")
    }

    private fun nav(sections: List<ExportSection>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<!DOCTYPE html>\n")
        append("<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\" xml:lang=\"id\">\n")
        append("<head><meta charset=\"utf-8\"/><title>Daftar isi</title>")
        append("<link rel=\"stylesheet\" type=\"text/css\" href=\"style.css\"/></head>\n")
        append("<body>\n<nav epub:type=\"toc\" id=\"toc\">\n<h1>Daftar isi</h1>\n<ol>\n")
        sections.forEachIndexed { index, section ->
            append("<li><a href=\"text/s").append(index + 1).append(".xhtml\">")
            append(Text.escapeHtml(section.title.ifBlank { "Bab ${index + 1}" }))
            append("</a></li>\n")
        }
        append("</ol>\n</nav>\n</body>\n</html>\n")
    }

    private fun chapterXhtml(
        document: ExportDocument,
        section: ExportSection,
        repeatedTitle: Boolean,
        first: Boolean,
    ): String {
        val title = section.title.ifBlank { "Tanpa judul" }
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<!DOCTYPE html>\n")
            append("<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\" xml:lang=\"id\">\n")
            append("<head><meta charset=\"utf-8\"/><title>").append(Text.escapeHtml(title)).append("</title>")
            append("<link rel=\"stylesheet\" type=\"text/css\" href=\"../style.css\"/></head>\n")
            append("<body>\n<section epub:type=\"chapter\">\n")
            if (!repeatedTitle) {
                append("<h1>").append(Text.escapeHtml(title)).append("</h1>\n")
            } else {
                append("<h1>").append(Text.escapeHtml(document.title.ifBlank { title })).append("</h1>\n")
            }
            // Penulis dicetak di halaman pertama supaya langsung terlihat saat membuka EPUB.
            if (first) {
                append("<p class=\"byline\">").append(Text.escapeHtml(document.author)).append("</p>\n")
            }
            append(MarkdownHtml.bodyHtml(MarkdownHtml.blocks(section.markdown)))
            append("</section>\n</body>\n</html>\n")
        }
    }

    private fun style(embedded: Boolean): String {
        val family = if (embedded) "'LibratamentumFont',Georgia,serif" else "Georgia,\"Times New Roman\",serif"
        // Font sisipan hanya punya satu bobot normal. Tanpa penjaga ini, pembaca
        // e-book membuat tebal tiruan pada heading dan <strong> sehingga huruf tampak dobel.
        val face = if (embedded) {
            "@font-face{font-family:'LibratamentumFont';src:url('fonts/libratamentum.ttf');font-weight:400;font-style:normal;}\n"
        } else {
            ""
        }
        val guard = if (embedded) "font-weight:400;font-synthesis:none;-webkit-font-synthesis:none;" else ""
        val boldGuard = if (embedded) {
            "h1,h2,h3,h4,strong,b{font-weight:400;font-synthesis:none;-webkit-font-synthesis:none;}\n"
        } else {
            ""
        }
        return face + """
        body{font-family:$family;${guard}line-height:1.7;margin:0;padding:1.4em;color:#241f18;}
        h1{font-size:1.7em;line-height:1.25;margin:0 0 .4em;}
        .byline{font-style:italic;color:#5a5142;margin:0 0 1.6em;}
        h2{font-size:1.35em;margin:1.6em 0 .6em;}
        h3{font-size:1.15em;margin:1.3em 0 .5em;}
        p{margin:0 0 .85em;}
        blockquote{margin:1em 0;padding-left:1em;border-left:3px solid #1f6b5a;color:#5a5142;font-style:italic;}
        code{font-family:monospace;font-size:.92em;background:#e3eee8;padding:.05em .25em;}
        hr{border:0;border-top:1px solid #cfc4b1;margin:1.5em 0;}
        ul,ol{padding-left:1.3em;}
    """.trimIndent() + boldGuard
    }

    private fun modified(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }
}
