package id.libratamentum.app.import

// Pembaca HTML Android memakai Jsoup (lisensi MIT): heading, paragraf, kutipan,
// daftar, blok kode, garis, dan gaya sebaris (tebal, miring, kode). Fungsi urai
// juga dipakai pembaca EPUB untuk tiap XHTML di dalam paket.

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

private val HTML_IGNORED = setOf(
    "script", "style", "noscript", "template", "svg", "head", "meta", "link", "title",
)
private val HTML_CONTAINERS = setOf(
    "html", "body", "div", "section", "article", "main", "header", "footer", "aside", "nav",
    "figure", "figcaption", "center", "details", "summary", "table", "thead", "tbody", "tfoot",
    "tr", "td", "th", "dl", "dt", "dd",
)
private val HTML_HEADING = Regex("^h([1-6])$")

data class HtmlBlock(val kind: String, val level: Int, val runs: List<InlineRun>)

data class ParsedHtml(val title: String, val author: String, val blocks: List<HtmlBlock>)

private fun mergeInlineRuns(runs: List<InlineRun>): List<InlineRun> {
    val out = mutableListOf<InlineRun>()
    for (run in runs) {
        if (run.text.isEmpty()) continue
        val last = out.lastOrNull()
        if (last != null && last.bold == run.bold && last.italic == run.italic && last.code == run.code) {
            out[out.lastIndex] = last.copy(text = last.text + run.text)
        } else {
            out += run
        }
    }
    return out
}

private fun htmlInlineOf(
    nodes: List<Node>,
    bold: Boolean = false,
    italic: Boolean = false,
    code: Boolean = false,
): List<InlineRun> {
    val runs = mutableListOf<InlineRun>()
    fun walk(node: Node, b: Boolean, i: Boolean, c: Boolean) {
        if (node is TextNode) {
            val text = node.text().replace(Regex("\\s+"), " ")
            if (text.isNotEmpty()) runs += InlineRun(text, b, i, c)
            return
        }
        if (node !is Element) return
        val tag = node.tagName().lowercase()
        if (tag in HTML_IGNORED) return
        if (tag == "br") {
            runs += InlineRun("\n", b, i, c)
            return
        }
        val nextB = b || tag == "strong" || tag == "b"
        val nextI = i || tag == "em" || tag == "i"
        val nextC = c || tag == "code" || tag == "kbd" || tag == "samp" || tag == "tt"
        for (child in node.childNodes()) walk(child, nextB, nextI, nextC)
    }
    for (node in nodes) walk(node, bold, italic, code)
    return runs
}

private fun htmlRunsToLines(runs: List<InlineRun>): List<List<InlineRun>> {
    val lines = mutableListOf(mutableListOf<InlineRun>())
    for (run in runs) {
        val parts = run.text.split('\n')
        parts.forEachIndexed { index, part ->
            if (index > 0) lines += mutableListOf<InlineRun>()
            if (part.isNotEmpty()) lines.last() += run.copy(text = part)
        }
    }
    val cleaned = lines.map { line ->
        val copy = line.toMutableList()
        while (copy.isNotEmpty()) {
            val first = copy.first()
            val text = first.text.replace(Regex("^ +"), "")
            if (text.isEmpty()) copy.removeAt(0) else {
                copy[0] = first.copy(text = text)
                break
            }
        }
        while (copy.isNotEmpty()) {
            val last = copy.last()
            val text = last.text.replace(Regex(" +$"), "")
            if (text.isEmpty()) copy.removeAt(copy.lastIndex) else {
                copy[copy.lastIndex] = last.copy(text = text)
                break
            }
        }
        mergeInlineRuns(copy)
    }
    return cleaned.filter { plainImportText(it).isNotBlank() }
}

private fun collectHtmlBlocks(nodes: List<Node>, out: MutableList<HtmlBlock>) {
    for (node in nodes) {
        if (node is TextNode) {
            val text = node.text().replace(Regex("\\s+"), " ").trim()
            if (text.isNotEmpty()) out += HtmlBlock("para", 0, listOf(InlineRun(text)))
            continue
        }
        if (node !is Element) continue
        val tag = node.tagName().lowercase()
        if (tag in HTML_IGNORED) continue
        val heading = HTML_HEADING.matchEntire(tag)
        if (heading != null) {
            val runs = mergeInlineRuns(htmlInlineOf(node.childNodes()))
            if (plainImportText(runs).isNotBlank()) out += HtmlBlock("heading", heading.groupValues[1].toInt(), runs)
            continue
        }
        when (tag) {
            "hr" -> out += HtmlBlock("rule", 0, emptyList())
            "pre" -> plainImportText(htmlInlineOf(node.childNodes())).split('\n').forEach { line ->
                if (line.isNotBlank()) out += HtmlBlock("code", 0, listOf(InlineRun(line, code = true)))
            }
            "blockquote" -> {
                val inner = mutableListOf<HtmlBlock>()
                collectHtmlBlocks(node.childNodes(), inner)
                for (block in inner) {
                    when (block.kind) {
                        "heading", "rule" -> out += block
                        "code" -> out += block.copy(kind = "quote")
                        else -> htmlRunsToLines(block.runs).forEach { out += HtmlBlock("quote", 0, it) }
                    }
                }
            }
            "ul", "ol" -> for (child in node.children()) {
                if (child.tagName().lowercase() == "li") {
                    htmlRunsToLines(mergeInlineRuns(htmlInlineOf(child.childNodes()))).forEach {
                        out += HtmlBlock("bullet", 0, it)
                    }
                } else {
                    collectHtmlBlocks(listOf(child), out)
                }
            }
            "p" -> htmlRunsToLines(mergeInlineRuns(htmlInlineOf(node.childNodes()))).forEach {
                out += HtmlBlock("para", 0, it)
            }
            in HTML_CONTAINERS -> collectHtmlBlocks(node.childNodes(), out)
            else -> htmlRunsToLines(mergeInlineRuns(htmlInlineOf(listOf(node)))).forEach {
                out += HtmlBlock("para", 0, it)
            }
        }
    }
}

fun htmlBlockToImportLine(block: HtmlBlock): ImportLine = when (block.kind) {
    "rule" -> plainImportLine("* * *")
    "heading" -> ImportLine(LINE_HEADING, block.runs)
    "quote" -> ImportLine(LINE_QUOTE, block.runs)
    "bullet" -> ImportLine(LINE_BULLET, block.runs)
    else -> ImportLine(runs = block.runs)
}

/** Uraikan dokumen HTML menjadi judul, penulis, dan blok teks. */
fun parseHtmlImport(html: String): ParsedHtml {
    val doc = Jsoup.parse(html)
    val headTitle = doc.title().replace(Regex("\\s+"), " ").trim()
    var author = ""
    for (meta in doc.select("meta")) {
        if (meta.attr("name").equals("author", ignoreCase = true)) {
            author = meta.attr("content").trim()
            break
        }
    }
    val blocks = mutableListOf<HtmlBlock>()
    doc.body()?.let { collectHtmlBlocks(it.childNodes(), blocks) }
    return ParsedHtml(headTitle, author, blocks)
}

/** Pecah blok HTML menjadi bab pada heading teratas. */
fun htmlBlocksToRawChapters(blocks: List<HtmlBlock>, fallbackTitle: String): List<RawImportChapter> {
    val levels = blocks.filter { it.kind == "heading" }.map { it.level }
    val splitLevel = levels.minOrNull() ?: 0
    val rawChapters = mutableListOf<RawImportChapter>()
    var current: RawImportChapter? = null
    for (block in blocks) {
        if (block.kind == "heading" && block.level == splitLevel) {
            current?.let { rawChapters += it }
            current = RawImportChapter(
                plainImportText(block.runs).replace(Regex("\\s+"), " ").trim(),
                mutableListOf(),
            )
            continue
        }
        val active = current ?: RawImportChapter(if (splitLevel > 0) "Pembuka" else fallbackTitle, mutableListOf())
            .also { current = it }
        active.lines += htmlBlockToImportLine(block)
    }
    current?.let { rawChapters += it }
    return rawChapters
}

fun readHtmlImport(html: String, fileName: String, fileBytes: Int, fingerprint: String): ImportDraft {
    val parsed = parseHtmlImport(html)
    val firstHeading = parsed.blocks.firstOrNull { it.kind == "heading" }
    val fallbackTitle = importTitleFromFilename(fileName)
    val firstHeadingText = firstHeading?.let { plainImportText(it.runs).replace(Regex("\\s+"), " ").trim() }.orEmpty()
    val title = parsed.title.ifEmpty { firstHeadingText }.ifEmpty { fallbackTitle }
    return makeImportDraft(
        format = "html",
        title = title,
        author = parsed.author,
        chapters = chaptersFromImportLines(htmlBlocksToRawChapters(parsed.blocks, title)),
        fileName = fileName,
        fileBytes = fileBytes,
        fingerprint = fingerprint,
        warnings = listOf("Gambar, tautan, dan warna di HTML tidak diimpor; hanya teks dan gayanya yang diambil."),
    )
}
