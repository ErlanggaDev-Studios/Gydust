package id.libratamentum.app.export

import id.libratamentum.app.data.RichStyle
import id.libratamentum.app.data.StyleSpan
import id.libratamentum.app.ui.editor.lineStyleOf
import id.libratamentum.app.ui.editor.linesOf
import id.libratamentum.app.ui.editor.normalizeSpans

/**
 * Ubah teks murni + rentang gaya menjadi Markdown untuk mesin ekspor.
 * Penanda hanya ada di hasil ekspor, tidak pernah di naskah.
 */
fun richToMarkdown(body: String, spans: List<StyleSpan>): String {
    val safe = normalizeSpans(spans, body)
    return linesOf(body).joinToString("\n") { line ->
        val prefix = when (lineStyleOf(safe, line)) {
            RichStyle.HEADING -> "## "
            RichStyle.BULLET -> "- "
            RichStyle.QUOTE -> "> "
            else -> ""
        }
        val text = StringBuilder(line.end - line.start)
        var index = line.start
        while (index < line.end) {
            val bold = has(safe, RichStyle.BOLD, index)
            val italic = has(safe, RichStyle.ITALIC, index)
            val code = has(safe, RichStyle.CODE, index)
            var next = index
            while (next < line.end &&
                has(safe, RichStyle.BOLD, next) == bold &&
                has(safe, RichStyle.ITALIC, next) == italic &&
                has(safe, RichStyle.CODE, next) == code
            ) {
                next++
            }
            val chunk = body.substring(index, next)
            text.append(
                when {
                    code -> "`$chunk`"
                    bold && italic -> "***$chunk***"
                    bold -> "**$chunk**"
                    italic -> "*$chunk*"
                    else -> chunk
                }
            )
            index = next
        }
        prefix + text
    }
}

private fun has(spans: List<StyleSpan>, style: RichStyle, offset: Int): Boolean =
    spans.any { it.style == style && it.start <= offset && offset < it.end }
