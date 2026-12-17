package id.libratamentum.app.export

import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.TextPaint

/** Pembungkus teks untuk PDF dan gambar. */
internal object TextLayouts {
    fun build(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        multiplier: Float = 1f,
        add: Float = 0f,
    ): StaticLayout = StaticLayout.Builder
        .obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(add, multiplier)
        .setIncludePad(false)
        .build()

    /**
     * Potong teks menjadi beberapa layout yang masing-masing tidak lebih tinggi dari
     * [maxHeight]. Dipakai untuk paragraf yang lebih panjang dari satu halaman.
     */
    fun splitToFit(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        multiplier: Float,
        add: Float,
        maxHeight: Int,
    ): List<StaticLayout> {
        if (text.isEmpty()) return listOf(build(text, paint, width, multiplier, add))
        val result = mutableListOf<StaticLayout>()
        var start = 0
        var guard = 0
        while (start < text.length && guard++ < 2000) {
            val whole = build(text.subSequence(start, text.length), paint, width, multiplier, add)
            if (whole.height <= maxHeight) {
                result += whole
                break
            }
            var low = 1
            var high = text.length - start
            while (low < high) {
                val mid = (low + high + 1) / 2
                val probe = build(text.subSequence(start, start + mid), paint, width, multiplier, add)
                if (probe.height <= maxHeight) low = mid else high = mid - 1
            }
            var cut = low
            val window = maxOf(1, cut - 80)
            for (i in cut downTo window + 1) {
                if (text[i - 1].isWhitespace()) {
                    cut = i
                    break
                }
            }
            val piece = SpannableStringBuilder(text.subSequence(start, start + cut))
            result += build(piece, paint, width, multiplier, add)
            start += cut
            while (start < text.length && text[start].isWhitespace()) start++
        }
        return result
    }
}
