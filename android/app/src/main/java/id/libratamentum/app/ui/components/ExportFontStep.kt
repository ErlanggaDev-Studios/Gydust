package id.libratamentum.app.ui.components

// Langkah pilih huruf ekspor Libratamentum: daftar huruf, peringatan karakter, dan tombol ekspor.

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import id.libratamentum.app.export.ExportFont
import id.libratamentum.app.export.ExportFonts
import id.libratamentum.app.export.ExportFormat
import id.libratamentum.app.ui.theme.LocalLibratamentumColors

@Composable
internal fun FontStep(
    format: ExportFormat,
    fonts: List<ExportFont>,
    selected: String,
    missing: List<String>,
    rememberFont: Boolean,
    busy: Boolean,
    waiting: Boolean,
    onSelect: (String) -> Unit,
    onRemember: (Boolean) -> Unit,
    onHelp: () -> Unit,
    onBack: () -> Unit,
    onExport: () -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, enabled = !busy) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Kembali ke daftar format",
                tint = colors.ink,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                "Huruf untuk ${format.label}",
                style = MaterialTheme.typography.titleLarge,
                color = colors.ink,
            )
            Text(
                "Hanya dipakai di berkas ekspor",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
        IconButton(onClick = onHelp, enabled = !busy) {
            Icon(
                Icons.AutoMirrored.Filled.HelpOutline,
                contentDescription = "Penjelasan huruf ekspor",
                tint = colors.muted,
            )
        }
    }

    Spacer(Modifier.height(8.dp))
    Text(
        "Naskah, editor, dan setelan tampilan tidak berubah. Huruf ini hanya masuk ke berkas " +
            "yang kamu simpan.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.muted,
    )

    if (busy) {
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(),
            color = colors.accent,
            trackColor = colors.accentSoft,
        )
    }

    Spacer(Modifier.height(12.dp))
    fonts.forEach { font ->
        FontRow(
            font = font,
            selected = font.key == selected,
            recommended = font.key == ExportFonts.defaultKey(),
            enabled = !busy,
            onClick = { onSelect(font.key) },
        )
    }

    Spacer(Modifier.height(6.dp))
    Text(
        "Punya font sendiri? Impor berkas TTF atau OTF di Setelan → Huruf ekspor.",
        style = MaterialTheme.typography.labelSmall,
        color = colors.muted,
    )

    if (missing.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.accentSoft)
                .padding(12.dp)
        ) {
            Text(
                "Huruf ini tidak punya ${missing.size} karakter di naskahmu",
                style = MaterialTheme.typography.titleMedium,
                color = colors.accent,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "Contoh: ${missing.joinToString(" ")}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "Karakter itu bisa tampil sebagai kotak kosong. Pakai huruf lain, atau tetap ekspor.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
    }

    Spacer(Modifier.height(8.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !busy) { onRemember(!rememberFont) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "Selalu pakai huruf ini",
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
            Text(
                "Ekspor berikutnya langsung memakai huruf ini tanpa bertanya.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
        Switch(
            checked = rememberFont,
            onCheckedChange = onRemember,
            enabled = !busy,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.muted,
                uncheckedTrackColor = colors.accentSoft,
            ),
        )
    }

    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack, enabled = !busy) {
            Text("Kembali", color = colors.muted)
        }
        Spacer(Modifier.weight(1f))
        PrimaryButton(
            text = if (missing.isEmpty()) "Ekspor" else "Tetap ekspor",
            onClick = onExport,
            enabled = !busy && !waiting,
        )
    }
}

@Composable
private fun FontRow(
    font: ExportFont,
    selected: Boolean,
    recommended: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            enabled = enabled,
        )
        Column(Modifier.weight(1f)) {
            Text(
                font.label,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) colors.ink else colors.muted,
            )
            val detail = when {
                recommended -> "Disarankan · huruf buku, ikut disimpan di EPUB"
                font.custom -> "Font milikmu"
                else -> "Huruf buku bawaan"
            }
            Text(detail, style = MaterialTheme.typography.labelSmall, color = colors.muted)
        }
    }
}
