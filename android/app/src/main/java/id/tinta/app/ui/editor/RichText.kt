package id.tinta.app.ui.editor

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.sp
import id.tinta.app.data.RichStyle
import id.tinta.app.data.StyleSpan
import id.tinta.app.ui.theme.TintaColors
import kotlin.math.max
import kotlin.math.min

/**
 * Penyunting WYSIWYG murni.
 *
 * Naskah disimpan sebagai teks murni ditambah daftar [StyleSpan]. Tidak ada
 * penanda `**` di data maupun di layar. Gaya yang sedang menyala hanya berlaku
 * untuk ketikan berikutnya, jadi huruf yang sudah tebal tetap tebal saat
 * tombol B dilepas.
 */

val inlineRichStyles: Set<RichStyle> = setOf(RichStyle.BOLD, RichStyle.ITALIC, RichStyle.CODE)
val lineRichStyles: Set<RichStyle> = setOf(RichStyle.HEADING, RichStyle.BULLET, RichStyle.QUOTE)

/** Satu baris teks: [start] inklusif, [end] tidak ikut dan tidak memuat `\n`. */
data class TextLine(val start: Int, val end: Int)

fun linesOf(text: String): List<TextLine> {
    val out = mutableListOf<TextLine>()
    var start = 0
    while (true) {
        val newline = text.indexOf('\n', start)
        if (newline == -1) {
            out += TextLine(start, text.length)
            return out
        }
        out += TextLine(start, newline)
        start = newline + 1
    }
}

/** Baris yang memuat [offset]. */
fun TextLine.contains(offset: Int): Boolean = offset in start..end

/** Potong rentang ke panjang teks, buang rentang kosong, gabung rentang sejenis. */
fun normalizeSpans(spans: List<StyleSpan>, length: Int): List<StyleSpan> {
    val clamped = spans.mapNotNull { span ->
        val start = span.start.coerceIn(0, length)
        val end = span.end.coerceIn(0, length)
        when {
            end < start -> null
            end == start && span.style !in lineRichStyles -> null
            else -> StyleSpan(start, end, span.style)
        }
    }
    val merged = mutableListOf<StyleSpan>()
    for (style in RichStyle.entries) {
        val group = clamped.filter { it.style == style }.sortedBy { it.start }
        for (span in group) {
            val last = merged.lastOrNull()
            if (last != null && last.style == style && span.start <= last.end &&
                (style !in lineRichStyles || span.start == last.start || span.start < last.end)
            ) {
                merged[merged.lastIndex] = last.copy(end = max(last.end, span.end))
            } else {
                merged += span
            }
        }
    }
    return merged.sortedWith(compareBy({ it.start }, { it.style.ordinal }))
}

/** Gaya baris yang menutupi [line], bila ada. */
fun lineStyleOf(spans: List<StyleSpan>, line: TextLine): RichStyle? =
    spans.firstOrNull {
        it.style in lineRichStyles && it.start <= line.start && it.end >= line.end
    }?.style

/** Gaya baris pada posisi kursor. */
fun activeLineStyle(spans: List<StyleSpan>, text: String, selection: TextRange): RichStyle? {
    val caret = min(selection.start, selection.end).coerceIn(0, text.length)
    val line = linesOf(text).firstOrNull { it.contains(caret) } ?: return null
    return lineStyleOf(spans, line)
}

/**
 * Gaya inline yang menyala pada kursor/seleksi.
 * Kursor tepat di ujung rentang masih dianggap di dalam, seperti di Word.
 */
fun inlineStylesAt(spans: List<StyleSpan>, selection: TextRange): Set<RichStyle> {
    val start = min(selection.start, selection.end)
    val end = max(selection.start, selection.end)
    return spans.filter { span ->
        span.style in inlineRichStyles && when {
            start == end -> span.start <= start && start <= span.end
            else -> span.start < end && span.end > start
        }
    }.map { it.style }.toSet()
}

/**
 * Sesuaikan rentang setelah teks berubah.
 *
 * - Rentang sebelum perubahan tidak bergeser, rentang sesudahnya ikut bergeser.
 * - Rentang yang tersentuh ikut melebar atau menyempit.
 * - Teks baru di posisi kursor langsung memakai [styles] yang sedang menyala,
 *   jadi huruf yang diketik saat B menyala terkunci tebal.
 * - Gaya baris selalu menempel ulang ke barisnya di teks baru.
 */
fun spansAfterEdit(
    old: String,
    new: String,
    spans: List<StyleSpan>,
    styles: Set<RichStyle>,
): List<StyleSpan> {
    if (old == new) return normalizeSpans(spans, new.length)

    val limit = min(old.length, new.length)
    var prefix = 0
    while (prefix < limit && old[prefix] == new[prefix]) prefix++
    var suffix = 0
    while (suffix < limit - prefix &&
        old[old.length - 1 - suffix] == new[new.length - 1 - suffix]
    ) {
        suffix++
    }
    val oldEnd = old.length - suffix
    val changeNewEnd = new.length - suffix
    val delta = new.length - old.length
    val oldLines = linesOf(old)
    val newLines = linesOf(new)

    fun mapStart(offset: Int): Int = when {
        offset < prefix -> offset
        offset >= oldEnd -> offset + delta
        else -> prefix
    }

    val result = mutableListOf<StyleSpan>()
    for (span in spans) {
        if (span.style in lineRichStyles) {
            val line = oldLines.firstOrNull { span.start in it.start..it.end } ?: continue
            val anchor = mapStart(line.start)
            val moved = newLines.firstOrNull { anchor in it.start..it.end } ?: continue
            // Hanya baris yang sedang diketik yang memanjang; baris lain tetap.
            val grown = if (line.start == prefix) maxOf(moved.end, moved.start + max(0, changeNewEnd - prefix)) else moved.end
            result += StyleSpan(moved.start, grown.coerceIn(moved.start, moved.end), span.style)
        } else {
            val start = mapStart(span.start)
            // Ujung yang hanya menyentuh titik sisip tidak ikut memanjang;
            // perluasan hanya lewat gaya yang sedang menyala.
            val end = when {
                span.end <= prefix -> span.end
                span.end >= oldEnd -> span.end + delta
                else -> changeNewEnd
            }

            if (end > start) result += StyleSpan(start, end, span.style)
        }
    }

    if (changeNewEnd > prefix) {
        // Baris judul, butir dan kutipan memakai satu bentuk huruf untuk seluruh
        // baris: gaya yang menyala di kursor berlaku untuk baris itu, bukan
        // menambah bentuk huruf baru di tengahnya.
        val line = newLines.firstOrNull { prefix in it.start..it.end }
        val blockStyle = line?.let { current ->
            result.firstOrNull { it.style in lineRichStyles && it.start <= current.start && it.end >= current.end }
        }?.style
        for (style in styles) {
            if (style !in inlineRichStyles) continue
            if (blockStyle != null) {
                val has = result.any {
                    it.style == style && line != null && it.start <= line.start && it.end >= line.end
                }
                if (!has) result += StyleSpan(line!!.start, line.end, style)
            } else {
                result += StyleSpan(prefix, changeNewEnd, style)
            }
        }
    }

    // Huruf yang diketik di dalam baris bergaya (judul, butir, kutipan) ikut
    // memakai bentuk huruf baris itu, supaya tidak ada dua bentuk di satu baris.
    val edited = newLines.firstOrNull { prefix in it.start..it.end }
    val editedBlock = edited?.let { current ->
        result.firstOrNull {
            it.style in lineRichStyles && it.start <= current.start && it.end >= current.end
        }
    }
    if (edited != null && editedBlock != null) {
        val inline = styles.singleOrNull { it in inlineRichStyles }
        if (inline != null && result.none {
                it.style == inline && it.start == editedBlock.start && it.end == editedBlock.end
            }
        ) {
            result += StyleSpan(editedBlock.start, editedBlock.end, inline)
        }
    }
    return normalizeSpans(result, new.length)
}

/** Satu bagian teks yang diganti: [oldStart]..[oldEnd] menjadi [newStart]..[newEnd]. */
data class ReplaceEdit(
    val oldStart: Int,
    val oldEnd: Int,
    val newStart: Int,
    val newEnd: Int,
)

/**
 * Sesuaikan rentang setelah beberapa bagian teks diganti sekaligus (ganti semua).
 *
 * [edits] memakai indeks teks lama dan teks baru, [new] adalah teks hasil ganti.
 * Rentang di dalam bagian yang diganti dipotong ke panjang pengganti, jadi gaya
 * tidak berpindah ke huruf yang salah.
 */
fun spansAfterReplace(
    old: String,
    new: String,
    spans: List<StyleSpan>,
    edits: List<ReplaceEdit>,
): List<StyleSpan> {
    if (edits.isEmpty()) return normalizeSpans(spans, new.length)
    val oldLines = linesOf(old)
    val newLines = linesOf(new)
    val sorted = edits.sortedBy { it.oldStart }

    fun map(offset: Int): Int {
        var shift = 0
        for (edit in sorted) {
            when {
                offset >= edit.oldEnd -> shift = edit.newEnd - edit.oldEnd
                offset <= edit.oldStart -> break
                else -> {
                    val room = edit.newEnd - edit.newStart
                    val keep = (offset - edit.oldStart).coerceIn(0, max(room, 0))
                    return (edit.newStart + keep).coerceIn(0, new.length)
                }
            }
        }
        return (offset + shift).coerceIn(0, new.length)
    }

    val result = mutableListOf<StyleSpan>()
    for (span in spans) {
        if (span.style in lineRichStyles) {
            for (line in oldLines) {
                if (span.start > line.start || span.end < line.end) continue
                val anchor = map(line.start)
                val moved = newLines.firstOrNull { anchor in it.start..it.end } ?: continue
                result += StyleSpan(moved.start, moved.end, span.style)
            }
        } else {
            val start = map(span.start)
            val end = map(span.end)
            if (end > start) result += StyleSpan(start, end, span.style)
        }
    }
    return normalizeSpans(result, new.length)
}

/** Nyalakan atau matikan gaya inline pada seleksi. */
fun toggleInlineStyle(
    spans: List<StyleSpan>,
    text: String,
    selection: TextRange,
    style: RichStyle,
): List<StyleSpan> {
    if (style !in inlineRichStyles) return spans
    val start = min(selection.start, selection.end).coerceIn(0, text.length)
    val end = max(selection.start, selection.end).coerceIn(0, text.length)
    if (start == end) return spans

    val covering = spans.filter { it.style == style && it.start < end && it.end > start }
    val alreadyOn = covering.any { it.start <= start && it.end >= end }

    if (!alreadyOn) return normalizeSpans(spans + StyleSpan(start, end, style), text.length)

    val result = mutableListOf<StyleSpan>()
    for (span in spans) {
        if (span.style != style || span.end <= start || span.start >= end) {
            result += span
            continue
        }
        if (span.start < start) result += span.copy(end = start)
        if (span.end > end) result += span.copy(start = end)
    }
    return normalizeSpans(result, text.length)
}

/** Nyalakan atau matikan gaya baris (judul, butir, kutipan) pada baris terpilih. */
fun toggleLineStyle(
    spans: List<StyleSpan>,
    text: String,
    selection: TextRange,
    style: RichStyle,
): List<StyleSpan> {
    if (style !in lineRichStyles) return spans
    val start = min(selection.start, selection.end).coerceIn(0, text.length)
    val end = max(selection.start, selection.end).coerceIn(0, text.length)
    val targets = linesOf(text).filter { line ->
        if (start == end) line.contains(start) else line.start < end && line.end >= start
    }
    if (targets.isEmpty()) return spans

    val allOn = targets.all { line -> lineStyleOf(spans, line) == style }
    val cleared = spans.filterNot { span ->
        span.style in lineRichStyles && targets.any { line -> span.start <= line.start && span.end >= line.end }
    }
    if (allOn) return normalizeSpans(cleared, text.length)
    val added = targets.map { StyleSpan(it.start, it.end, style) }
    return normalizeSpans(cleared + added, text.length)
}

private fun spanStyleFor(style: RichStyle, colors: TintaColors, baseSizeSp: Float): SpanStyle =
    when (style) {
        RichStyle.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
        RichStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
        RichStyle.CODE -> SpanStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = (baseSizeSp * 0.92f).sp,
            color = colors.accent,
            background = colors.accentSoft,
        )
        RichStyle.HEADING -> SpanStyle(
            fontWeight = FontWeight.SemiBold,
            fontSize = (baseSizeSp * 1.32f).sp,
            letterSpacing = (-0.2).sp,
        )
        RichStyle.BULLET, RichStyle.QUOTE -> SpanStyle()
    }

/**
 * Gaya satu baris judul, butir atau kutipan.
 *
 * Kursor di dalam baris berjudul memakai gaya di posisinya sendiri, jadi huruf
 * sesudah kursor akan tampak miring bila baris memakai dua bentuk huruf yang
 * berbeda. Karena itu satu baris memakai satu bentuk huruf saja: bila ada gaya
 * miring yang menempel di mana pun pada baris itu, seluruh baris menjadi miring.
 * Huruf miring yang berdiri sendiri hanya tampil miring di pratinjau dan ekspor.
 */
private fun lineBlockStyle(
    style: RichStyle,
    colors: TintaColors,
    baseSizeSp: Float,
    spans: List<StyleSpan>,
    line: TextLine,
): SpanStyle {
    val base = spanStyleFor(style, colors, baseSizeSp)
    val inline = inlineStylesAt(spans, TextRange(line.start, line.end))
    val weight = when {
        RichStyle.BOLD in inline -> FontWeight.Bold
        style == RichStyle.HEADING -> FontWeight.SemiBold
        else -> null
    }
    val italic = when {
        RichStyle.ITALIC in inline -> FontStyle.Italic
        else -> null
    }
    val weightStyle = weight?.let { SpanStyle(fontWeight = it) } ?: SpanStyle()
    val italicStyle = italic?.let { SpanStyle(fontStyle = it) } ?: SpanStyle()
    // Bentuk huruf ringkas (FontSynthesis) memakai satu bentuk untuk satu huruf,
    // jadi huruf di kedua sisi kursor tidak berbeda.
    return SpanStyle(
        fontSynthesis = FontSynthesis.None,
        fontSize = base.fontSize,
        letterSpacing = base.letterSpacing,
        color = base.color,
        background = base.background,
    ).merge(weightStyle).merge(italicStyle)
}

private data class StyledRange(val start: Int, val end: Int, val style: SpanStyle)

private class RichOffsetMapping(
    private val originalToDisplay: IntArray,
    private val displayToOriginal: IntArray,
) : OffsetMapping {
    override fun originalToTransformed(offset: Int): Int =
        originalToDisplay[offset.coerceIn(0, originalToDisplay.lastIndex)]

    override fun transformedToOriginal(offset: Int): Int =
        displayToOriginal[offset.coerceIn(0, displayToOriginal.lastIndex)]
}

/**
 * Tampilkan teks murni beserta gayanya.
 *
 * Penanda butir dan kutipan digambar sebagai awalan. Awalan itu tidak ada di
 * data, jadi kursor dan penyimpanan tetap memakai indeks teks murni.
 */
fun richTransformed(
    body: String,
    spans: List<StyleSpan>,
    colors: TintaColors,
    baseSizeSp: Float,
): TransformedText {
    val length = body.length
    val lines = linesOf(body)
    val display = StringBuilder(length + lines.size * 2)
    val originalToDisplay = IntArray(length + 1)
    val displayToOriginal = ArrayList<Int>(length + lines.size * 2)
    val ranges = mutableListOf<StyledRange>()

    val styles = lines.map { line -> lineStyleOf(spans, line) }
    for ((index, line) in lines.withIndex()) {
        val style = styles[index]
        val prefix = when (style) {
            RichStyle.BULLET -> "• "
            RichStyle.QUOTE -> "│ "
            else -> ""
        }
        if (prefix.isNotEmpty()) {
            val from = display.length
            display.append(prefix)
            repeat(prefix.length) { displayToOriginal.add(line.start) }
            ranges += StyledRange(
                from,
                display.length,
                SpanStyle(color = colors.accent, fontWeight = FontWeight.SemiBold),
            )
        }
        originalToDisplay[line.start] = display.length
        for (i in line.start until line.end) {
            originalToDisplay[i] = display.length
            displayToOriginal.add(i)
            display.append(body[i])
        }
        originalToDisplay[line.end] = display.length
        if (line.end < length) {
            displayToOriginal.add(line.end)
            display.append('\n')
        }
        val lineFrom = originalToDisplay[line.start]
        val lineTo = originalToDisplay[line.end]
        if (style != null && lineTo > lineFrom) {
            ranges += StyledRange(
                lineFrom,
                lineTo,
                lineBlockStyle(style, colors, baseSizeSp, spans, line),
            )
        }
    }
    originalToDisplay[length] = display.length

    for (span in spans) {
        if (span.style !in inlineRichStyles) continue
        val from = originalToDisplay[span.start.coerceIn(0, length)]
        val to = originalToDisplay[span.end.coerceIn(0, length)]
        if (to > from) {
            ranges += StyledRange(
                from,
                to,
                spanStyleFor(span.style, colors, baseSizeSp).copy(fontSynthesis = FontSynthesis.None),
            )
        }
    }

    while (displayToOriginal.size < display.length) displayToOriginal.add(length)
    displayToOriginal.add(length)

    val transformed = display.toString()
    val annotated = buildAnnotatedString {
        append(transformed)
        for (range in ranges) {
            val start = range.start.coerceIn(0, transformed.length)
            val end = range.end.coerceIn(0, transformed.length)
            if (end > start) addStyle(range.style, start, end)
        }
    }
    return TransformedText(
        annotated,
        RichOffsetMapping(originalToDisplay, displayToOriginal.toIntArray()),
    )
}

class RichVisualTransformation(
    private val spans: List<StyleSpan>,
    private val colors: TintaColors,
    private val baseSizeSp: Float,
) : VisualTransformation {

    private var cachedBody: String? = null
    private var cachedSpans: List<StyleSpan>? = null
    private var cachedColors: TintaColors? = null
    private var cachedSize: Float = -1f
    private var cached: TransformedText? = null

    override fun filter(text: AnnotatedString): TransformedText {
        val previous = cached
        if (previous != null && text.text == cachedBody && spans == cachedSpans &&
            colors == cachedColors && baseSizeSp == cachedSize
        ) {
            return previous
        }
        val result = richTransformed(text.text, spans, colors, baseSizeSp)
        cachedBody = text.text
        cachedSpans = spans
        cachedColors = colors
        cachedSize = baseSizeSp
        cached = result
        return result
    }
}
