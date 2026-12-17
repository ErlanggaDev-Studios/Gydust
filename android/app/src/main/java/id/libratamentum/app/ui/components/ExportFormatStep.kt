package id.libratamentum.app.ui.components

// Langkah pilih format ekspor Libratamentum: judul, daftar format, dan baris format.

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import id.libratamentum.app.data.Settings
import id.libratamentum.app.export.ExportDocument
import id.libratamentum.app.export.ExportFolder
import id.libratamentum.app.export.ExportFont
import id.libratamentum.app.export.ExportFonts
import id.libratamentum.app.export.ExportFormat
import id.libratamentum.app.export.ExportTheme
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import id.libratamentum.app.ui.theme.LibratamentumColors

@Composable
internal fun ExportFormatStep(
    document: ExportDocument,
    settings: Settings,
    fonts: List<ExportFont>,
    savedFont: String?,
    empty: Boolean,
    done: Boolean,
    busy: Boolean,
    pngPages: Int,
    sheetEntrance: Boolean,
    lastFormat: ExportFormat?,
    onChoose: (ExportFormat) -> Unit,
    onSaveTo: (ExportFormat, String) -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    Text(
        "Ekspor",
        style = MaterialTheme.typography.titleLarge,
        color = colors.ink,
        modifier = Modifier.entrance(
            play = sheetEntrance,
            index = 0,
            from = EntranceFrom.TOP,
            distance = 10.dp,
            durationMillis = 200,
            staggerMillis = 14,
            maxIndex = 3,
            easing = LibratamentumEaseStandard,
        ),
    )
    Spacer(Modifier.height(4.dp))
    Text(
        when {
            empty -> "Belum ada naskah untuk diekspor."
            document.sections.size == 1 -> "${document.wordCount} kata · 7 format"
            else -> "${document.sections.size} bab · ${document.wordCount} kata · 7 format"
        },
        style = MaterialTheme.typography.labelSmall,
        color = colors.muted,
        modifier = Modifier.entrance(
            play = sheetEntrance,
            index = 1,
            from = EntranceFrom.TOP,
            distance = 8.dp,
            durationMillis = 200,
            staggerMillis = 14,
            maxIndex = 3,
            easing = LibratamentumEaseSoft,
        ),
    )
    if (savedFont != null) {
        Spacer(Modifier.height(4.dp))
        Text(
            "Huruf terkunci: ${fonts.firstOrNull { it.key == savedFont }?.label ?: savedFont}. " +
                "Matikan “Tanya setiap ekspor” di Setelan untuk memilih ulang.",
            style = MaterialTheme.typography.labelSmall,
            color = colors.accent,
            modifier = Modifier.entrance(
                play = sheetEntrance,
                index = 2,
                from = EntranceFrom.TOP,
                distance = 6.dp,
                durationMillis = 180,
                staggerMillis = 14,
                maxIndex = 3,
                easing = LibratamentumEaseStandard,
            ),
        )
    }
    Spacer(Modifier.height(14.dp))

    if (done) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                "Berkas tersimpan",
                style = MaterialTheme.typography.labelLarge,
                color = colors.accent,
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    if (busy) {
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(),
            color = colors.accent,
            trackColor = colors.accentSoft,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Menyiapkan berkas…",
            style = MaterialTheme.typography.labelSmall,
            color = colors.accent,
        )
        Spacer(Modifier.height(6.dp))
    }

    ExportFormat.entries.forEachIndexed { index, entry ->
        val waitingForPages = entry == ExportFormat.PNG && pngPages == 0
        ExportRow(
            format = entry,
            pngPages = pngPages,
            enabled = !busy && !empty && !waitingForPages,
            onClick = { onChoose(entry) },
            modifier = Modifier.entrance(
                play = sheetEntrance,
                index = index + 3,
                from = EntranceFrom.BOTTOM,
                distance = 10.dp,
                durationMillis = 220,
                staggerMillis = 14,
                maxIndex = 3,
                easing = LibratamentumEaseSoft,
            ),
        )
    }

    Spacer(Modifier.height(12.dp))
    Text(
        if (settings.exportFolder.isNotBlank()) {
            "Disimpan langsung ke folder ${ExportFolder.label(settings.exportFolder)}. " +
                "Ubah folder di Setelan → Folder ekspor."
        } else {
            "Folder ekspor dipilih sekali, lalu semua berkas masuk ke sana sendiri. " +
                "Tidak ada data yang dikirim keluar."
        },
        style = MaterialTheme.typography.labelSmall,
        color = if (settings.exportFolder.isNotBlank()) colors.accent else colors.muted,
        modifier = Modifier.entrance(
            play = sheetEntrance,
            index = 4,
            from = EntranceFrom.BOTTOM,
            distance = 8.dp,
            durationMillis = 200,
            staggerMillis = 14,
            maxIndex = 3,
            easing = LibratamentumEaseStandard,
        ),
    )
    if (settings.exportFolder.isNotBlank()) {
        Spacer(Modifier.height(6.dp))
        TextButton(
            onClick = {
                val format = lastFormat ?: ExportFormat.PDF
                onSaveTo(format, savedFont ?: ExportFonts.defaultKey())
            },
            enabled = !busy && !empty,
        ) {
            Text("Simpan ke lokasi lain…", color = colors.muted)
        }
    }
}

@Composable
private fun ExportRow(
    format: ExportFormat,
    pngPages: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLibratamentumColors.current
    val detail = when {
        format != ExportFormat.PNG -> format.detail
        pngPages == 0 -> "Menghitung panjang gambar…"
        pngPages > 1 -> "Naskah panjang: $pngPages gambar dalam satu ZIP"
        else -> format.detail
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = format.icon(),
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                format.label,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) colors.ink else colors.muted,
            )
            Text(detail, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = colors.border,
            modifier = Modifier.size(16.dp),
        )
    }
}

private fun ExportFormat.icon(): ImageVector = when (this) {
    ExportFormat.PDF -> Icons.Default.PictureAsPdf
    ExportFormat.DOCX -> Icons.Default.Description
    ExportFormat.EPUB -> Icons.AutoMirrored.Filled.MenuBook
    ExportFormat.HTML -> Icons.Default.Code
    ExportFormat.PNG -> Icons.Default.Image
    ExportFormat.MARKDOWN -> Icons.AutoMirrored.Filled.TextSnippet
    ExportFormat.TEXT -> Icons.AutoMirrored.Filled.Notes
}

internal fun LibratamentumColors.toExportTheme(): ExportTheme = ExportTheme(
    bg = bg.toArgb(),
    surface = surface.toArgb(),
    ink = ink.toArgb(),
    muted = muted.toArgb(),
    accent = accent.toArgb(),
    accentSoft = accentSoft.toArgb(),
    border = border.toArgb(),
)
