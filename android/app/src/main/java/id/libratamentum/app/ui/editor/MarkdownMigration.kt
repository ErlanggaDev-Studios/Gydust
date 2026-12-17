package id.libratamentum.app.ui.editor

import id.libratamentum.app.data.RichStyle
import id.libratamentum.app.data.StyleSpan
import kotlin.math.min

/**
 * Ubah naskah Markdown lama menjadi teks murni + rentang gaya.
 *
 * Penanda `**`, `*`, `` ` `` dan awalan `#`/`-`/`>` dibuang dari teks, lalu
 * diganti [StyleSpan]. Awalan nomor daftar (`1. `) dibiarkan sebagai teks biasa
 * karena tidak punya padanan gaya.
 */
fun markdownToRich(body: String): Pair<String, List<StyleSpan>> {
    val document = parseMarkdown(body)
    val length = body.length
    val hidden = BooleanArray(length)

    fun hide(from: Int, to: Int) {
        for (i in maxOf(from, 0) until min(to, length)) hidden[i] = true
    }

    for (line in document.blocks) {
        when (line.kind) {
            BlockKind.H1, BlockKind.H2, BlockKind.H3, BlockKind.QUOTE, BlockKind.BULLET ->
                hide(line.lineStart, line.prefixEnd)
            else -> Unit
        }
    }
    for (span in document.spans) {
        hide(span.openStart, span.openEnd)
        hide(span.closeStart, span.closeEnd)
    }

    val plain = StringBuilder(length)
    val offsetMap = IntArray(length + 1)
    for (i in 0 until length) {
        offsetMap[i] = plain.length
        if (!hidden[i]) plain.append(body[i])
    }
    offsetMap[length] = plain.length
    val text = plain.toString()

    val spans = mutableListOf<StyleSpan>()
    for (span in document.spans) {
        val style = when (span.format) {
            InlineFormat.BOLD -> RichStyle.BOLD
            InlineFormat.ITALIC -> RichStyle.ITALIC
            InlineFormat.CODE -> RichStyle.CODE
        }
        val start = offsetMap[span.contentStart]
        val end = offsetMap[span.contentEnd]
        if (end > start) spans += StyleSpan(start, end, style)
    }
    for (line in document.blocks) {
        val style = when (line.kind) {
            BlockKind.H1, BlockKind.H2, BlockKind.H3 -> RichStyle.HEADING
            BlockKind.BULLET -> RichStyle.BULLET
            BlockKind.QUOTE -> RichStyle.QUOTE
            else -> null
        } ?: continue
        spans += StyleSpan(offsetMap[line.prefixEnd], offsetMap[line.lineEnd], style)
    }

    return text to normalizeSpans(spans, text.length)
}
