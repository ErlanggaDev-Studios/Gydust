package id.libratamentum.app.ui.editor

enum class InlineFormat(val marker: String) {
    BOLD("**"),
    ITALIC("*"),
    CODE("`"),
}

/** Rentang satu format inline di dalam teks sumber (penanda ikut dicatat). */
data class InlineSpan(
    val format: InlineFormat,
    val openStart: Int,
    val openEnd: Int,
    val closeStart: Int,
    val closeEnd: Int,
) {
    val contentStart: Int get() = openEnd
    val contentEnd: Int get() = closeStart
}

enum class BlockKind { NONE, H1, H2, H3, BULLET, ORDERED, QUOTE, RULE }

data class BlockLine(
    val kind: BlockKind,
    val lineStart: Int,
    val lineEnd: Int,
    val prefixEnd: Int,
)

/**
 * Hasil parse satu naskah Markdown lama: rentang inline dan blok.
 * Dipakai oleh [markdownToRich] untuk memindahkan penanda ke rentang gaya.
 */
class MarkdownDocument internal constructor(
    val source: String,
    val spans: List<InlineSpan>,
    val blocks: List<BlockLine>,
)

private val orderedPrefix = Regex("^\\d{1,3}\\. ")

private fun findClosing(source: String, token: String, from: Int): Int {
    var i = from
    while (i < source.length) {
        when {
            source[i] == '\n' -> return -1
            source[i] == '\\' -> i += 2
            token == "*" && source.startsWith("**", i) -> i += 2
            source.startsWith(token, i) -> return i
            else -> i++
        }
    }
    return -1
}

private fun parseSpans(source: String): List<InlineSpan> {
    val spans = mutableListOf<InlineSpan>()
    var i = 0
    while (i < source.length) {
        val c = source[i]
        when {
            c == '\\' -> i += 2
            source.startsWith("**", i) -> {
                val end = findClosing(source, "**", i + 2)
                // end == i + 2 berarti bold kosong (****) yang siap diketik.
                if (end >= i + 2) {
                    spans += InlineSpan(InlineFormat.BOLD, i, i + 2, end, end + 2)
                    i = end + 2
                } else {
                    i += 2
                }
            }
            c == '*' -> {
                val end = findClosing(source, "*", i + 1)
                if (end > i + 1) {
                    spans += InlineSpan(InlineFormat.ITALIC, i, i + 1, end, end + 1)
                    i = end + 1
                } else {
                    i++
                }
            }
            c == '`' -> {
                val end = findClosing(source, "`", i + 1)
                if (end > i + 1) {
                    spans += InlineSpan(InlineFormat.CODE, i, i + 1, end, end + 1)
                    i = end + 1
                } else {
                    i++
                }
            }
            else -> i++
        }
    }
    return spans
}

private fun parseBlocks(source: String): List<BlockLine> {
    val lines = mutableListOf<BlockLine>()
    var start = 0
    while (start <= source.length) {
        val newline = source.indexOf('\n', start)
        val end = if (newline == -1) source.length else newline
        val line = source.substring(start, end)
        val ordered = orderedPrefix.find(line)
        val block = when {
            line.startsWith("### ") -> BlockLine(BlockKind.H3, start, end, start + 4)
            line.startsWith("## ") -> BlockLine(BlockKind.H2, start, end, start + 3)
            line.startsWith("# ") -> BlockLine(BlockKind.H1, start, end, start + 2)
            line.startsWith("> ") -> BlockLine(BlockKind.QUOTE, start, end, start + 2)
            line.startsWith("- ") || line.startsWith("* ") -> BlockLine(BlockKind.BULLET, start, end, start + 2)
            ordered != null -> BlockLine(BlockKind.ORDERED, start, end, start + ordered.value.length)
            line.trim() == "---" || line.trim() == "***" -> BlockLine(BlockKind.RULE, start, end, start)
            else -> BlockLine(BlockKind.NONE, start, end, start)
        }
        lines += block
        if (newline == -1) break
        start = newline + 1
    }
    return lines
}

fun parseMarkdown(source: String): MarkdownDocument =
    MarkdownDocument(source, parseSpans(source), parseBlocks(source))
