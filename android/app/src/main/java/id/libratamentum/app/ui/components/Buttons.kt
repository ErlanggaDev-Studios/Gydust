package id.libratamentum.app.ui.components

// Tombol Libratamentum: utama, sekunder, berbahaya, dan penanda centang sementara.

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.libratamentum.app.ui.theme.LocalLibratamentumColors

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Tampilkan tanda centang sebentar setelah aksi berhasil. */
    done: Boolean = false,
) {
    val colors = LocalLibratamentumColors.current
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).animateContentSize(tween(durationMillis = 120)),
        enabled = enabled && !done,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = if (done) colors.accent else colors.ink),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (done) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(if (done) "Tersimpan" else text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * Tombol utama yang berubah menjadi tanda centang setelah berhasil.
 * [done] diatur pemanggil selama sekitar 1,2 detik.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    done: Boolean = false,
) {
    val colors = LocalLibratamentumColors.current
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).animateContentSize(tween(durationMillis = 120)),
        enabled = enabled && !done,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (done) colors.accentSoft else colors.accent,
            contentColor = if (done) colors.accent else colors.onAccent,
            disabledContainerColor = colors.muted.copy(alpha = 0.3f),
            disabledContentColor = colors.surface,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (done) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(if (done) "Tersimpan" else text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Lama tanda centang tampil sebelum kembali seperti semula. */
const val DONE_MILLIS = 1_200L

@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LocalLibratamentumColors.current
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.danger,
            contentColor = colors.surface,
            disabledContainerColor = colors.danger.copy(alpha = 0.35f),
            disabledContentColor = colors.surface,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}
