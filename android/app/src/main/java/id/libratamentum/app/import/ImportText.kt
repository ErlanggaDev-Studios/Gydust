package id.libratamentum.app.import

// Pembaca TXT Android: deteksi UTF-8/UTF-16/BOM, fallback Windows-1252, lalu
// pecah bab dari baris berpola "BAB 1", "Chapter 1", "Bagian 2", "Prolog", "Epilog".

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

fun decodeImportText(bytes: ByteArray): String {
    if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
        return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
    }
    if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
        return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
    }
    val offset = if (
        bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
    ) 3 else 0
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    return try {
        decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
    } catch (_: CharacterCodingException) {
        // Banyak naskah lama memakai Windows-1252; jangan buang isinya.
        String(bytes, offset, bytes.size - offset, Charset.forName("windows-1252"))
    }
}

private val TXT_HEADING_NUMBERED = Regex("^(BAB|BAGIAN|CHAPTER|PART)\\s+([0-9]+|[IVXLCDM]+|[A-Za-z]+)\\b.*$", RegexOption.IGNORE_CASE)
private val TXT_HEADING_PART = Regex("^(PROLOG|EPILOG)\\b.*$", RegexOption.IGNORE_CASE)

private fun txtHeading(line: String): String? {
    val text = line.trim()
    if (text.isEmpty() || text.length > 80) return null
    if (TXT_HEADING_NUMBERED.matches(text) || TXT_HEADING_PART.matches(text)) return text
    return null
}

fun readTxtImport(text: String, fileName: String, fileBytes: Int, fingerprint: String): ImportDraft {
    val lines = text.replace(Regex("\\r\\n?"), "\n").split('\n').map { it.replace(Regex("[ \\t]+$"), "") }
    val fallbackTitle = importTitleFromFilename(fileName)
    val sections = mutableListOf<Pair<String, MutableList<String>>>()
    var current: Pair<String, MutableList<String>>? = null
    for (line in lines) {
        val heading = txtHeading(line)
        if (heading != null) {
            current?.let { sections += it }
            current = heading to mutableListOf()
            continue
        }
        val active = current ?: ("" to mutableListOf<String>()).also { current = it }
        if (line.isBlank() && active.second.isNotEmpty() && active.second.last().isEmpty()) continue
        active.second += line
    }
    current?.let { sections += it }

    val trimmed = sections
        .map { (title, body) ->
            val copy = body.toMutableList()
            while (copy.isNotEmpty() && copy.first().isBlank()) copy.removeAt(0)
            while (copy.isNotEmpty() && copy.last().isBlank()) copy.removeAt(copy.lastIndex)
            title to copy
        }
        .filter { it.second.isNotEmpty() }

    val raw = trimmed.mapIndexed { index, (title, body) ->
        RawImportChapter(
            title = title.ifEmpty { if (trimmed.size == 1) fallbackTitle else "Bab ${index + 1}" },
            lines = body.map { plainImportLine(it) }.toMutableList(),
        )
    }
    return makeImportDraft(
        format = "txt",
        title = fallbackTitle,
        author = "",
        chapters = chaptersFromImportLines(raw),
        fileName = fileName,
        fileBytes = fileBytes,
        fingerprint = fingerprint,
        warnings = if (trimmed.size <= 1) listOf("Tidak ada penanda bab; seluruh teks masuk satu bab.") else emptyList(),
    )
}
