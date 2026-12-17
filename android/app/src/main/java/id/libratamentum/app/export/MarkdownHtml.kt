package id.libratamentum.app.export

import id.libratamentum.app.util.Text

sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Paragraph(val text: String, val literal: Boolean = false) : MdBlock()
    data class Bullet(val text: String, val ordered: Boolean, val number: Int) : MdBlock()
    data class Quote(val text: String) : MdBlock()
    data object Rule : MdBlock()
}

data class InlineRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val strike: Boolean = false,
)

/**
 * Markdown -> blok dan HTML.
 *
 * Parser ini sengaja kecil dan tanpa Compose supaya bisa diuji unit.
 * Aturannya sama dengan pratinjau di aplikasi: heading, kutipan, daftar,
 * garis pemisah, tebal, miring, kode, dan coret.
 */
object MarkdownHtml {
    private val orderedPrefix = Regex("^(\\d{1,3})\\. ")

    fun blocks(markdown: String): List<MdBlock> {
        val out = mutableListOf<MdBlock>()
        for (raw in markdown.split('\n')) {
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line == "---" || line == "***" || line == "___" -> out += MdBlock.Rule
                line.startsWith("### ") -> out += MdBlock.Heading(3, line.removePrefix("### ").trim())
                line.startsWith("## ") -> out += MdBlock.Heading(2, line.removePrefix("## ").trim())
                line.startsWith("# ") -> out += MdBlock.Heading(1, line.removePrefix("# ").trim())
                line.startsWith("> ") -> out += MdBlock.Quote(line.removePrefix("> ").trim())
                line.startsWith("- ") || line.startsWith("* ") -> out += MdBlock.Bullet(line.drop(2).trim(), false, 0)
                orderedPrefix.find(line) != null -> {
                    val match = orderedPrefix.find(line)!!
                    out += MdBlock.Bullet(
                        text = line.substring(match.value.length).trim(),
                        ordered = true,
                        number = match.groupValues[1].toIntOrNull() ?: 1,
                    )
                }
                else -> out += MdBlock.Paragraph(line)
            }
        }
        return out
    }

    /** Bab dengan Markdown mati diperlakukan sebagai teks biasa, bukan penanda. */
    fun blocks(section: ExportSection): List<MdBlock> {
        if (section.markdownEnabled) return blocks(section.markdown)
        return section.markdown.split('\n').mapNotNull { line ->
            val text = line.trim()
            if (text.isEmpty()) null else MdBlock.Paragraph(text, literal = true)
        }
    }

    fun runs(text: String): List<InlineRun> {
        val runs = mutableListOf<InlineRun>()
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) {
                runs += InlineRun(plain.toString())
                plain.clear()
            }
        }
        var i = 0
        while (i < text.length) {
            val marker = when {
                text.startsWith("**", i) -> "**"
                text.startsWith("~~", i) -> "~~"
                text[i] == '*' -> "*"
                text[i] == '`' -> "`"
                else -> null
            }
            if (marker == null) {
                plain.append(text[i])
                i++
                continue
            }
            val close = text.indexOf(marker, i + marker.length)
            if (close <= i + marker.length) {
                plain.append(text[i])
                i++
                continue
            }
            flush()
            val inner = text.substring(i + marker.length, close)
            runs += when (marker) {
                "**" -> InlineRun(inner, bold = true)
                "~~" -> InlineRun(inner, strike = true)
                "*" -> InlineRun(inner, italic = true)
                else -> InlineRun(inner, code = true)
            }
            i = close + marker.length
        }
        flush()
        if (runs.isEmpty()) runs += InlineRun("")
        return runs
    }

    fun plainText(text: String): String = runs(text).joinToString("") { it.text }

    fun inlineHtml(text: String): String = buildString {
        for (run in runs(text)) {
            var html = Text.escapeHtml(run.text)
            if (run.code) html = "<code>$html</code>"
            if (run.bold) html = "<strong>$html</strong>"
            if (run.italic) html = "<em>$html</em>"
            if (run.strike) html = "<del>$html</del>"
            append(html)
        }
    }

    fun bodyHtml(blocks: List<MdBlock>): String {
        val out = StringBuilder()
        var listOpen = false
        var listOrdered = false

        fun closeList() {
            if (listOpen) {
                out.append(if (listOrdered) "</ol>\n" else "</ul>\n")
                listOpen = false
            }
        }

        for (block in blocks) {
            when (block) {
                is MdBlock.Heading -> {
                    closeList()
                    val level = block.level.coerceIn(1, 3)
                    out.append("<h$level>").append(inlineHtml(block.text)).append("</h$level>\n")
                }
                is MdBlock.Paragraph -> {
                    closeList()
                    val html = if (block.literal) Text.escapeHtml(block.text) else inlineHtml(block.text)
                    out.append("<p>").append(html).append("</p>\n")
                }
                is MdBlock.Quote -> {
                    closeList()
                    out.append("<blockquote><p>").append(inlineHtml(block.text)).append("</p></blockquote>\n")
                }
                MdBlock.Rule -> {
                    closeList()
                    out.append("<hr />\n")
                }
                is MdBlock.Bullet -> {
                    if (!listOpen || listOrdered != block.ordered) {
                        closeList()
                        listOrdered = block.ordered
                        out.append(if (block.ordered) "<ol>\n" else "<ul>\n")
                        listOpen = true
                    }
                    out.append("<li>").append(inlineHtml(block.text)).append("</li>\n")
                }
            }
        }
        closeList()
        return out.toString()
    }

    fun sectionHtml(section: ExportSection, includeTitle: Boolean): String = buildString {
        if (includeTitle && section.title.isNotBlank()) {
            append("<h1>").append(Text.escapeHtml(section.title)).append("</h1>\n")
        }
        append(bodyHtml(blocks(section)))
    }

    fun document(document: ExportDocument): String {
        val out = StringBuilder()
        out.append("<!DOCTYPE html>\n<html lang=\"id\">\n<head>\n")
        out.append("<meta charset=\"utf-8\" />\n")
        out.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\" />\n")
        out.append("<meta name=\"author\" content=\"").append(Text.escapeHtml(document.author)).append("\" />\n")
        out.append("<title>").append(Text.escapeHtml(document.title)).append("</title>\n")
        out.append("<style>\n")
        out.append(":root{color-scheme:light;}\n")
        out.append("body{margin:0 auto;max-width:38rem;padding:2.5rem 1.4rem 4rem;")
        out.append("background:#f7f3ea;color:#241f18;font:1.05rem/1.75 Georgia,'Times New Roman',serif;}\n")
        out.append("h1,h2,h3{line-height:1.25;color:#241f18;}\n")
        out.append("h1{font-size:1.9rem;margin:0 0 1.4rem;}\n")
        out.append("h2{font-size:1.45rem;margin:2rem 0 .7rem;}\n")
        out.append("h3{font-size:1.2rem;margin:1.5rem 0 .5rem;}\n")
        out.append("p{margin:0 0 .9rem;}\n")
        out.append("blockquote{margin:1rem 0;padding:.1rem 0 .1rem 1rem;")
        out.append("border-left:3px solid #1f6b5a;color:#635949;font-style:italic;}\n")
        out.append("blockquote p{margin:0;}\n")
        out.append("code{font-family:ui-monospace,Menlo,Consolas,monospace;font-size:.92em;")
        out.append("background:#e3eee8;padding:.1em .3em;border-radius:.25em;}\n")
        out.append("hr{border:0;border-top:1px solid #d9cfbe;margin:1.6rem 0;}\n")
        out.append("ul,ol{padding-left:1.4rem;margin:0 0 .9rem;}\n")
        out.append("li{margin:.2rem 0;}\n")
        out.append("section.chapter{margin-top:2.6rem;padding-top:1.2rem;border-top:1px solid #d9cfbe;}\n")
        out.append("section.chapter:first-of-type{border-top:0;padding-top:0;margin-top:0;}\n")
        out.append("</style>\n</head>\n<body>\n")
        out.append("<h1>").append(Text.escapeHtml(document.title)).append("</h1>\n")
        out.append("<p><em>").append(Text.escapeHtml(document.author)).append("</em></p>\n")
        for (section in document.sections) {
            val repeatedTitle = section.title == document.title && document.sections.size == 1
            out.append("<section class=\"chapter\">\n")
            if (!repeatedTitle) {
                out.append("<h2>").append(Text.escapeHtml(section.title)).append("</h2>\n")
            }
            out.append(bodyHtml(blocks(section)))
            out.append("</section>\n")
        }
        out.append("</body>\n</html>\n")
        return out.toString()
    }
}
