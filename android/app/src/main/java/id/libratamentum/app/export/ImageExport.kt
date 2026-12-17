package id.libratamentum.app.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream

/**
 * Gambar panjang bertema aplikasi.
 *
 * Tidak diperkecil. Bila isi lebih tinggi dari satu gambar aman, isi dipecah menjadi
 * beberapa gambar (pemanggil menyimpannya sebagai satu ZIP). Lebar 900 px dan tinggi
 * maksimum 9.000 px menjaga memori perangkat tetap aman.
 */
object ImageExport {
    private const val WIDTH = 900
    private const val PAD = 72
    private const val FOOTER = 64
    private const val MAX_PAGE = 9000
    private const val COVER_HEIGHT = 1200
    private const val BODY = 30f
    private const val LINE = 1.55f

    private data class Item(
        val layout: StaticLayout?,
        val before: Int,
        val after: Int,
        val indent: Int,
        val rule: Boolean = false,
    )

    private data class Placed(val layout: StaticLayout?, val y: Int, val indent: Int, val rule: Boolean)

    private data class Page(val pieces: List<Placed>, val height: Int)

    fun pageCount(
        document: ExportDocument,
        theme: ExportTheme,
        faces: ExportTypeface = ExportTypeface.System,
    ): Int = (if (document.cover != null) 1 else 0) + plan(document, theme, faces).size

    fun pages(
        document: ExportDocument,
        theme: ExportTheme,
        faces: ExportTypeface = ExportTypeface.System,
    ): List<ByteArray> {
        val planned = plan(document, theme, faces)
        val cover = document.cover?.let { renderCover(it, faces) }
        val total = planned.size + if (cover != null) 1 else 0
        val body = planned.mapIndexed { index, page ->
            render(page, index + if (cover != null) 2 else 1, total, theme)
        }
        return listOfNotNull(cover) + body
    }

    /** Halaman sampul berdiri sendiri: 900 × 1.200 px dengan nomor 1. */
    private fun renderCover(cover: ExportCover, faces: ExportTypeface): ByteArray {
        val height = COVER_HEIGHT
        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val image = CoverRender.image(cover.image)
        if (image != null) {
            canvas.drawColor(cover.colorTop)
            CoverRender.drawImage(canvas, image, 0f, 0f, WIDTH.toFloat(), height.toFloat())
            image.recycle()
        } else {
            CoverRender.drawGenerated(canvas, cover, 0f, 0f, WIDTH.toFloat(), height.toFloat(), faces)
        }
        val footer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (image != null) 0xCCFFFFFF.toInt() else cover.ink
            alpha = 150
            textSize = 20f
            typeface = Typeface.SANS_SERIF
        }
        val label = "1"
        canvas.drawText(label, (WIDTH - footer.measureText(label)) / 2f, height - 34f, footer)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun plan(
        document: ExportDocument,
        theme: ExportTheme,
        faces: ExportTypeface,
    ): List<Page> {
        val contentWidth = WIDTH - PAD * 2
        val pageHeight = MAX_PAGE - PAD - FOOTER
        val items = mutableListOf<Item>()

        fun add(
            text: CharSequence,
            paint: TextPaint,
            before: Int,
            after: Int,
            indent: Int = 0,
        ) {
            if (text.isEmpty()) return
            val layouts = TextLayouts.splitToFit(text, paint, contentWidth - indent, LINE, 0f, pageHeight)
            layouts.forEachIndexed { index, layout ->
                items += Item(
                    layout = layout,
                    before = if (index == 0) before else 0,
                    after = if (index == layouts.lastIndex) after else 0,
                    indent = indent,
                )
            }
        }

        // Dengan sampul, judul dan penulis sudah tercetak di sana.
        if (document.cover == null) {
            add(document.title.ifBlank { "Tanpa judul" }, paint(52f, theme.ink, faces, bold = true), 0, 12)
        }
        add(document.author, paint(22f, theme.muted, faces), 0, 44)

        document.sections.forEachIndexed { index, section ->
            val repeated = document.sections.size == 1 && section.title == document.title
            if (!repeated && section.title.isNotBlank()) {
                add(
                    section.title,
                    paint(40f, theme.ink, faces, bold = true),
                    if (index == 0) 8 else 72,
                    20,
                )
            }
            for (block in MarkdownHtml.blocks(section)) {
                when (block) {
                    is MdBlock.Heading -> {
                        val size = when (block.level) {
                            1 -> 36f
                            2 -> 33f
                            else -> 31f
                        }
                        add(
                            SpanText.blockText(block, theme),
                            paint(size, theme.ink, faces, bold = true),
                            26,
                            10,
                        )
                    }
                    is MdBlock.Paragraph -> add(
                        SpanText.blockText(block, theme),
                        paint(BODY, theme.ink, faces),
                        0,
                        26,
                    )
                    is MdBlock.Quote -> add(
                        SpanText.blockText(block, theme, muted = true),
                        paint(BODY, theme.muted, faces, italic = true),
                        10,
                        26,
                        indent = 28,
                    )
                    is MdBlock.Bullet -> add(
                        SpanText.blockText(block, theme),
                        paint(BODY, theme.ink, faces),
                        6,
                        14,
                        indent = 24,
                    )
                    MdBlock.Rule -> items += Item(null, 26, 26, 0, rule = true)
                }
            }
        }

        val pages = mutableListOf<Page>()
        var current = mutableListOf<Placed>()
        var y = PAD

        fun flush() {
            if (current.isEmpty()) return
            pages += Page(current, minOf(MAX_PAGE, y + PAD + FOOTER))
            current = mutableListOf()
            y = PAD
        }

        for (item in items) {
            val height = item.layout?.height ?: 1
            if (y + item.before + height + item.after > MAX_PAGE - FOOTER) flush()
            y += item.before
            current += Placed(item.layout, y, item.indent, item.rule)
            y += height + item.after
        }
        flush()
        if (pages.isEmpty()) pages += Page(emptyList(), PAD * 2 + 120)
        return pages
    }

    private fun render(page: Page, number: Int, total: Int, theme: ExportTheme): ByteArray {
        val height = page.height.coerceAtLeast(PAD * 2 + 60)
        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(theme.bg)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.border
            strokeWidth = 2f
        }
        for (placed in page.pieces) {
            if (placed.rule) {
                canvas.drawLine(PAD.toFloat(), placed.y + 10f, (WIDTH - PAD).toFloat(), placed.y + 10f, linePaint)
                continue
            }
            val layout = placed.layout ?: continue
            canvas.save()
            canvas.translate((PAD + placed.indent).toFloat(), placed.y.toFloat())
            layout.draw(canvas)
            canvas.restore()
        }

        val footer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.muted
            textSize = 20f
            typeface = Typeface.SANS_SERIF
        }
        val label = "$number / $total"
        canvas.drawText(label, (WIDTH - footer.measureText(label)) / 2f, height - 34f, footer)

        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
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
