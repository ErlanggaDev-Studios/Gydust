package id.libratamentum.app.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream

/** Menggambar [ExportCover] untuk PDF, PNG, dan EPUB. Ukuran mengikuti pemanggil. */
object CoverRender {
    /** Gambar sampul dari JPEG atau PNG milik pengguna. Null berarti tidak terbaca. */
    fun image(bytes: ByteArray?): Bitmap? {
        if (bytes == null || bytes.isEmpty()) return null
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
    }

    /** Versi kecil untuk EPUB dan DOCX. */
    fun jpeg(bitmap: Bitmap, width: Int, quality: Int = 84): ByteArray {
        val scale = (width.toFloat() / bitmap.width).coerceAtMost(1f)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== bitmap) scaled.recycle()
        return out.toByteArray()
    }

    /**
     * Sampul gradien: judul di tengah, nama aplikasi di bawah.
     * Dipakai bila buku tidak punya gambar sampul.
     */
    fun drawGenerated(canvas: Canvas, cover: ExportCover, left: Float, top: Float, width: Float, height: Float, faces: ExportTypeface) {
        val area = RectF(left, top, left + width, top + height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                left,
                top,
                left + width,
                top + height,
                cover.colorTop,
                cover.colorBottom,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(area, paint)

        val titleSize = (width * 0.13f).coerceIn(14f, 48f)
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = titleSize
            color = cover.ink
            typeface = faces.face(bold = true, italic = false)
            isSubpixelText = true
        }
        val textWidth = (width * 0.8f).toInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder
            .obtain(cover.title, 0, cover.title.length, titlePaint, textWidth)
            .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.1f)
            .build()
        canvas.save()
        canvas.translate(left + width / 2f - (width * 0.8f) / 2f, top + height * 0.3f)
        layout.draw(canvas)
        canvas.restore()

        if (cover.author.isNotBlank()) {
            val authorPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = (width * 0.055f).coerceIn(8f, 20f)
                color = cover.ink
                alpha = 210
                typeface = faces.face(bold = false, italic = false)
                letterSpacing = 0.04f
            }
            val author = StaticLayout.Builder
                .obtain(cover.author, 0, cover.author.length, authorPaint, textWidth)
                .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, 1.1f)
                .build()
            canvas.save()
            canvas.translate(
                left + width / 2f - (width * 0.8f) / 2f,
                (top + height * 0.3f + layout.height + height * 0.03f)
                    .coerceAtMost(top + height * 0.75f),
            )
            author.draw(canvas)
            canvas.restore()
        }

        val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cover.ink
            alpha = 150
            textSize = (width * 0.06f).coerceIn(7f, 22f)
            typeface = Typeface.SANS_SERIF
            letterSpacing = 0.12f
        }
        canvas.drawText(
            "LIBRATAMENTUM",
            left + width / 2f - markPaint.measureText("LIBRATAMENTUM") / 2f,
            top + height * 0.86f,
            markPaint,
        )
    }

    /** Gambar sampul memenuhi bingkai; bagian lebih dipotong di tengah. */
    fun drawImage(canvas: Canvas, bitmap: Bitmap, left: Float, top: Float, width: Float, height: Float) {
        val scale = maxOf(width / bitmap.width, height / bitmap.height)
        val drawnWidth = bitmap.width * scale
        val drawnHeight = bitmap.height * scale
        val src = Rect(0, 0, bitmap.width, bitmap.height)
        val dst = RectF(
            left + (width - drawnWidth) / 2f,
            top + (height - drawnHeight) / 2f,
            left + (width + drawnWidth) / 2f,
            top + (height + drawnHeight) / 2f,
        )
        canvas.drawBitmap(bitmap, src, dst, Paint(Paint.FILTER_BITMAP_FLAG))
    }
}
