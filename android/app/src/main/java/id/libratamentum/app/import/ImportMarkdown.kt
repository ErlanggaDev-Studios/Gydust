package id.libratamentum.app.import

// Pembaca Markdown Android: front matter sederhana, heading sebagai bab/HEADING,
// tebal/miring/kode inline, kutipan, daftar, blok kode, pemisah jadi "* * *".

private val MD_RULE = Regex("^(-{3,}|\\*{3,}|_{3,})$")
private val MD_HEADING = Regex("^(#{1,6})\\s+(.*?)\\s*#*\\s*$")
private val MD_BULLET = Regex("^[-*+]\\s+(.*)$")
private val MD_ORDERED = Regex("^\\d{1,3}[.)]\\s+(.*)$")
private val MD_TABLE_RULE = Regex("^\\|?[\\s:|-]+\\|?$")
private val MD_LINK = Regex("^!?\\[([^\\]]*)]\\([^)]*\\)")
private val WORD_CHAR = Regex("[\\p{L}\\p{N}]")

fun parseMarkdownInline(source: String): List<InlineRun> {
    val runs = mutableListOf<InlineRun>()
    val buffer = StringBuilder()
    var bold = false
    var italic = false
    var code = false
    fun flush() {
        if (buffer.isNotEmpty()) {
            runs += InlineRun(buffer.toString(), bold, italic, code)
            buffer.clear()
        }
    }
    var i = 0
    while (i < source.length) {
        val c = source[i]
        if (c == '\\' && i + 1 < source.length) {
            buffer.append(source[i + 1])
            i += 2
            continue
        }
        if (c == '`') {
            flush()
            code = !code
            i += 1
            continue
        }
        if (!code) {
            if (source.startsWith("***", i) || source.startsWith("___", i)) {
                flush()
                bold = !bold
                italic = !italic
                i += 3
                continue
            }
            if (source.startsWith("**", i) || source.startsWith("__", i)) {
                flush()
                bold = !bold
                i += 2
                continue
            }
            if (c == '*' || c == '_') {
                val insideWord = c == '_' && i > 0 && i + 1 < source.length &&
                    WORD_CHAR.matches(source[i - 1].toString()) &&
                    WORD_CHAR.matches(source[i + 1].toString())
                if (!insideWord) {
                    flush()
                    italic = !italic
                    i += 1
                    continue
                }
            }
            if (c == '!' || c == '[') {
                val match = MD_LINK.find(source.substring(i))
                if (match != null && match.range.first == 0) {
                    buffer.append(match.groupValues[1])
                    i += match.value.length
                    continue
                }
            }
        }
        buffer.append(c)
        i += 1
    }
    flush()
    return runs.ifEmpty { listOf(InlineRun("")) }
}

private data class MdBlock(val kind: String, val level: Int, val text: String)

private fun parseMarkdownBlocks(source: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    var fenced = false
    for (raw in source.replace(Regex("\\r\\n?"), "\n").split('\n')) {
        val line = raw.replace(Regex("[ \\t]+$"), "")
        if (Regex("^\\s*(```|~~~)").containsMatchIn(line)) {
            fenced = !fenced
            continue
        }
        if (fenced) {
            if (line.isNotBlank()) blocks += MdBlock("code", 0, line)
            continue
        }
        val trimmed = line.trim()
        if (trimmed.isEmpty()) continue
        if (MD_RULE.matches(trimmed)) {
            blocks += MdBlock("rule", 0, "")
            continue
        }
        val heading = MD_HEADING.matchEntire(trimmed)
        if (heading != null) {
            blocks += MdBlock("heading", heading.groupValues[1].length, heading.groupValues[2])
            continue
        }
        if (trimmed.startsWith(">")) {
            blocks += MdBlock("quote", 0, trimmed.removePrefix(">").removePrefix(" "))
            continue
        }
        val bullet = MD_BULLET.matchEntire(trimmed)
        if (bullet != null) {
            blocks += MdBlock("bullet", 0, bullet.groupValues[1])
            continue
        }
        val ordered = MD_ORDERED.matchEntire(trimmed)
        if (ordered != null) {
            blocks += MdBlock("bullet", 0, ordered.groupValues[1])
            continue
        }
        if (trimmed.startsWith("|") && MD_TABLE_RULE.matches(trimmed)) continue
        blocks += MdBlock("para", 0, trimmed)
    }
    return blocks
}

private fun markdownBlockToLine(block: MdBlock): ImportLine = when (block.kind) {
    "rule" -> plainImportLine("* * *")
    "code" -> ImportLine(runs = listOf(InlineRun(block.text, code = true)))
    "heading" -> ImportLine(LINE_HEADING, parseMarkdownInline(block.text))
    "quote" -> ImportLine(LINE_QUOTE, parseMarkdownInline(block.text))
    "bullet" -> ImportLine(LINE_BULLET, parseMarkdownInline(block.text))
    else -> ImportLine(runs = parseMarkdownInline(block.text))
}

fun readMarkdownImport(source: String, fileName: String, fileBytes: Int, fingerprint: String): ImportDraft {
    var text = source.replace(Regex("\\r\\n?"), "\n")
    var metaTitle = ""
    var metaAuthor = ""
    if (text.startsWith("---\n")) {
        val end = text.indexOf("\n---", 4)
        if (end > 0) {
            for (line in text.substring(4, end).split('\n')) {
                val match = Regex("^(title|author|judul|penulis)\\s*:\\s*(.+)$", RegexOption.IGNORE_CASE)
                    .matchEntire(line.trim()) ?: continue
                val value = match.groupValues[2].trim().trim('"', '\'')
                if (match.groupValues[1].lowercase() in setOf("title", "judul")) metaTitle = value else metaAuthor = value
            }
            text = text.substring(end + 4).removePrefix("\n")
        }
    }

    val blocks = parseMarkdownBlocks(text)
    val levels = blocks.filter { it.kind == "heading" }.map { it.level }
    val splitLevel = levels.minOrNull() ?: 0
    val title = metaTitle.ifEmpty { importTitleFromFilename(fileName) }
    val rawChapters = mutableListOf<RawImportChapter>()
    var current: RawImportChapter? = null
    for (block in blocks) {
        if (block.kind == "heading" && block.level == splitLevel) {
            current?.let { rawChapters += it }
            current = RawImportChapter(plainImportText(parseMarkdownInline(block.text)), mutableListOf())
            continue
        }
        val active = current ?: RawImportChapter(if (splitLevel > 0) "Pembuka" else title, mutableListOf())
            .also { current = it }
        active.lines += markdownBlockToLine(block)
    }
    current?.let { rawChapters += it }

    return makeImportDraft(
        format = "markdown",
        title = title,
        author = metaAuthor,
        chapters = chaptersFromImportLines(rawChapters),
        fileName = fileName,
        fileBytes = fileBytes,
        fingerprint = fingerprint,
        warnings = listOf("Tabel dan gambar di dalam Markdown tidak diimpor; hanya teks dan gayanya yang diambil."),
    )
}
