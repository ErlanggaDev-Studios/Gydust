package id.libratamentum.app.export

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.TextPaint

/**
 * PDF A4 tanpa library. Satu halaman per bab, nomor halaman di bawah.
 * Paragraf yang lebih panjang dari satu halaman dipotong dengan aman.
 */
object PdfExport {
    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 54f
    private const val FOOTER = 44f
    private const val BODY = 11.5f
    private const val LINE = 1.5f

    fun bytes(
        document: ExportDocument,
        theme: ExportTheme,
        faces: ExportTypeface = ExportTypeface.System,
    ): ByteArray {
        val pdf = PdfDocument()
        val width = (PAGE_W - MARGIN * 2).toInt()
        val bottom = PAGE_H - MARGIN - FOOTER
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var y = 0f

        fun startPage() {
            pageNo += 1
            val created = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
            page = created
            canvas = created.canvas
            created.canvas.drawColor(theme.bg)
            y = MARGIN
        }

        fun endPage() {
            val current = page ?: return
            canvas?.let { c ->
                val footerPaint = paint(8.5f, theme.muted, faces)
                val label = pageNo.toString()
                c.drawText(label, (PAGE_W - footerPaint.measureText(label)) / 2f, PAGE_H - 26f, footerPaint)
            }
            pdf.finishPage(current)
            page = null
            canvas = null
        }

        fun drawBlock(
            text: CharSequence,
            paint: TextPaint,
            before: Float,
            after: Float,
            indent: Float = 0f,
        ) {
            if (text.isEmpty()) return
            val usable = (width - indent).toInt()
            val chunks = TextLayouts.splitToFit(text, paint, usable, LINE, 0f, (bottom - MARGIN).toInt())
            for ((index, chunk) in chunks.withIndex()) {
                val top = if (index == 0) before else 0f
                if (y + top + chunk.height + after > bottom) {
                    endPage()
                    startPage()
                }
                y += top
                canvas?.let { c ->
                    c.save()
                    c.translate(MARGIN + indent, y)
                    chunk.draw(c)
                    c.restore()
                }
                y += chunk.height
                if (index == chunks.lastIndex) y += after
            }
        }

        fun drawRule() {
            if (y + 16f > bottom) {
                endPage()
                startPage()
            }
            val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = theme.border
                strokeWidth = 0.8f
            }
            canvas?.drawLine(MARGIN, y + 7f, PAGE_W - MARGIN, y + 7f, rulePaint)
            y += 16f
        }

        val cover = document.cover
        if (cover != null) {
            // Halaman sampul penuh, tanpa nomor halaman, sebelum isi buku.
            pageNo += 1
            val coverPage = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
            val coverCanvas = coverPage.canvas
            val image = CoverRender.image(cover.image)
            if (image != null) {
                coverCanvas.drawColor(theme.bg)
                CoverRender.drawImage(coverCanvas, image, 0f, 0f, PAGE_W.toFloat(), PAGE_H.toFloat())
            } else {
                CoverRender.drawGenerated(coverCanvas, cover, 0f, 0f, PAGE_W.toFloat(), PAGE_H.toFloat(), faces)
            }
            pdf.finishPage(coverPage)
            image?.recycle()
        }

        startPage()
        if (cover == null) {
            drawBlock(document.title.ifBlank { "Tanpa judul" }, paint(24f, theme.ink, faces, bold = true), 0f, 4f)
        }
        drawBlock(document.author, paint(10f, theme.muted, faces), 0f, 18f)

        document.sections.forEachIndexed { index, section ->
            if (index > 0) {
                endPage()
                startPage()
            }
            val repeated = document.sections.size == 1 && section.title == document.title
            if (!repeated && section.title.isNotBlank()) {
                drawBlock(section.title, paint(17f, theme.ink, faces, bold = true), if (index == 0) 10f else 0f, 8f)
            }
            for (block in MarkdownHtml.blocks(section)) {
                when (block) {
                    is MdBlock.Heading -> {
                        val size = when (block.level) {
                            1 -> 15f
                            2 -> 13.5f
                            else -> 12.5f
                        }
                        drawBlock(
                            SpanText.blockText(block, theme),
                            paint(size, theme.ink, faces, bold = true),
                            12f,
                            4f,
                        )
                    }
                    is MdBlock.Paragraph -> drawBlock(
                        SpanText.blockText(block, theme),
                        paint(BODY, theme.ink, faces),
                        0f,
                        8f,
                    )
                    is MdBlock.Quote -> drawBlock(
                        SpanText.blockText(block, theme, muted = true),
                        paint(BODY, theme.muted, faces, italic = true),
                        4f,
                        8f,
                        indent = 16f,
                    )
                    is MdBlock.Bullet -> drawBlock(
                        SpanText.blockText(block, theme),
                        paint(BODY, theme.ink, faces),
                        2f,
                        4f,
                        indent = 14f,
                    )
                    MdBlock.Rule -> drawRule()
                }
            }
        }

        endPage()
        val out = java.io.ByteArrayOutputStream()
        pdf.writeTo(out)
        pdf.close()
        return out.toByteArray()
    }

    private fun paint(
        size: Float,
        color: Int,
        faces: ExportTypeface,
        bold: Boolean = false,
        italic: Boolean = false,
    ): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = faces.face(bold, italic)
        isSubpixelText = true
    }
}
