package id.libratamentum.app.ui.components

// Dialog bantuan dan tip huruf ekspor Libratamentum.

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.libratamentum.app.ui.theme.LocalLibratamentumColors

@Composable
internal fun ExportTipDialog(
    onDismiss: () -> Unit,
    onHelp: () -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.muted,
        title = { Text("Huruf ekspor", style = MaterialTheme.typography.titleLarge) },
        text = {
            Text(
                "Sekarang kamu bisa memilih huruf untuk PDF, EPUB, dan gambar. " +
                    "Pilihan ini hanya dipakai di berkas ekspor. Naskah dan editor tidak berubah. " +
                    "Kalau tidak yakin, pakai pilihan Disarankan.",
                style = MaterialTheme.typography.bodyLarge,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Mengerti", color = colors.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onHelp) {
                Text("Cara kerja", color = colors.muted)
            }
        },
    )
}

@Composable
internal fun HelpDialog(onDismiss: () -> Unit) {
    val colors = LocalLibratamentumColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.muted,
        title = { Text("Cara kerja huruf ekspor", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(
                    "1. Kamu memilih huruf hanya untuk berkas ekspor. Naskah dan editor tetap " +
                        "memakai setelan Tampilan.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "2. PDF dan gambar menggambar teks langsung dengan huruf pilihan. EPUB " +
                        "menyimpan berkas huruf di dalam e-book.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "3. Pembaca e-book dan aplikasi lain masih bisa menimpa huruf itu. Word dan " +
                        "HTML hanya menyimpan nama huruf, jadi bentuknya bisa berbeda di perangkat lain.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "4. Kalau sebuah karakter tidak ada di huruf itu, Libratamentum memberi tahu sebelum " +
                        "menyimpan. Kamu tetap bisa melanjutkan.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Huruf bawaan: Literata, EB Garamond, Lora, Merriweather, dan Crimson Pro. " +
                        "Semuanya berlisensi SIL Open Font License.",
                    style = MaterialTheme.typography.labelSmall,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Font hasil impor disisipkan ke EPUB. Pastikan lisensi font itu mengizinkan " +
                        "penyematan.",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", color = colors.accent)
            }
        },
    )
}
