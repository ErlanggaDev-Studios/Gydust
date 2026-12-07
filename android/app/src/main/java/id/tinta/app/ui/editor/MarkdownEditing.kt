package id.tinta.app.ui.editor

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.sp
import id.tinta.app.ui.theme.TintaColors
import kotlin.math.max
import kotlin.math.min

enum class InlineFormat(val marker: String) {
    BOLD("**"),
    ITALIC("*"),
    CODE("`"),
}

/** Rentang satu format inline di dalam teks sumber (penanda ikut dicatat). */
data class InlineSpan(
    val format: InlineFormat,
    val openStart: Int,
    val openEnd: Int,
    val closeStart: Int,
    val closeEnd: Int,
) {
    val contentStart: Int get() = openEnd
    val contentEnd: Int get() = closeStart
}

enum class BlockKind { NONE, H1, H2, H3, BULLET, ORDERED, QUOTE, RULE }

data class BlockLine(
    val kind: BlockKind,
    val lineStart: Int,
    val lineEnd: Int,
    val prefixEnd: Int,
)

/**
 * Hasil parse satu naskah: rentang inline dan blok.
 * Dipakai bersama oleh transformasi tampilan dan status chip, supaya naskah
 * hanya dipindai sekali per perubahan teks.
 */
class MarkdownDocument internal constructor(
    val source: String,
    val spans: List<InlineSpan>,
    val blocks: List<BlockLine>,
) {
    /**
     * Kursor/seleksi menyentuh teks berformat ini.
     * Batas luar penanda (sebelum pembuka, sesudah penutup) sengaja tidak dihitung,
     * karena mengetik di sana menghasilkan teks biasa.
     */
    fun isInlineActive(selection: TextRange, format: InlineFormat): Boolean {
        val start = min(selection.start, selection.end)
        val end = max(selection.start, selection.end)
        return spans.any { span ->
            span.format == format && start < span.closeEnd && end > span.openStart
        }
    }

    /** Jenis blok pada baris tempat kursor berada. */
    fun blockAt(selection: TextRange): BlockKind {
        val caret = min(selection.start, selection.end)
        return blocks.firstOrNull { caret in it.lineStart..it.lineEnd }?.kind ?: BlockKind.NONE
    }
}

private val orderedPrefix = Regex("^\\d{1,3}\\. ")

private fun findClosing(source: String, token: String, from: Int): Int {
    var i = from
    while (i < source.length) {
        when {
            source[i] == '\n' -> return -1
            source[i] == '\\' -> i += 2
            token == "*" && source.startsWith("**", i) -> i += 2
            source.startsWith(token, i) -> return i
            else -> i++
        }
    }
    return -1
}

private fun parseSpans(source: String): List<InlineSpan> {
    val spans = mutableListOf<InlineSpan>()
    var i = 0
    while (i < source.length) {
        val c = source[i]
        when {
            c == '\\' -> i += 2
            source.startsWith("**", i) -> {
                val end = findClosing(source, "**", i + 2)
                // end == i + 2 berarti bold kosong (****) yang siap diketik.
                if (end >= i + 2) {
                    spans += InlineSpan(InlineFormat.BOLD, i, i + 2, end, end + 2)
                    i = end + 2
                } else {
                    i += 2
                }
            }
            c == '*' -> {
                val end = findClosing(source, "*", i + 1)
                if (end > i + 1) {
                    spans += InlineSpan(InlineFormat.ITALIC, i, i + 1, end, end + 1)
                    i = end + 1
                } else {
                    i++
                }
            }
            c == '`' -> {
                val end = findClosing(source, "`", i + 1)
                if (end > i + 1) {
                    spans += InlineSpan(InlineFormat.CODE, i, i + 1, end, end + 1)
                    i = end + 1
                } else {
                    i++
                }
            }
            else -> i++
        }
    }
    return spans
}

private fun parseBlocks(source: String): List<BlockLine> {
    val lines = mutableListOf<BlockLine>()
    var start = 0
    while (start <= source.length) {
        val newline = source.indexOf('\n', start)
        val end = if (newline == -1) source.length else newline
        val line = source.substring(start, end)
        val ordered = orderedPrefix.find(line)
        val block = when {
            line.startsWith("### ") -> BlockLine(BlockKind.H3, start, end, start + 4)
            line.startsWith("## ") -> BlockLine(BlockKind.H2, start, end, start + 3)
            line.startsWith("# ") -> BlockLine(BlockKind.H1, start, end, start + 2)
            line.startsWith("> ") -> BlockLine(BlockKind.QUOTE, start, end, start + 2)
            line.startsWith("- ") || line.startsWith("* ") -> BlockLine(BlockKind.BULLET, start, end, start + 2)
            ordered != null -> BlockLine(BlockKind.ORDERED, start, end, start + ordered.value.length)
            line.trim() == "---" || line.trim() == "***" -> BlockLine(BlockKind.RULE, start, end, start)
            else -> BlockLine(BlockKind.NONE, start, end, start)
        }
        lines += block
        if (newline == -1) break
        start = newline + 1
    }
    return lines
}

fun parseMarkdown(source: String): MarkdownDocument =
    MarkdownDocument(source, parseSpans(source), parseBlocks(source))

private fun prefixFor(kind: BlockKind): String? = when (kind) {
    BlockKind.H1 -> "# "
    BlockKind.H2 -> "## "
    BlockKind.H3 -> "### "
    BlockKind.BULLET -> "- "
    BlockKind.ORDERED -> "1. "
    BlockKind.QUOTE -> "> "
    else -> null
}

private fun afterRemove(offset: Int, at: Int, removed: Int): Int = when {
    offset <= at -> offset
    offset <= at + removed -> at
    else -> offset - removed
}

private fun afterInsert(offset: Int, at: Int, inserted: Int): Int =
    if (offset >= at) offset + inserted else offset

/**
 * Komposisi IME menunjuk offset pada teks lama.
 * Setiap perubahan teks programatik membuangnya supaya ketikan berikutnya
 * tidak mendarat di rentang yang salah.
 */
private fun TextFieldValue.edited(text: String, selection: TextRange): TextFieldValue =
    copy(text = text, selection = selection, composition = null)

/**
 * Toggle bold/miring/kode.
 *
 * Aturan tepi yang dijaga:
 * - kursor di dalam teks berformat, atau seleksi yang menutupi isi/penanda, melepas format;
 * - kursor tepat di luar penanda (sebelum pembuka / sesudah penutup) tidak menulis penanda
 *   baru, tetapi memindahkan kursor ke dalam rentang agar tidak terbentuk `****` bersarang;
 * - selain itu seleksi dibungkus; kursor kosong menghasilkan sepasang penanda dengan
 *   kursor di tengahnya (siap mengetik tebal).
 */
fun toggleInline(
    value: TextFieldValue,
    format: InlineFormat,
    document: MarkdownDocument? = null,
): TextFieldValue {
    val source = value.text
    val doc = document?.takeIf { it.source == source } ?: parseMarkdown(source)
    val start = min(value.selection.start, value.selection.end).coerceIn(0, source.length)
    val end = max(value.selection.start, value.selection.end).coerceIn(0, source.length)

    val touched = doc.spans.filter { span ->
        span.format == format && start < span.closeEnd && end > span.openStart
    }

    if (touched.isNotEmpty()) {
        val removals = touched
            .flatMap { listOf(it.openStart until it.openEnd, it.closeStart until it.closeEnd) }
            .sortedByDescending { it.first }
        var text = source
        var selectionStart = start
        var selectionEnd = end
        for (range in removals) {
            val at = range.first
            val length = range.last - at + 1
            text = text.removeRange(at, at + length)
            selectionStart = afterRemove(selectionStart, at, length)
            selectionEnd = afterRemove(selectionEnd, at, length)
        }
        return value.edited(text, TextRange(selectionStart, selectionEnd))
    }

    // Tepi rentang: jangan bungkus ulang di samping penanda yang sudah ada.
    if (start == end) {
        val neighbour = doc.spans.firstOrNull { span ->
            span.format == format && (span.closeEnd == start || span.openStart == end)
        }
        if (neighbour != null) {
            val inside = if (neighbour.closeEnd == start) neighbour.contentEnd else neighbour.contentStart
            return value.edited(source, TextRange(inside))
        }
    }

    val marker = format.marker
    val selected = source.substring(start, end)
    val next = source.replaceRange(start, end, marker + selected + marker)
    return value.edited(next, TextRange(start + marker.length, start + marker.length + selected.length))
}

/** Toggle gaya paragraf: heading, daftar butir, atau kutipan (seperti gaya paragraf Word). */
fun toggleBlock(
    value: TextFieldValue,
    target: BlockKind,
    document: MarkdownDocument? = null,
): TextFieldValue {
    val source = value.text
    val doc = document?.takeIf { it.source == source } ?: parseMarkdown(source)
    val newPrefix = prefixFor(target) ?: return value
    val caret = min(value.selection.start, value.selection.end).coerceIn(0, source.length)
    val line = doc.blocks.firstOrNull { caret in it.lineStart..it.lineEnd } ?: return value

    var text = source
    var start = min(value.selection.start, value.selection.end).coerceIn(0, source.length)
    var end = max(value.selection.start, value.selection.end).coerceIn(0, source.length)

    // BlockKind.RULE tidak punya prefix (prefixEnd == lineStart), jadi tidak perlu dikecualikan.
    val existingLength = line.prefixEnd - line.lineStart
    if (line.kind != BlockKind.NONE && existingLength > 0) {
        text = text.removeRange(line.lineStart, line.prefixEnd)
        start = afterRemove(start, line.lineStart, existingLength)
        end = afterRemove(end, line.lineStart, existingLength)
        if (line.kind == target) {
            return value.edited(text, TextRange(start, end))
        }
    }

    text = text.replaceRange(line.lineStart, line.lineStart, newPrefix)
    start = afterInsert(start, line.lineStart, newPrefix.length)
    end = afterInsert(end, line.lineStart, newPrefix.length)
    return value.edited(text, TextRange(start, end))
}

class MarkdownVisualTransformation(
    private val document: MarkdownDocument,
    private val colors: TintaColors,
    private val baseSizeSp: Float,
) : VisualTransformation {

    private var cachedFor: MarkdownDocument? = null
    private var cachedResult: TransformedText? = null

    override fun filter(text: AnnotatedString): TransformedText {
        val doc = if (text.text == document.source) document else parseMarkdown(text.text)
        cachedFor?.let { previous ->
            if (previous === doc) cachedResult?.let { return it }
        }
        val result = markdownTransformed(doc, colors, baseSizeSp)
        cachedFor = doc
        cachedResult = result
        return result
    }
}

private class SkipOffsetMapping(
    private val originalToDisplay: IntArray,
    private val displayToOriginal: IntArray,
) : OffsetMapping {
    override fun originalToTransformed(offset: Int): Int =
        originalToDisplay[offset.coerceIn(0, originalToDisplay.lastIndex)]

    override fun transformedToOriginal(offset: Int): Int =
        displayToOriginal[offset.coerceIn(0, displayToOriginal.lastIndex)]
}

private class StyleRange(val start: Int, val end: Int, val style: SpanStyle)

/**
 * Menampilkan Markdown sebagai teks berformat: penanda ** dan * disembunyikan,
 * gaya heading/daftar/kutipan diterapkan pada barisnya.
 */
fun markdownTransformed(
    document: MarkdownDocument,
    colors: TintaColors,
    baseSizeSp: Float,
): TransformedText {
    val source = document.source
    val length = source.length
    val hidden = BooleanArray(length)
    val characters = source.toCharArray()
    val styles = mutableListOf<StyleRange>()

    fun hide(rangeStart: Int, rangeEnd: Int) {
        for (i in rangeStart until min(rangeEnd, length)) {
            if (i >= 0) hidden[i] = true
        }
    }

    for (line in document.blocks) {
        when (line.kind) {
            BlockKind.H1, BlockKind.H2, BlockKind.H3 -> {
                hide(line.lineStart, line.prefixEnd)
                val scale = when (line.kind) {
                    BlockKind.H1 -> 1.55f
                    BlockKind.H2 -> 1.3f
                    else -> 1.12f
                }
                styles += StyleRange(
                    line.prefixEnd,
                    line.lineEnd,
                    SpanStyle(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = (baseSizeSp * scale).sp,
                        letterSpacing = (-0.2).sp,
                    ),
                )
            }
            BlockKind.BULLET -> {
                if (line.lineStart < length) {
                    characters[line.lineStart] = '•'
                    styles += StyleRange(line.lineStart, line.lineStart + 1, SpanStyle(color = colors.accent))
                }
            }
            BlockKind.QUOTE -> {
                hide(line.lineStart, line.prefixEnd)
                styles += StyleRange(
                    line.prefixEnd,
                    line.lineEnd,
                    SpanStyle(fontStyle = FontStyle.Italic, color = colors.muted),
                )
            }
            BlockKind.ORDERED -> styles += StyleRange(
                line.lineStart,
                line.prefixEnd,
                SpanStyle(color = colors.accent, fontWeight = FontWeight.SemiBold),
            )
            BlockKind.RULE, BlockKind.NONE -> Unit
        }
    }

    for (span in document.spans) {
        hide(span.openStart, span.openEnd)
        hide(span.closeStart, span.closeEnd)
        val style = when (span.format) {
            InlineFormat.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
            InlineFormat.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
            InlineFormat.CODE -> SpanStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = (baseSizeSp * 0.92f).sp,
                color = colors.accent,
                background = colors.accentSoft,
            )
        }
        styles += StyleRange(span.contentStart, span.contentEnd, style)
    }

    val builder = StringBuilder(length)
    val originalToDisplay = IntArray(length + 1)
    for (i in 0 until length) {
        originalToDisplay[i] = builder.length
        if (!hidden[i]) builder.append(characters[i])
    }
    originalToDisplay[length] = builder.length

    val display = builder.toString()
    val displayToOriginal = IntArray(display.length + 1)
    var original = 0
    for (index in display.indices) {
        while (original < length && hidden[original]) original++
        displayToOriginal[index] = original
        original++
    }
    displayToOriginal[display.length] = length

    val annotated = buildAnnotatedString {
        append(display)
        for (style in styles) {
            val start = originalToDisplay[style.start.coerceIn(0, length)]
            val end = originalToDisplay[style.end.coerceIn(0, length)]
            if (end > start) addStyle(style.style, start, end)
        }
    }

    return TransformedText(annotated, SkipOffsetMapping(originalToDisplay, displayToOriginal))
}
