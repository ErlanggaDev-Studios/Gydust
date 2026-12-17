package id.libratamentum.app.export

import id.libratamentum.app.util.Text
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * DOCX minimal tanpa library.
 *
 * Isi paket: [Content_Types].xml, rels, styles.xml, dan document.xml.
 * Format paragraf memakai gaya bawaan Word (Title, Heading1-3, Body, Quote, List)
 * supaya dokumen tetap rapi saat disunting.
 */
object DocxExport {
    fun bytes(document: ExportDocument): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            put(zip, "[Content_Types].xml", contentTypes())
            put(zip, "_rels/.rels", rootRels())
            put(zip, "word/_rels/document.xml.rels", documentRels())
            put(zip, "word/styles.xml", styles())
            // Gambar sampul disimpan sebagai berkas terpisah; word/document.xml menautkannya.
            val cover = document.cover?.image
                ?.let { bytes -> CoverRender.image(bytes) }
                ?.let { bitmap -> CoverRender.jpeg(bitmap, 900).also { bitmap.recycle() } }
            put(zip, "word/document.xml", documentXml(document, cover != null))
            if (cover != null) {
                zip.putNextEntry(ZipEntry("word/media/cover.jpg"))
                zip.write(cover)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun put(zip: ZipOutputStream, name: String, text: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun documentXml(document: ExportDocument, hasCover: Boolean): String {
        val out = StringBuilder()
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        out.append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"")
        out.append(" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><w:body>")
        if (hasCover) out.append(coverParagraph(document))
        out.append(paragraph("Title", null, run(Text.escapeHtml(document.title.ifBlank { "Tanpa judul" }), bold = true)))
        out.append(
            "<w:p><w:pPr><w:pStyle w:val=\"Byline\"/></w:pPr><w:r><w:rPr><w:i/></w:rPr>" +
                "<w:t xml:space=\"preserve\">${Text.escapeHtml(document.author)}</w:t></w:r></w:p>"
        )
        for (section in document.sections) {
            val repeatedTitle = document.sections.size == 1 && section.title == document.title
            if (!repeatedTitle && section.title.isNotBlank()) {
                out.append(paragraph("Heading1", null, run(Text.escapeHtml(section.title))))
            }
            for (block in MarkdownHtml.blocks(section)) {
                out.append(blockXml(block))
            }
        }
        // Sampul memakai halaman sendiri; garis halaman memaksa pindah halaman.
        if (hasCover) {
            out.append("<w:p><w:pPr><w:pBdr><w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"1\" ")
            out.append("w:color=\"FFFFFF\"/></w:pBdr></w:pPr><w:r><w:br w:type=\"page\"/></w:r></w:p>")
        }
        out.append(
            "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/>" +
                "<w:pgMar w:top=\"1418\" w:right=\"1418\" w:bottom=\"1418\" w:left=\"1418\" " +
                "w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/></w:sectPr>"
        )
        out.append("</w:body></w:document>")
        return out.toString()
    }

    /** Bingkai gambar sampul setinggi halaman teks A4 (lebar 16 cm). */
    private fun coverParagraph(document: ExportDocument): String {
        val height = 5121150L
        return "<w:p><w:pPr><w:jc w:val=\"center\"/><w:spacing w:after=\"0\"/></w:pPr><w:r><w:drawing>" +
            "<wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\" " +
            "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\">" +
            "<wp:extent cx=\"6042186\" cy=\"$height\"/><wp:docPr id=\"1\" name=\"Sampul\"/>" +
            "<a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">" +
            "<a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
            "<pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
            "<pic:nvPicPr><pic:cNvPr id=\"0\" name=\"cover.jpg\"/><pic:cNvPicPr/></pic:nvPicPr>" +
            "<pic:blipFill><a:blip r:embed=\"rIdCover\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>" +
            "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"6042186\" cy=\"$height\"/></a:xfrm>" +
            "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>" +
            "</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"
    }

    private fun blockXml(block: MdBlock): String = when (block) {
        is MdBlock.Heading -> paragraph(
            style = "Heading${block.level.coerceIn(1, 3)}",
            marker = null,
            runs = runXml(MarkdownHtml.runs(block.text)),
        )
        is MdBlock.Paragraph -> {
            val runs = if (block.literal) run(Text.escapeHtml(block.text)) else runXml(MarkdownHtml.runs(block.text))
            paragraph("Body", null, runs)
        }
        is MdBlock.Quote -> paragraph("Quote", null, runXml(MarkdownHtml.runs(block.text)))
        MdBlock.Rule -> "<w:p><w:pPr><w:pBdr><w:bottom w:val=\"single\" w:sz=\"6\" " +
            "w:space=\"1\" w:color=\"B9AE9C\"/></w:pBdr></w:pPr></w:p>"
        is MdBlock.Bullet -> paragraph(
            style = "List",
            marker = if (block.ordered) "${block.number}." else "•",
            runs = runXml(MarkdownHtml.runs(block.text)),
        )
    }

    private fun paragraph(style: String, marker: String?, runs: String): String {
        val prefix = if (marker.isNullOrEmpty()) "" else
            "<w:r><w:t xml:space=\"preserve\">${Text.escapeHtml(marker)} </w:t></w:r>"
        return "<w:p><w:pPr><w:pStyle w:val=\"$style\"/></w:pPr>$prefix$runs</w:p>"
    }

    private fun run(text: String, bold: Boolean = false): String =
        "<w:r>" + (if (bold) "<w:rPr><w:b/></w:rPr>" else "") +
            "<w:t xml:space=\"preserve\">$text</w:t></w:r>"

    private fun runXml(runs: List<InlineRun>): String = buildString {
        for (item in runs) {
            if (item.text.isEmpty()) continue
            append("<w:r>")
            val props = buildString {
                if (item.bold) append("<w:b/>")
                if (item.italic) append("<w:i/>")
                if (item.strike) append("<w:strike/>")
                if (item.code) append("<w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\"/>")
            }
            if (props.isNotEmpty()) append("<w:rPr>").append(props).append("</w:rPr>")
            append("<w:t xml:space=\"preserve\">")
            append(Text.escapeHtml(item.text))
            append("</w:t></w:r>")
        }
    }

    private fun contentTypes(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
        <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
        <Default Extension="xml" ContentType="application/xml"/>
        <Default Extension="jpg" ContentType="image/jpeg"/>
        <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
        <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
        </Types>
    """.trimIndent()

    private fun rootRels(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
        <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
        </Relationships>
    """.trimIndent()

    private fun documentRels(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
        <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
        <Relationship Id="rIdCover" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/cover.jpg"/>
        </Relationships>
    """.trimIndent()

    private fun styles(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
        <w:docDefaults>
        <w:rPrDefault><w:rPr><w:rFonts w:ascii="Georgia" w:hAnsi="Georgia"/><w:sz w:val="24"/><w:szCs w:val="24"/></w:rPr></w:rPrDefault>
        <w:pPrDefault><w:pPr><w:spacing w:after="160" w:line="300" w:lineRule="auto"/></w:pPr></w:pPrDefault>
        </w:docDefaults>
        <w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:qFormat/></w:style>
        <w:style w:type="paragraph" w:styleId="Byline"><w:name w:val="Byline"/><w:basedOn w:val="Normal"/><w:next w:val="Body"/>\n        <w:pPr><w:spacing w:after="360"/></w:pPr><w:rPr><w:i/><w:color w:val="6B6154"/><w:sz w:val="26"/></w:rPr></w:style>\n        <w:style w:type="paragraph" w:styleId="Body"><w:name w:val="Body Text"/><w:basedOn w:val="Normal"/><w:qFormat/></w:style>
        <w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:next w:val="Body"/><w:qFormat/>
        <w:pPr><w:spacing w:before="240" w:after="240"/></w:pPr><w:rPr><w:b/><w:sz w:val="56"/><w:szCs w:val="56"/></w:rPr></w:style>
        <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:next w:val="Body"/><w:qFormat/>
        <w:pPr><w:keepNext/><w:spacing w:before="360" w:after="120"/><w:outlineLvl w:val="0"/></w:pPr><w:rPr><w:b/><w:sz w:val="36"/><w:szCs w:val="36"/></w:rPr></w:style>
        <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/><w:next w:val="Body"/><w:qFormat/>
        <w:pPr><w:keepNext/><w:spacing w:before="240" w:after="80"/><w:outlineLvl w:val="1"/></w:pPr><w:rPr><w:b/><w:sz w:val="30"/><w:szCs w:val="30"/></w:rPr></w:style>
        <w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:basedOn w:val="Normal"/><w:next w:val="Body"/><w:qFormat/>
        <w:pPr><w:keepNext/><w:spacing w:before="200" w:after="60"/><w:outlineLvl w:val="2"/></w:pPr><w:rPr><w:b/><w:sz w:val="26"/><w:szCs w:val="26"/></w:rPr></w:style>
        <w:style w:type="paragraph" w:styleId="Quote"><w:name w:val="Quote"/><w:basedOn w:val="Normal"/><w:next w:val="Body"/>
        <w:pPr><w:ind w:left="420"/><w:spacing w:before="120" w:after="120"/></w:pPr><w:rPr><w:i/><w:color w:val="6B6154"/></w:rPr></w:style>
        <w:style w:type="paragraph" w:styleId="List"><w:name w:val="List Paragraph"/><w:basedOn w:val="Normal"/>
        <w:pPr><w:ind w:left="420" w:hanging="240"/><w:spacing w:after="60"/></w:pPr></w:style>
        </w:styles>
    """.trimIndent()
}
