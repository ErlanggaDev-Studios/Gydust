package id.libratamentum.app.export

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan

/** Ubah [InlineRun] menjadi teks berformat untuk Canvas. */
object SpanText {
    private const val FLAG = SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE

    fun runs(runs: List<InlineRun>, color: Int, codeColor: Int, codeBackground: Int): CharSequence {
        val builder = SpannableStringBuilder()
        for (run in runs) {
            val start = builder.length
            builder.append(run.text)
            val end = builder.length
            if (end <= start) continue
            builder.setSpan(ForegroundColorSpan(if (run.code) codeColor else color), start, end, FLAG)
            if (run.code) {
                builder.setSpan(TypefaceSpan("monospace"), start, end, FLAG)
                builder.setSpan(BackgroundColorSpan(codeBackground), start, end, FLAG)
            }
            if (run.bold || run.italic) {
                val style = when {
                    run.bold && run.italic -> Typeface.BOLD_ITALIC
                    run.bold -> Typeface.BOLD
                    else -> Typeface.ITALIC
                }
                builder.setSpan(StyleSpan(style), start, end, FLAG)
            }
            if (run.strike) builder.setSpan(StrikethroughSpan(), start, end, FLAG)
        }
        return builder
    }

    fun blockText(block: MdBlock, theme: ExportTheme, muted: Boolean = false): CharSequence {
        val color = if (muted) theme.muted else theme.ink
        if (block is MdBlock.Bullet) {
            val builder = SpannableStringBuilder()
            val marker = if (block.ordered) "${block.number}. " else "• "
            val start = builder.length
            builder.append(marker)
            builder.setSpan(ForegroundColorSpan(theme.accent), start, builder.length, FLAG)
            builder.append(runs(MarkdownHtml.runs(block.text), color, theme.accent, theme.accentSoft))
            return builder
        }
        if (block is MdBlock.Paragraph && block.literal) {
            return SpannableStringBuilder(block.text).apply {
                if (isNotEmpty()) setSpan(ForegroundColorSpan(color), 0, length, FLAG)
            }
        }
        val text = when (block) {
            is MdBlock.Heading -> block.text
            is MdBlock.Paragraph -> block.text
            is MdBlock.Quote -> block.text
            else -> ""
        }
        return runs(MarkdownHtml.runs(text), color, theme.accent, theme.accentSoft)
    }
}
