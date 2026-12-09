package id.tinta.app.ui.components

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.tinta.app.export.ExportDocument
import id.tinta.app.export.ExportFormat
import id.tinta.app.export.ExportTheme
import id.tinta.app.export.ExportWriter
import id.tinta.app.export.ImageExport
import id.tinta.app.ui.theme.LocalTintaColors
import id.tinta.app.ui.theme.TintaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lembar ekspor bersama. Dipakai Editor, Buku, Rak buku, dan Setelan.
 * Berkas ditulis lewat SAF, jadi tidak perlu izin penyimpanan.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(
    document: ExportDocument,
    onDismiss: () -> Unit,
) {
    val colors = LocalTintaColors.current
    val theme = remember(colors) { colors.toExportTheme() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val empty = document.sections.isEmpty()
    var pending by remember { mutableStateOf<ExportFormat?>(null) }
    var archive by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    // Panjang gambar diukur di luar thread UI. 0 berarti belum siap.
    var pngPages by remember(document) { mutableStateOf(0) }
    LaunchedEffect(document, theme) {
        pngPages = if (empty) {
            0
        } else {
            withContext(Dispatchers.Default) { ImageExport.pageCount(document, theme) }
        }
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        val format = pending
        if (uri == null || format == null) {
            pending = null
        } else {
            busy = true
            scope.launch {
                val saved = ExportWriter.save(context, uri, document, format, theme, archive)
                busy = false
                pending = null
                saved.onSuccess {
                    Toast.makeText(context, "Berkas tersimpan.", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }.onFailure { error ->
                    Toast.makeText(
                        context,
                        error.message ?: "Gagal menyimpan berkas.",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    fun start(format: ExportFormat) {
        val willArchive = format == ExportFormat.PNG && pngPages > 1
        archive = willArchive
        pending = format
        launcher.launch(
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = ExportWriter.mime(format, willArchive)
                putExtra(Intent.EXTRA_TITLE, ExportWriter.suggestedName(document.title, format, willArchive))
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = colors.surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
        ) {
            Text("Ekspor", style = MaterialTheme.typography.titleLarge, color = colors.ink)
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    empty -> "Belum ada naskah untuk diekspor."
                    document.sections.size == 1 -> "${document.wordCount} kata · 7 format"
                    else -> "${document.sections.size} bab · ${document.wordCount} kata · 7 format"
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
            Spacer(Modifier.height(14.dp))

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

            ExportFormat.entries.forEach { format ->
                val waitingForPages = format == ExportFormat.PNG && pngPages == 0
                ExportRow(
                    format = format,
                    pngPages = pngPages,
                    enabled = !busy && !empty && !waitingForPages,
                    onClick = { start(format) },
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "Berkas disimpan ke folder yang kamu pilih. Tidak ada data yang dikirim keluar.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun ExportRow(
    format: ExportFormat,
    pngPages: Int,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalTintaColors.current
    val detail = when {
        format != ExportFormat.PNG -> format.detail
        pngPages == 0 -> "Menghitung panjang gambar…"
        pngPages > 1 -> "Naskah panjang: $pngPages gambar dalam satu ZIP"
        else -> format.detail
    }
    Row(
        modifier = Modifier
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

private fun TintaColors.toExportTheme(): ExportTheme = ExportTheme(
    bg = bg.toArgb(),
    surface = surface.toArgb(),
    ink = ink.toArgb(),
    muted = muted.toArgb(),
    accent = accent.toArgb(),
    accentSoft = accentSoft.toArgb(),
    border = border.toArgb(),
)
