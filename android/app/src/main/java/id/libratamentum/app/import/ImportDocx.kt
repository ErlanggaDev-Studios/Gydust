package id.libratamentum.app.import

// Pembaca DOCX Android: buka paket ZIP, baca word/document.xml + styles.xml +
// docProps/core.xml, lalu ubah paragraf, heading, butir, dan gaya sebaris
// menjadi baris bergaya. Sampul diambil dari thumbnail dokumen bila ada.

import org.jsoup.nodes.Element

private data class DocxStyle(val name: String, val outline: Int?)

private data class DocxBlock(val kind: String, val level: Int, val runs: List<InlineRun>)

private fun docxOnOff(element: Element?): Boolean {
    if (element == null) return false
    val value = element.xmlAttr("val")
    return value == null || !Regex("^(0|false|off|none)$", RegexOption.IGNORE_CASE).matches(value)
}

private fun parseDocxStyles(xml: String?): Map<String, DocxStyle> {
    val map = mutableMapOf<String, DocxStyle>()
    if (xml.isNullOrBlank()) return map
    val doc = parseImportXml(xml)
    for (style in xmlElements(doc, "style")) {
        val id = style.xmlAttr("styleId") ?: continue
        var name = ""
        var outline: Int? = null
        for (child in style.children()) {
            when (child.xmlLocalName()) {
                "name" -> name = child.xmlAttr("val").orEmpty()
                "pPr" -> {
                    val level = child.xmlChild("outlineLvl")?.xmlAttr("val")?.toIntOrNull()
                    if (level != null && level in 0..8) outline = level + 1
                }
            }
        }
        map[id] = DocxStyle(name, outline)
    }
    return map
}

private val DOCX_HEADING_NAME = Regex("^(heading|judul)\\s*([1-9])$", RegexOption.IGNORE_CASE)
private val DOCX_HEADING_ID = Regex("^heading\\s*([1-9])$", RegexOption.IGNORE_CASE)

private fun docxHeadingLevel(styleId: String?, styleName: String?, styles: Map<String, DocxStyle>): Int {
    if (styleName != null) {
        DOCX_HEADING_NAME.matchEntire(styleName.trim())?.let { return it.groupValues[2].toInt() }
    }
    if (styleId != null) {
        val info = styles[styleId]
        if (info != null) {
            DOCX_HEADING_NAME.matchEntire(info.name.trim())?.let { return it.groupValues[2].toInt() }
            if (info.outline != null) return info.outline
        }
        DOCX_HEADING_ID.matchEntire(styleId.trim())?.let { return it.groupValues[1].toInt() }
    }
    return 0
}

private fun collectDocxRuns(node: Element, bold: Boolean, italic: Boolean, code: Boolean, out: MutableList<InlineRun>) {
    for (child in node.children()) {
        when (child.xmlLocalName()) {
            "r" -> {
                var b = bold
                var i = italic
                var c = code
                val props = child.xmlChild("rPr")
                if (props != null) {
                    b = b || docxOnOff(props.xmlChild("b"))
                    i = i || docxOnOff(props.xmlChild("i"))
                    val value = props.xmlChild("rStyle")?.xmlAttr("val")?.lowercase().orEmpty()
                    if (value.contains("code") || value.contains("kode")) c = true
                }
                for (part in child.children()) {
                    when (part.xmlLocalName()) {
                        "t" -> {
                            // wholeText menjaga spasi di tepi potongan kata ("Halo " + tebal).
                            val text = part.wholeText()
                            if (text.isNotEmpty()) out += InlineRun(text, b, i, c)
                        }
                        "tab" -> out += InlineRun(" ", b, i, c)
                        "br", "cr" -> out += InlineRun("\n", b, i, c)
                    }
                }
            }
            "hyperlink", "ins", "smarttag", "sdt", "sdtcontent", "fldsimple" ->
                collectDocxRuns(child, bold, italic, code, out)
        }
    }
}

private fun docxRunsToLines(runs: List<InlineRun>): List<List<InlineRun>> {
    val lines = mutableListOf(mutableListOf<InlineRun>())
    for (run in runs) {
        run.text.split('\n').forEachIndexed { index, part ->
            if (index > 0) lines += mutableListOf<InlineRun>()
            if (part.isNotEmpty()) lines.last() += run.copy(text = part)
        }
    }
    return lines.map { line ->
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
        val merged = mutableListOf<InlineRun>()
        for (run in copy) {
            val last = merged.lastOrNull()
            if (last != null && last.bold == run.bold && last.italic == run.italic && last.code == run.code) {
                merged[merged.lastIndex] = last.copy(text = last.text + run.text)
            } else merged += run
        }
        merged
    }.filter { plainImportText(it).isNotBlank() }
}

fun readDocxImport(bytes: ByteArray, fileName: String, fingerprint: String): ImportDraft {
    val files = readImportZip(bytes)
    val documentBytes = zipEntryOf(files, "word/document.xml")
        ?: throw ImportException("Berkas DOCX tidak memuat isi dokumen (word/document.xml).")
    val doc = parseImportXml(String(documentBytes, Charsets.UTF_8))
    if (doc.select("parsererror").isNotEmpty()) throw ImportException("Isi DOCX rusak dan tidak bisa dibaca.")
    val styles = parseDocxStyles(zipEntryOf(files, "word/styles.xml")?.let { String(it, Charsets.UTF_8) })
    val core = zipEntryOf(files, "docProps/core.xml")?.let { parseImportXml(String(it, Charsets.UTF_8)) }

    val body = xmlElements(doc, "body").firstOrNull() ?: doc
    val blocks = mutableListOf<DocxBlock>()
    for (paragraph in xmlElements(body, "p")) {
        val props = paragraph.xmlChild("pPr")
        val pStyle = props?.xmlChild("pStyle")
        val styleId = pStyle?.xmlAttr("val")
        val styleName = styleId?.let { styles[it]?.name }
        val level = docxHeadingLevel(styleId, styleName, styles)
        val bullet = level == 0 && props?.xmlChild("numPr") != null
        val runs = mutableListOf<InlineRun>()
        collectDocxRuns(paragraph, false, false, false, runs)
        for (line in docxRunsToLines(runs)) {
            when {
                level > 0 -> blocks += DocxBlock("heading", level, line)
                bullet -> blocks += DocxBlock("bullet", 0, line)
                else -> blocks += DocxBlock("para", 0, line)
            }
        }
    }

    val levels = blocks.filter { it.kind == "heading" }.map { it.level }
    val splitLevel = levels.minOrNull() ?: 0
    val firstHeading = blocks.firstOrNull { it.kind == "heading" }
    val fallbackTitle = importTitleFromFilename(fileName)
    val title = (core?.let { xmlProperty(it, "title") }.orEmpty())
        .ifEmpty { firstHeading?.let { plainImportText(it.runs).trim() }.orEmpty() }
        .ifEmpty { fallbackTitle }
    val author = core?.let { xmlProperty(it, "creator") }.orEmpty()

    val rawChapters = mutableListOf<RawImportChapter>()
    var current: RawImportChapter? = null
    for (block in blocks) {
        if (block.kind == "heading" && block.level == splitLevel) {
            current?.let { rawChapters += it }
            current = RawImportChapter(plainImportText(block.runs).trim(), mutableListOf())
            continue
        }
        val active = current ?: RawImportChapter(if (splitLevel > 0) "Pembuka" else title, mutableListOf())
            .also { current = it }
        active.lines += when (block.kind) {
            "heading" -> ImportLine(LINE_HEADING, block.runs)
            "bullet" -> ImportLine(LINE_BULLET, block.runs)
            else -> ImportLine(runs = block.runs)
        }
    }
    current?.let { rawChapters += it }

    val cover = zipEntryOf(files, "docProps/thumbnail.jpeg") ?: zipEntryOf(files, "docProps/thumbnail.png")
    return makeImportDraft(
        format = "docx",
        title = title,
        author = author,
        chapters = chaptersFromImportLines(rawChapters),
        fileName = fileName,
        fileBytes = bytes.size,
        fingerprint = fingerprint,
        coverImage = cover,
        coverSource = cover,
        warnings = listOf("Tabel, gambar di dalam isi, dan catatan kaki DOCX tidak diimpor; hanya teks dan gayanya yang diambil."),
    )
}
