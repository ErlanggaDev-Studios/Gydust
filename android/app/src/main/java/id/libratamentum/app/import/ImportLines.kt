package id.libratamentum.app.import

// Penyusun baris bergaya untuk pembaca impor Android: beberapa baris berisi
// potongan teks bergaya menjadi `Chapter.body` (teks murni) + `StyleSpan`.

import id.libratamentum.app.data.StyleSpan
import id.libratamentum.app.ui.editor.normalizeSpans

typealias LineStyleName = String

const val LINE_HEADING = "HEADING"
const val LINE_QUOTE = "QUOTE"
const val LINE_BULLET = "BULLET"

data class InlineRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
)

data class ImportLine(
    val style: LineStyleName? = null,
    val runs: List<InlineRun> = emptyList(),
)

data class RawImportChapter(
    val title: String,
    val lines: MutableList<ImportLine>,
)

fun plainImportText(runs: List<InlineRun>): String = runs.joinToString("") { it.text }

fun plainImportLine(text: String, style: LineStyleName? = null): ImportLine =
    ImportLine(style, if (text.isEmpty()) emptyList() else listOf(InlineRun(text)))

fun assembleImportLines(lines: List<ImportLine>): Pair<String, List<StyleSpan>> {
    val body = StringBuilder()
    val spans = mutableListOf<StyleSpan>()
    for (line in lines) {
        val text = plainImportText(line.runs)
        if (text.isBlank()) continue
        if (body.isNotEmpty()) body.append('\n')
        val start = body.length
        body.append(text)
        val end = body.length
        if (line.style != null) {
            spans += StyleSpan(start, end, id.libratamentum.app.data.RichStyle.valueOf(line.style))
        }
        var cursor = start
        for (run in line.runs) {
            val runEnd = cursor + run.text.length
            if (run.code) spans += StyleSpan(cursor, runEnd, id.libratamentum.app.data.RichStyle.CODE)
            if (run.bold) spans += StyleSpan(cursor, runEnd, id.libratamentum.app.data.RichStyle.BOLD)
            if (run.italic) spans += StyleSpan(cursor, runEnd, id.libratamentum.app.data.RichStyle.ITALIC)
            cursor = runEnd
        }
    }
    val text = body.toString()
    return text to normalizeSpans(spans, text)
}

fun chaptersFromImportLines(chapters: List<RawImportChapter>): List<ImportChapter> {
    val result = mutableListOf<ImportChapter>()
    chapters.forEachIndexed { index, chapter ->
        val (body, spans) = assembleImportLines(chapter.lines)
        if (body.isNotBlank()) {
            result += ImportChapter(
                title = chapter.title.trim().ifEmpty { "Bab ${index + 1}" },
                body = body,
                spans = spans,
            )
        }
    }
    return result
}
