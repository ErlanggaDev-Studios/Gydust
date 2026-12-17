package id.libratamentum.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.libratamentum.app.data.RichStyle
import id.libratamentum.app.data.StyleSpan
import id.libratamentum.app.ui.editor.TextLine
import id.libratamentum.app.ui.editor.inlineRichStyles
import id.libratamentum.app.ui.editor.lineStyleOf
import id.libratamentum.app.ui.editor.linesOf
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import kotlin.math.max
import kotlin.math.min

/**
 * Satu baris berformat, dibaca dari teks murni + rentang gaya.
 *
 * [wholeLine] dipakai untuk baris judul: gaya tebal yang menempel di mana pun
 * pada baris berlaku untuk seluruh baris, sama seperti di editor. Kode sebaris
 * tetap pada rentangnya sendiri.
 */
fun inlineRich(
    body: String,
    spans: List<StyleSpan>,
    line: TextLine,
    wholeLine: Boolean = false,
): AnnotatedString =
    buildAnnotatedString {
        append(body.substring(line.start, line.end))
        for (span in spans) {
            if (span.style !in inlineRichStyles) continue
            val from = max(span.start, line.start) - line.start
            val to = min(span.end, line.end) - line.start
            if (to <= from) continue
            val spread = wholeLine && span.style == RichStyle.BOLD
            val style = when (span.style) {
                RichStyle.BOLD -> SpanStyle(fontWeight = FontWeight.SemiBold)
                RichStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                else -> SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            }
            addStyle(
                style,
                if (spread) 0 else from,
                if (spread) line.end - line.start else to,
            )
        }
    }

@Composable
fun RichPreview(
    body: String,
    spans: List<StyleSpan>,
    modifier: Modifier = Modifier,
    paragraphSpacing: Float = 0.6f,
) {
    val colors = LocalLibratamentumColors.current
    val scroll = rememberScrollState()
    val gap = (paragraphSpacing.coerceIn(0f, 1.5f) * 22f).dp
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(horizontal = 22.dp, vertical = 24.dp),
    ) {
        if (body.isBlank()) {
            Text("Pratinjau akan muncul di sini.", color = colors.muted)
            return@Column
        }
        for (line in linesOf(body)) {
            val lineStyle = lineStyleOf(spans, line)
            val text = inlineRich(body, spans, line, wholeLine = lineStyle == RichStyle.HEADING)
            when (lineStyle) {
                RichStyle.HEADING -> Text(
                    text,
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.ink,
                    modifier = Modifier.padding(top = 7.dp, bottom = 5.dp),
                )
                RichStyle.BULLET -> Row(Modifier.padding(vertical = 3.dp)) {
                    Text("•", color = colors.accent, fontSize = 18.sp)
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Serif,
                            fontSize = 18.sp,
                            lineHeight = 28.sp,
                        ),
                        color = colors.ink,
                    )
                }
                RichStyle.QUOTE -> Row(Modifier.padding(vertical = 4.dp)) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.accent)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Serif,
                            fontSize = 18.sp,
                            lineHeight = 28.sp,
                            fontStyle = FontStyle.Italic,
                        ),
                        color = colors.muted,
                    )
                }
                else -> {
                    if (line.start == line.end) {
                        Spacer(Modifier.height(gap))
                    } else {
                        Text(
                            text,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = FontFamily.Serif,
                                fontSize = 18.sp,
                                lineHeight = 28.sp,
                            ),
                            color = colors.ink,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }
            }
        }
    }
}
