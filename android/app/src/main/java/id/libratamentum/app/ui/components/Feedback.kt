package id.libratamentum.app.ui.components

// Umpan balik Libratamentum: snackbar urungkan, getaran validasi, dan panel kosong.

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import id.libratamentum.app.ui.theme.LocalLibratamentumColors

/**
 * Pesan Urungkan di bawah layar. [message] dan [action] dipanggil berurutan,
 * jadi hindari memanggil dua snackbar pada saat yang sama.
 */
@Composable
fun UndoSnackbar(
    host: SnackbarHostState,
    message: String,
    actionLabel: String = "Urungkan",
    onUndo: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(message) {
        if (message.isBlank()) return@LaunchedEffect
        val result = host.showSnackbar(
            message = message,
            actionLabel = actionLabel,
            withDismissAction = true,
            duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) onUndo()
    }
    SnackbarHost(host) { data ->
        Snackbar(
            containerColor = LocalLibratamentumColors.current.surface,
            contentColor = LocalLibratamentumColors.current.ink,
            actionColor = LocalLibratamentumColors.current.accent,
            snackbarData = data,
        )
    }
}

/**
 * Bingkai yang bergetar sekali ke kiri dan kanan selama [millis].
 * Dipakai saat judul wajib diisi tetapi masih kosong. Tidak ada efek lain.
 */
@Composable
fun ShakeBox(
    shake: Int,
    modifier: Modifier = Modifier,
    millis: Int = 240,
    content: @Composable () -> Unit,
) {
    val half = millis / 2
    // Nilai target berganti tiap [shake] naik, jadi animasi diputar ulang.
    val step = if (shake == 0) 0f else 1f
    val progress by animateFloatAsState(
        targetValue = step,
        animationSpec = if (shake == 0) {
            tween(durationMillis = 0)
        } else {
            keyframes {
                durationMillis = millis
                // Kanan, kiri, lalu berhenti. Hanya tiga gerak pendek.
                0f at 0 using LinearEasing
                1f at half using LinearEasing
                -1f at half + half / 2 using LinearEasing
                0f at millis using LinearEasing
            }
        },
        label = "shakeX",
    )
    val offset = progress * 7f
    Box(modifier.graphicsLayer { translationX = offset * density }) { content() }
}

@Composable
fun EmptyPanel(
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = LocalLibratamentumColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .padding(horizontal = 22.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.muted,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            PrimaryButton(actionLabel, onAction)
        }
    }
}
