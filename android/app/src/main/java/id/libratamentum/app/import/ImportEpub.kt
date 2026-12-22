package id.libratamentum.app.import

// Pembaca EPUB Android: buka paket ZIP, tolak EPUB ber-DRM, baca container.xml,
// OPF (judul, penulis, manifest, spine, sampul), lalu ubah tiap XHTML spine
// menjadi bab lewat aturan HTML yang sama dengan pembaca HTML.

private data class EpubItem(val id: String, val href: String, val mediaType: String, val properties: String)

private fun resolveEpubPath(baseDir: String, href: String): String {
    val decoded = try {
        java.net.URLDecoder.decode(href.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        href
    }
    val combined = if (baseDir.isEmpty()) decoded else "$baseDir/$decoded"
    val out = mutableListOf<String>()
    for (part in combined.split('/')) {
        when {
            part.isEmpty() || part == "." -> continue
            part == ".." -> if (out.isNotEmpty()) out.removeAt(out.lastIndex)
            else -> out += part
        }
    }
    return out.joinToString("/")
}

fun readEpubImport(bytes: ByteArray, fileName: String, fingerprint: String): ImportDraft {
    val files = readImportZip(bytes)
    val encryption = zipEntryOf(files, "META-INF/encryption.xml")
    if (encryption != null) {
        val xml = String(encryption, Charsets.UTF_8)
        if (xml.contains("EncryptedData", ignoreCase = true) && xml.contains("CipherReference", ignoreCase = true)) {
            throw ImportException("EPUB ber-DRM atau terenkripsi tidak didukung.")
        }
    }
    val containerBytes = zipEntryOf(files, "META-INF/container.xml")
        ?: throw ImportException("Berkas EPUB tidak memuat META-INF/container.xml.")
    val container = parseImportXml(String(containerBytes, Charsets.UTF_8))
    val opfPath = xmlElements(container, "rootfile").firstOrNull()?.xmlAttr("full-path")
        ?: throw ImportException("EPUB tidak menunjuk berkas OPF.")
    val opfBytes = zipEntryOf(files, opfPath)
        ?: throw ImportException("Berkas OPF di dalam EPUB tidak ditemukan.")
    val opf = parseImportXml(String(opfBytes, Charsets.UTF_8))
    if (opf.select("parsererror").isNotEmpty()) throw ImportException("Berkas OPF rusak dan tidak bisa dibaca.")
    val baseDir = opfPath.substringBeforeLast('/', "")

    val titleMeta = xmlProperty(opf, "title")
    val authorMeta = xmlProperty(opf, "creator")

    val manifest = LinkedHashMap<String, EpubItem>()
    for (item in xmlElements(opf, "item")) {
        val id = item.xmlAttr("id") ?: continue
        val href = item.xmlAttr("href") ?: continue
        manifest[id] = EpubItem(
            id = id,
            href = resolveEpubPath(baseDir, href),
            mediaType = item.xmlAttr("media-type").orEmpty(),
            properties = item.xmlAttr("properties").orEmpty(),
        )
    }

    var coverItem = manifest.values.firstOrNull { it.properties.split(Regex("\\s+")).contains("cover-image") }
    if (coverItem == null) {
        val coverId = xmlElements(opf, "meta")
            .firstOrNull { it.xmlAttr("name").equals("cover", ignoreCase = true) }
            ?.xmlAttr("content")
        coverItem = coverId?.let { manifest[it] }
    }
    if (coverItem == null) {
        coverItem = manifest.values.firstOrNull { it.mediaType.startsWith("image/") && it.href.contains("cover", ignoreCase = true) }
    }
    val cover = coverItem?.let { zipEntryOf(files, it.href) }

    val spineIds = xmlElements(opf, "itemref").mapNotNull { element ->
        val idref = element.xmlAttr("idref") ?: return@mapNotNull null
        if (element.xmlAttr("linear").equals("no", ignoreCase = true)) return@mapNotNull null
        idref
    }
    if (spineIds.isEmpty()) throw ImportException("EPUB tidak memuat daftar isi (spine).")

    val title = titleMeta.ifEmpty { importTitleFromFilename(fileName) }
    val items = spineIds.mapNotNull { manifest[it] }
        .filter { Regex("xhtml|html", RegexOption.IGNORE_CASE).containsMatchIn(it.mediaType + it.href) }

    val rawChapters = mutableListOf<RawImportChapter>()
    if (items.size == 1) {
        val item = items[0]
        val data = zipEntryOf(files, item.href)
            ?: throw ImportException("Isi EPUB tidak lengkap; berkas XHTML hilang.")
        val parsed = parseHtmlImport(String(data, Charsets.UTF_8))
        rawChapters += htmlBlocksToRawChapters(parsed.blocks, title)
    } else {
        for (item in items) {
            val data = zipEntryOf(files, item.href) ?: continue
            val parsed = parseHtmlImport(String(data, Charsets.UTF_8))
            var chapterTitle = ""
            val lines = mutableListOf<ImportLine>()
            for (block in parsed.blocks) {
                val text = plainImportText(block.runs).trim()
                if (chapterTitle.isEmpty() && block.kind == "heading" && text.isNotEmpty()) {
                    chapterTitle = text
                    continue
                }
                lines += htmlBlockToImportLine(block)
            }
            rawChapters += RawImportChapter(chapterTitle, lines)
        }
    }
    val chapters = chaptersFromImportLines(rawChapters)
    if (chapters.isEmpty()) throw ImportException("EPUB tidak memuat teks yang bisa diimpor.")

    return makeImportDraft(
        format = "epub",
        title = title,
        author = authorMeta,
        chapters = chapters,
        fileName = fileName,
        fileBytes = bytes.size,
        fingerprint = fingerprint,
        coverImage = cover,
        coverSource = cover,
        warnings = listOf("Gambar, CSS, dan catatan kaki di dalam EPUB tidak diimpor; hanya teks dan gayanya yang diambil."),
    )
}
