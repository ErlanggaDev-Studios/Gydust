package id.libratamentum.app.export

/** TXT dan MD. */
object TextExport {
    fun markdown(document: ExportDocument): String = buildString {
        append("# ").append(document.title.ifBlank { "Tanpa judul" }).append("\n\n")
        for (section in document.sections) {
            val repeatedTitle = document.sections.size == 1 && section.title == document.title
            if (!repeatedTitle && section.title.isNotBlank()) {
                append("## ").append(section.title).append("\n\n")
            }
            val body = section.markdown.trim()
            if (body.isNotEmpty()) append(body).append("\n\n")
        }
    }.trimEnd() + "\n"

    fun plain(document: ExportDocument): String = buildString {
        append(document.title.ifBlank { "Tanpa judul" }).append("\n\n")
        for (section in document.sections) {
            val repeatedTitle = document.sections.size == 1 && section.title == document.title
            if (!repeatedTitle && section.title.isNotBlank()) {
                append(section.title).append("\n\n")
            }
            val body = plainSection(section)
            if (body.isNotEmpty()) append(body).append("\n\n")
        }
    }.trimEnd() + "\n"

    fun plainSection(section: ExportSection): String {
        val lines = mutableListOf<String>()
        for (block in MarkdownHtml.blocks(section)) {
            when (block) {
                is MdBlock.Heading -> lines += MarkdownHtml.plainText(block.text)
                is MdBlock.Paragraph -> lines += if (block.literal) block.text else MarkdownHtml.plainText(block.text)
                is MdBlock.Quote -> lines += MarkdownHtml.plainText(block.text)
                is MdBlock.Bullet -> {
                    val marker = if (block.ordered) "${block.number}. " else "• "
                    lines += marker + MarkdownHtml.plainText(block.text)
                }
                MdBlock.Rule -> lines += "———"
            }
        }
        return lines.joinToString("\n\n")
    }
}
