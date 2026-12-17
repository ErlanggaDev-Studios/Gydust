package id.libratamentum.app.ui.components

// Dialog konfirmasi Libratamentum: konfirmasi biasa dan konfirmasi ketik kata kunci.

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.libratamentum.app.ui.theme.LocalLibratamentumColors

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    val colors = LocalLibratamentumColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.muted,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(message, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirmLabel,
                    color = if (destructive) colors.danger else colors.accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = colors.muted)
            }
        },
    )
}

/** Konfirmasi tindakan permanen dengan mengetik kata kunci lebih dulu. */
@Composable
fun TypeToConfirmDialog(
    title: String,
    message: String,
    keyword: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLibratamentumColors.current
    var typed by remember { mutableStateOf("") }
    val matches = typed.trim().equals(keyword, ignoreCase = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.dialogEntrance(),
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.muted,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Text(message, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(14.dp))
                LibratamentumTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = "Ketik $keyword untuk melanjutkan",
                    placeholder = keyword,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Tindakan ini tidak bisa dibatalkan.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.danger,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = matches) {
                Text(
                    confirmLabel,
                    color = if (matches) colors.danger else colors.muted,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = colors.muted)
            }
        },
    )
}
