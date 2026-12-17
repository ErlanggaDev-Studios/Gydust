package id.libratamentum.app.ui.components

// Penghitung angka bergulir dan teks yang bertukar halus.

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import id.libratamentum.app.ui.theme.LocalLibratamentumColors
import kotlinx.coroutines.delay

/**
 * Angka yang bergulir dari nilai lama ke [target] selama [millis].
 * Dipakai penghitung kata dan statistik. Angka tidak pernah berkedip ke nol.
 */
@Composable
fun AnimatedCount(
    target: Int,
    millis: Int = 220,
    style: TextStyle = MaterialTheme.typography.labelSmall,
    color: Color = LocalLibratamentumColors.current.muted,
    /** Mulai dari nol saat pertama tampil, dipakai layar Statistik. */
    fromZero: Boolean = false,
) {
    var shown by remember { mutableIntStateOf(if (fromZero) 0 else target) }
    LaunchedEffect(target) {
        // Jangan animasi kalau selisih kecil: 60 kata per ketikan tidak perlu digulir.
        val from = shown
        if (from == target) return@LaunchedEffect
        val steps = minOf(18, kotlin.math.abs(target - from).coerceAtLeast(1))
        val stepMillis = millis / steps
        repeat(steps) { index ->
            val value = from + ((target - from) * (index + 1)) / steps
            shown = value
            delay(stepMillis.toLong())
        }
        shown = target
    }
    Text(
        text = shown.toString(),
        style = style,
        color = color,
    )
}

/**
 * Teks yang bertukar saat nilainya berubah, misalnya "Menyimpan…" ke "Tersimpan".
 * Durasi dipendekkan agar tidak terasa menunggu.
 */
@Composable
fun SwapText(
    text: String,
    style: TextStyle = MaterialTheme.typography.labelSmall,
    color: Color = LocalLibratamentumColors.current.muted,
    modifier: Modifier = Modifier,
) {
    Crossfade(
        targetState = text,
        animationSpec = tween(durationMillis = 150),
        label = "swapText",
        modifier = modifier,
    ) { current ->
        Text(current, style = style, color = color, maxLines = 1)
    }
}
